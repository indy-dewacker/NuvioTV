package com.nuvio.tv.data.repository

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.anilist.FakeAniListOwnership
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * With a tracking provider as the watch progress source, its data decides what shows as watched.
 * A single item marked here that it does not report, like an add-on's YouTube video, has to stay
 * watched anyway, until the provider reports it or it is unmarked.
 */
class WatchProgressRepositoryProviderMarksTest {

    @Test
    fun `a single item marked with a provider as the source stays watched though the provider never reports it`() =
        runBlocking {
            val harness = harness()
            harness.awaitProvider(harness.repository)

            harness.repository.markAsCompleted(progress(VIDEO, "youtube"))

            assertTrue(harness.repository.watchedIdsSoon { VIDEO in it })
            assertTrue(withTimeoutOrNull(TIMEOUT_MS) { harness.repository.isWatched(VIDEO, null).first { it } } == true)
        }

    @Test
    fun `the mark is still there after the app restarts`() = runBlocking {
        val harness = harness()
        harness.awaitProvider(harness.repository)
        harness.repository.markAsCompleted(progress(VIDEO, "youtube"))

        val restarted = harness.newRepository()
        harness.awaitProvider(restarted)

        assertTrue(restarted.watchedIdsSoon { VIDEO in it })
    }

    @Test
    fun `an optimistic provider entry does not end the mark, so it outlives the overlay`() = runBlocking {
        val harness = harness()
        harness.awaitProvider(harness.repository)
        // Like Trakt's optimistic progress: shown for a while but never accepted by the provider.
        harness.providerWatched.value = setOf(SENTINEL, VIDEO)

        harness.repository.markAsCompleted(progress(VIDEO, "youtube"))
        delay(500)
        assertEquals(setOf(VIDEO), harness.watchedPreferences.observePendingProviderMarks(1).first())

        harness.providerWatched.value = setOf(SENTINEL)
        assertTrue(harness.repository.watchedIdsSoon { VIDEO in it })
    }

    @Test
    fun `once the provider reports the item its data decides, so an unmark elsewhere shows`() = runBlocking {
        val harness = harness()
        harness.awaitProvider(harness.repository)
        harness.repository.markAsCompleted(progress(MOVIE, "movie"))

        harness.providerReported.value = setOf(SENTINEL, MOVIE)
        harness.providerWatched.value = setOf(SENTINEL, MOVIE)
        val acknowledged = withTimeoutOrNull(TIMEOUT_MS) {
            harness.watchedPreferences.observePendingProviderMarks(1).first { it.isEmpty() }
        }
        assertTrue(acknowledged != null)

        // Unwatched on the provider from another device.
        harness.providerReported.value = setOf(SENTINEL)
        harness.providerWatched.value = setOf(SENTINEL)
        assertTrue(harness.repository.watchedIdsSoon { MOVIE !in it })
    }

    @Test
    fun `unmarking the item ends the mark`() = runBlocking {
        val harness = harness()
        harness.awaitProvider(harness.repository)
        harness.repository.markAsCompleted(progress(VIDEO, "youtube"))
        assertTrue(harness.repository.watchedIdsSoon { VIDEO in it })

        harness.repository.removeFromHistory(VIDEO)

        assertTrue(harness.repository.watchedIdsSoon { VIDEO !in it })
        assertEquals(emptySet<String>(), harness.watchedPreferences.observePendingProviderMarks(1).first())
    }

    @Test
    fun `without a provider a mark is not kept as pending`() = runBlocking {
        val harness = harness(source = WatchProgressSource.NUVIO_SYNC)

        harness.repository.markAsCompleted(progress(VIDEO, "youtube"))

        assertEquals(emptySet<String>(), harness.watchedPreferences.observePendingProviderMarks(1).first())
        assertTrue(harness.repository.watchedIdsSoon { VIDEO in it })
    }

    @Test
    fun `a source that counts a watch later holds the local completion to its bar`() = runBlocking {
        val harness = harness(sourceBar = { 96.0 })
        harness.awaitProvider(harness.repository)

        assertEquals(0.96f, harness.repository.sourceCompletionThreshold(contentEndPercent = 96.4)!!, 0.0001f)
    }

