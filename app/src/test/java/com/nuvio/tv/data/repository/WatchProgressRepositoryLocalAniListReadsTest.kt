package com.nuvio.tv.data.repository

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.anilist.FakeAniListOwnership
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * With the app's own progress (Nuvio Sync) as the profile's source, no tracker connected, AniList
 * still owns anime reads (spec #2, ADR-0001): watched episodes, watched anime movies and Next Up
 * seeds of `mal:` items come from AniList, everything else from the local data.
 */
class WatchProgressRepositoryLocalAniListReadsTest {

    @Test
    fun `an anime episode AniList counts shows as watched though nothing local says so`() = runBlocking {
        val harness = harness()

        assertTrue(harness.repository.episodeWatchedSoon(ANIME_SERIES, episode = 3, expected = true))
        assertTrue(harness.repository.episodeWatchedSoon(ANIME_SERIES, episode = 4, expected = false))
    }

    @Test
    fun `Next Up gets AniList's seeds next to the local ones`() = runBlocking {
        val harness = harness()

        val seeds = withTimeoutOrNull(TIMEOUT_MS) {
            harness.repository.observeNextUpSeeds().first { seeds -> seeds.any { it.contentId == ANIME_SERIES && it.episode == 3 } }
        }

        assertEquals(listOf(LOCAL_SERIES to 2, ANIME_SERIES to 3), seeds?.map { it.contentId to it.episode })
    }

    @Test
    fun `a local watched episode of an AniList-owned series does not count`() = runBlocking {
        val harness = harness(localItems = listOf(watchedEpisode(LOCAL_SERIES, 2), watchedEpisode(ANIME_SERIES, 9)))

        val seeds = withTimeoutOrNull(TIMEOUT_MS) {
            harness.repository.observeNextUpSeeds().first { seeds -> seeds.any { it.contentId == ANIME_SERIES && it.episode == 3 } }
        }

        assertEquals(listOf(LOCAL_SERIES to 2, ANIME_SERIES to 3), seeds?.map { it.contentId to it.episode })
        assertEquals(
            mapOf(LOCAL_SERIES to setOf(1 to 2), ANIME_SERIES to setOf(1 to 1, 1 to 2, 1 to 3)),
            harness.repository.getWatchedShowEpisodes()
        )
    }

    @Test
    fun `episode progress of an anime series comes from AniList`() = runBlocking {
        val harness = harness()

        val episodes = withTimeoutOrNull(TIMEOUT_MS) {
            harness.repository.getAllEpisodeProgress(ANIME_SERIES).first { it.isNotEmpty() }
        }

        assertEquals(setOf(1 to 1, 1 to 2, 1 to 3), episodes?.keys)
    }

    @Test
    fun `an anime movie AniList completed is in the watched ids`() = runBlocking {
        val harness = harness()

        val ids = withTimeoutOrNull(TIMEOUT_MS) {
            harness.repository.observeWatchedMovieIds().first { ANIME_MOVIE in it }
        }

        assertTrue(ids != null)
    }

    @Test
    fun `with AniList read routing off the local data alone answers`() = runBlocking {
        val harness = harness(aniListReadRouting = false)
        delay(500)

        assertTrue(harness.repository.episodeWatchedSoon(ANIME_SERIES, episode = 3, expected = false))
        assertEquals(
            listOf(LOCAL_SERIES to 2),
            harness.repository.observeNextUpSeeds().first().map { it.contentId to it.episode }
        )
        assertFalse(ANIME_MOVIE in harness.repository.observeWatchedMovieIds().first())
    }

    @Test
    fun `while the login has expired a series picked as Completed gives no local Next Up seed`() = runBlocking {
        val completed = MutableStateFlow(false)
        val harness = harness(
            aniListReadRouting = false,
            localItems = listOf(
                watchedEpisode(LOCAL_SERIES, 2),
                watchedEpisode(ANIME_SERIES, 2),
                watchedEpisode(ANIME_COMPLETED_SERIES, 2)
            ),
            completedSeries = completed
        )
        val seeds = harness.repository.observeNextUpSeeds().map { all -> all.map { it.contentId to it.episode }.toSet() }
        val withoutThePick = setOf(LOCAL_SERIES to 2, ANIME_SERIES to 2)
        val all = withoutThePick + (ANIME_COMPLETED_SERIES to 2)
        assertEquals(all, seeds.first())

        completed.value = true
        assertEquals(withoutThePick, withTimeoutOrNull(TIMEOUT_MS) { seeds.first { it != all } })

        // Another status brings it back: nothing was marked watched locally.
        completed.value = false
        assertEquals(all, withTimeoutOrNull(TIMEOUT_MS) { seeds.first { it != withoutThePick } })
    }

    @Test
    fun `only anime series AniList completed are reported completed`() = runBlocking {
        val harness = harness()

        assertEquals(
            setOf(ANIME_COMPLETED_SERIES),
            harness.repository.aniListCompletedSeries(listOf(ANIME_COMPLETED_SERIES, ANIME_SERIES, LOCAL_SERIES))
        )
    }

    @Test
    fun `with AniList read routing off no series is reported completed`() = runBlocking {
        val harness = harness(aniListReadRouting = false)

        assertEquals(emptySet<String>(), harness.repository.aniListCompletedSeries(listOf(ANIME_COMPLETED_SERIES)))
    }

    private class Harness(val repository: WatchProgressRepositoryImpl)

    private fun harness(
        aniListReadRouting: Boolean = true,
        localItems: List<WatchedItem> = listOf(watchedEpisode(LOCAL_SERIES, 2)),
        completedSeries: MutableStateFlow<Boolean> = MutableStateFlow(true)
    ): Harness = runBlocking {
        val profileManager = mockk<ProfileManager>()
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val stores = mutableMapOf<String, TestPreferencesStore>()
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), any()) } answers { stores.getOrPut(secondArg()) { TestPreferencesStore() } }
        val watchedPreferences = WatchedItemsPreferences(factory, profileManager)
        watchedPreferences.markAsWatchedBatch(localItems, profileId = 1)

        val aniListEpisodes = mapOf(
            (1 to 1) to episodeProgress(1),
            (1 to 2) to episodeProgress(2),
            (1 to 3) to episodeProgress(3)
        )
        val aniList = mockk<TrackingProgressProvider>(relaxed = true)
        every { aniList.providerId } returns TrackingProviderId.ANILIST
        every { aniList.isAuthenticated } returns MutableStateFlow(true)
        every { aniList.remoteProgressLoaded } returns MutableStateFlow(true)
        every { aniList.allProgress } returns MutableStateFlow(emptyList())
        every { aniList.watchedItems } returns MutableStateFlow(emptyList())
        every { aniList.watchedMovieIds } returns MutableStateFlow(setOf(ANIME_MOVIE))
        every { aniList.reportedWatchedMovieIds } returns MutableStateFlow(setOf(ANIME_MOVIE))
        every { aniList.nextUpSeeds } returns MutableStateFlow(listOf(episodeProgress(3)))
        every { aniList.episodeProgress(ANIME_SERIES) } returns MutableStateFlow(aniListEpisodes)
        every { aniList.isWatched(any(), any(), any(), any()) } answers {
            val contentId = firstArg<String>()
            val episode = arg<Int?>(3)
            // Title level: every series but the CURRENT one is a COMPLETED entry here, even a tt id the
            // repository must not ask about.
            if (episode == null && contentId == ANIME_COMPLETED_SERIES) {
                completedSeries
            } else {
                flowOf(
                    if (episode == null) contentId != ANIME_SERIES else contentId == ANIME_SERIES && episode <= 3
                )
            }
        }
        coEvery { aniList.watchedShowEpisodes() } returns mapOf(ANIME_SERIES to setOf(1 to 1, 1 to 2, 1 to 3))
        val ownership = FakeAniListOwnership(aniListReadRouting)

        val progressPreferences = WatchProgressPreferences(factory, profileManager)
        val layoutPreferences = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true)
        every { layoutPreferences.nextUpFromFurthestEpisode } returns MutableStateFlow(false)

        Harness(
            WatchProgressRepositoryImpl(
                watchProgressPreferences = progressPreferences,
                watchProgressSettingsDataStore = layoutPreferences,
                watchedItemsPreferences = watchedPreferences,
                metaRepository = mockk(relaxed = true),
                profileManager = profileManager,
                trackingProgressProviders = TrackingProgressProviderRegistry(setOf(aniList)),
                trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
                addonEventDispatcher = mockk(relaxed = true),
                aniListOwnership = ownership
            )
        )
    }

    private fun watchedEpisode(contentId: String, episode: Int) = WatchedItem(
        contentId = contentId,
        contentType = "series",
        title = contentId,
        season = 1,
        episode = episode,
        watchedAt = 100L + episode
    )

    private fun episodeProgress(episode: Int) = WatchProgress(
        contentId = ANIME_SERIES,
        contentType = "series",
        name = ANIME_SERIES,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "kitsu:4242:$episode",
        season = 1,
        episode = episode,
        episodeTitle = null,
        position = 1L,
        duration = 1L,
        lastWatched = 50L,
        progressPercent = 100f
    )

    private companion object {
        suspend fun WatchProgressRepositoryImpl.episodeWatchedSoon(
            contentId: String,
            episode: Int,
            expected: Boolean
        ): Boolean = withTimeoutOrNull(TIMEOUT_MS) {
            isWatched(contentId, "kitsu:4242:$episode", 1, episode).first { it == expected }
        } != null

        const val ANIME_SERIES = "mal:40001"
        const val ANIME_MOVIE = "mal:40002"
        const val ANIME_COMPLETED_SERIES = "mal:11061"
        const val LOCAL_SERIES = "tt0000002"
        const val TIMEOUT_MS = 5_000L
    }
}