    @Test
    fun `with the app's own progress as the source the local bar stays`() = runBlocking {
        val harness = harness(source = WatchProgressSource.NUVIO_SYNC, sourceBar = { 96.0 })

        assertNull(harness.repository.sourceCompletionThreshold(contentEndPercent = 96.4))
    }

    @Test
    fun `a source that cannot name its bar leaves the local one`() = runBlocking {
        val harness = harness(sourceBar = { throw IllegalStateException("store") })
        harness.awaitProvider(harness.repository)

        assertNull(harness.repository.sourceCompletionThreshold(contentEndPercent = null))
    }

    @Test
    fun `with AniList reads routed, a pending mark for an anime item ends once AniList reports it`() = runBlocking {
        val harness = harness(aniListReadRouting = true)
        harness.awaitProvider(harness.repository)
        harness.repository.markAsCompleted(progress(ANIME_MOVIE, "movie"))

        // The base source's own entry for an AniList-owned item does not count.
        harness.providerReported.value = setOf(SENTINEL, ANIME_MOVIE)
        delay(500)
        assertEquals(setOf(ANIME_MOVIE), harness.watchedPreferences.observePendingProviderMarks(1).first())

        harness.aniListReported.value = setOf(ANIME_MOVIE)
        val acknowledged = withTimeoutOrNull(TIMEOUT_MS) {
            harness.watchedPreferences.observePendingProviderMarks(1).first { it.isEmpty() }
        }
        assertTrue(acknowledged != null)
    }

    @Test
    fun `with AniList reads routed, an anime item answers from AniList and stops when routing ends`() = runBlocking {
        val harness = harness(aniListReadRouting = true)
        harness.awaitProvider(harness.repository)
        // The base source says watched, AniList says not.
        harness.providerWatched.value = setOf(SENTINEL, ANIME_MOVIE)

        assertTrue(harness.repository.watchedSoon(ANIME_MOVIE, expected = false))

        // AniList needs reconnection or the toggle goes off: read routing ends.
        harness.ownership.readRoutingActive.value = false
        assertTrue(harness.repository.watchedSoon(ANIME_MOVIE, expected = true))
    }

    @Test
    fun `without an AniList provider registered the base alone answers`() = runBlocking {
        val harness = harness(aniListReadRouting = true, registerAniList = false)
        harness.awaitProvider(harness.repository)
        harness.providerWatched.value = setOf(SENTINEL, ANIME_MOVIE)

        assertTrue(harness.repository.watchedSoon(ANIME_MOVIE, expected = true))
    }

    @Test
    fun `with Nuvio Sync as the source there is no active provider whatever AniList's state`() = runBlocking {
        val harness = harness(source = WatchProgressSource.NUVIO_SYNC, aniListReadRouting = true)
        delay(500)

        assertFalse(harness.repository.hasActiveTrackingProgressProvider())
    }

    @Test
    fun `an anime episode video id goes to AniList once its parent was seen, else null`() = runBlocking {
        val harness = harness(aniListReadRouting = true)
        harness.awaitProvider(harness.repository)

        assertNull(harness.repository.isWatchedByVideoId("kitsu:7442:3", 3))

        harness.repository.isWatched(ANIME_MOVIE, "kitsu:7442:3", 1, 3).first()
        assertEquals(true, harness.repository.isWatchedByVideoId("kitsu:7442:3", 3))
    }

    private class Harness(
        val watchedPreferences: WatchedItemsPreferences,
        val providerWatched: MutableStateFlow<Set<String>>,
        val providerReported: MutableStateFlow<Set<String>>,
        val aniListReported: MutableStateFlow<Set<String>>,
        val ownership: FakeAniListOwnership,
        val newRepository: () -> WatchProgressRepositoryImpl
    ) {
        val repository = newRepository()

        /** The provider's sentinel id shows once the repository reads from the provider. */
        suspend fun awaitProvider(repository: WatchProgressRepositoryImpl) {
            assertTrue("the provider never became the source", repository.watchedIdsSoon { SENTINEL in it })
        }
    }

    private fun harness(
        source: WatchProgressSource = WatchProgressSource.TRAKT,
        sourceBar: suspend () -> Double? = { null },
        aniListReadRouting: Boolean = false,
        registerAniList: Boolean = true
    ): Harness {
        val profileManager = mockk<ProfileManager>()
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), any()) } returns store
        val watchedPreferences = WatchedItemsPreferences(factory, profileManager)

        val providerWatched = MutableStateFlow(setOf(SENTINEL))
        val providerReported = MutableStateFlow(setOf(SENTINEL))
        val provider = mockk<TrackingProgressProvider>(relaxed = true)
        every { provider.providerId } returns TrackingProviderId.TRAKT
        every { provider.isAuthenticated } returns MutableStateFlow(true)
        coEvery { provider.completionThresholdPercent(any()) } coAnswers { sourceBar() }
        every { provider.watchedMovieIds } returns providerWatched
        every { provider.reportedWatchedMovieIds } returns providerReported
        every { provider.isWatched(any(), any(), any(), any()) } answers {
            val contentId = firstArg<String>()
            providerWatched.map { contentId in it }
        }

        val aniListReported = MutableStateFlow(emptySet<String>())
        val aniList = mockk<TrackingProgressProvider>(relaxed = true)
        every { aniList.providerId } returns TrackingProviderId.ANILIST
        every { aniList.isAuthenticated } returns MutableStateFlow(true)
        every { aniList.watchedMovieIds } returns aniListReported
        every { aniList.reportedWatchedMovieIds } returns aniListReported
        every { aniList.remoteProgressLoaded } returns MutableStateFlow(true)
        every { aniList.allProgress } returns MutableStateFlow(emptyList())
        every { aniList.nextUpSeeds } returns MutableStateFlow(emptyList())
        every { aniList.watchedItems } returns MutableStateFlow(emptyList())
        every { aniList.isWatched(any(), any(), any(), any()) } answers {
            val contentId = firstArg<String>()
            aniListReported.map { contentId in it }
        }
        every { aniList.isWatchedByVideoId(any(), any()) } returns true
        every { provider.isWatchedByVideoId(any(), any()) } returns false
        val ownership = FakeAniListOwnership(aniListReadRouting)

        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true)
        coEvery { progressPreferences.getAllRawEntries(any()) } returns emptyMap()
        every { progressPreferences.allProgress } returns flowOf(emptyList())
        val traktSettings = mockk<TraktSettingsDataStore>(relaxed = true)
        every { traktSettings.watchProgressSource } returns MutableStateFlow(source)
        val authManager = mockk<AuthManager>(relaxed = true)
        every { authManager.isAuthenticated } returns false

        return Harness(watchedPreferences, providerWatched, providerReported, aniListReported, ownership) {
            WatchProgressRepositoryImpl(
                watchProgressPreferences = progressPreferences,
                traktSettingsDataStore = traktSettings,
                watchProgressSettingsDataStore = mockk(relaxed = true),
                watchProgressSyncService = mockk(relaxed = true),
                watchedItemsPreferences = watchedPreferences,
                watchedItemsSyncService = mockk(relaxed = true),
                authManager = authManager,
                metaRepository = mockk(relaxed = true),
                tmdbService = mockk(relaxed = true),
                profileManager = profileManager,
                trackingProgressProviders = TrackingProgressProviderRegistry(
                    if (registerAniList) setOf(provider, aniList) else setOf(provider)
                ),
                trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
                mutationStore = mockk(relaxed = true),
                serverWatched = mockk(relaxed = true),
                addonEventDispatcher = mockk(relaxed = true),
                aniListOwnership = ownership
            )
        }
    }

    private fun progress(contentId: String, type: String) = WatchProgress(
        contentId = contentId,
        contentType = type,
        name = contentId,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = contentId,
        season = null,
        episode = null,
        episodeTitle = null,
        position = 1L,
        duration = 1L,
        lastWatched = 100L
    )

    private companion object {
        suspend fun WatchProgressRepositoryImpl.watchedIdsSoon(predicate: (Set<String>) -> Boolean): Boolean =
            withTimeoutOrNull(TIMEOUT_MS) { observeWatchedMovieIds().first(predicate) } != null

        suspend fun WatchProgressRepositoryImpl.watchedSoon(contentId: String, expected: Boolean): Boolean =
            withTimeoutOrNull(TIMEOUT_MS) { isWatched(contentId).first { it == expected } } != null

        const val VIDEO = "yt_id:abc123"
        const val MOVIE = "tt0000001"
        const val SENTINEL = "tt9999999"
        const val ANIME_MOVIE = "mal:5114"
        const val TIMEOUT_MS = 5_000L
    }
}
