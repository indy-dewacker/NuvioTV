package com.nuvio.tv.data.repository

import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingHistoryItem
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingMutationResult
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.isAniListOwned
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.domain.model.WatchProgress
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** ADR-0001: history writes for AniList-owned items go to AniList; every other item stays local. */
class WatchProgressRepositoryHistoryRoutingTest {

    @Test
    fun `an AniList owned item reaches AniList and a tt item stays local with no tracker called`() = runBlocking {
        val harness = Harness()

        harness.repository.markAsCompletedBatch(
            listOf(
                episode("mal:5114", 1, 3),
                episode("mal:5114", 1, 4),
                movie("tt0944947")
            )
        )

        assertEquals(1, harness.aniList.adds.size)
        assertEquals(listOf(5114L, 5114L), harness.aniList.adds.single().map { it.media.ids.mal })
        assertEquals(listOf(3, 4), harness.aniList.adds.single().map { it.media.episode?.number })
        assertEquals(0, harness.simkl.adds.size)
    }

    @Test
    fun `a tt item alone calls no tracker`() = runBlocking {
        val harness = Harness()

        harness.repository.markAsCompletedBatch(listOf(movie("tt0944947")))
        harness.repository.removeFromHistory("tt0944947")

        assertEquals(0, harness.aniList.adds.size)
        assertEquals(0, harness.aniList.removals.size)
        assertEquals(0, harness.simkl.adds.size)
        assertEquals(0, harness.simkl.removals.size)
    }

    @Test
    fun `removing an anilist item calls only the AniList writer`() = runBlocking {
        val harness = Harness()

        harness.repository.removeFromHistory("anilist:21", season = 1, episode = 2)

        assertEquals(listOf(21L), harness.aniList.removals.single().map { it.ids.anilist })
        assertEquals(0, harness.simkl.removals.size)
    }

    @Test
    fun `a tmdb item is not sent to any tracker`() = runBlocking {
        val harness = Harness()

        harness.repository.removeFromHistory("tmdb:1396", season = 1, episode = 2)

        assertEquals(0, harness.simkl.removals.size)
        assertEquals(0, harness.aniList.removals.size)
    }

    @Test
    fun `AniList disconnected, a mal item is written locally only`() = runBlocking {
        val harness = Harness(connected = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:1535", 1, 1)))

        assertEquals(0, harness.aniList.adds.size)
        assertEquals(0, harness.simkl.adds.size)
    }

    @Test
    fun `with the toggle off AniList gets nothing`() = runBlocking {
        val harness = Harness(useAniListForAnime = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))

        assertEquals(0, harness.aniList.adds.size)
        assertEquals(0, harness.simkl.adds.size)
    }

    @Test
    fun `without an AniList writer the owned items are dropped without error`() = runBlocking {
        val harness = Harness(registerAniListWriter = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))
        harness.repository.removeFromHistory("mal:5114", season = 1, episode = 3)

        assertEquals(0, harness.simkl.adds.size)
        assertEquals(0, harness.simkl.removals.size)
    }

    @Test
    fun `an AniList failure does not fail the local write`() = runBlocking {
        val harness = Harness(aniListFailure = IllegalStateException("offline"))

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))

        assertEquals(1, harness.aniList.adds.size)
        assertEquals(0, harness.simkl.adds.size)
    }

    private class Harness(
        useAniListForAnime: Boolean = true,
        connected: Boolean = true,
        registerAniListWriter: Boolean = true,
        aniListFailure: Throwable? = null,
        simklFailure: Throwable? = null
    ) {
        val aniList = RecordingWriter(TrackingProviderId.ANILIST, aniListFailure)
        val simkl = RecordingWriter(TrackingProviderId.SIMKL, simklFailure)
        val repository: WatchProgressRepositoryImpl

        init {
            val profileManager = mockk<ProfileManager>()
            every { profileManager.activeProfileId } returns MutableStateFlow(1)
            val simklProvider = mockk<TrackingProgressProvider>(relaxed = true)
            every { simklProvider.providerId } returns TrackingProviderId.SIMKL
            every { simklProvider.isAuthenticated } returns MutableStateFlow(true)
            val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true)
            coEvery { progressPreferences.getAllRawEntries(any()) } returns emptyMap()
            every { progressPreferences.allProgress } returns flowOf(emptyList())
            val traktSettings = mockk<TraktSettingsDataStore>(relaxed = true)
            val authManager = mockk<AuthManager>(relaxed = true)
            every { authManager.isAuthenticated } returns false
            val writers = if (registerAniListWriter) setOf(aniList, simkl) else setOf(simkl)

            repository = WatchProgressRepositoryImpl(
                watchProgressPreferences = progressPreferences,
                traktSettingsDataStore = traktSettings,
                layoutPreferenceDataStore = mockk(relaxed = true),
                watchProgressSyncService = mockk(relaxed = true),
                watchedItemsPreferences = mockk(relaxed = true),
                watchedItemsSyncService = mockk(relaxed = true),
                authManager = authManager,
                metaRepository = mockk(relaxed = true),
                tmdbService = mockk(relaxed = true),
                profileManager = profileManager,
                trackingProgressProviders = TrackingProgressProviderRegistry(setOf(simklProvider)),
                trackingHistoryWriters = TrackingHistoryWriterRegistry(writers),
                mutationStore = mockk(relaxed = true),
                serverWatched = mockk(relaxed = true),
                addonEventDispatcher = mockk(relaxed = true),
                aniListOwnership = RuleOwnership(useAniListForAnime, connected)
            )
        }
    }

    private class RuleOwnership(private val useAniListForAnime: Boolean, connected: Boolean) : AniListOwnership {
        private val state: AniListAuthState =
            if (connected) AniListAuthState.Connected(42, "neo", 2_000_000_000_000L) else AniListAuthState.Disconnected
        override fun ownsWrite(media: TrackingMediaReference) = isAniListOwned(media.ids, state, useAniListForAnime)
        override val readRoutingActive: StateFlow<Boolean> = MutableStateFlow(false)
        override fun isAniListContentId(contentId: String?) = error("unused")
    }

    private class RecordingWriter(
        override val providerId: TrackingProviderId,
        private val failure: Throwable?
    ) : TrackingHistoryWriter {
        val adds = mutableListOf<List<TrackingHistoryItem>>()
        val removals = mutableListOf<List<TrackingMediaReference>>()

        override suspend fun addToHistory(profileId: Int, items: Collection<TrackingHistoryItem>): TrackingMutationResult {
            adds += items.toList()
            failure?.let { throw it }
            return TrackingMutationResult(attemptedCount = items.size)
        }

        override suspend fun removeFromHistory(
            profileId: Int,
            items: Collection<TrackingMediaReference>
        ): TrackingMutationResult {
            removals += items.toList()
            failure?.let { throw it }
            return TrackingMutationResult(attemptedCount = items.size)
        }
    }

    private fun episode(contentId: String, season: Int, number: Int) = progress(contentId, "series", season, number)

    private fun movie(contentId: String) = progress(contentId, "movie", null, null)

    private fun progress(contentId: String, type: String, season: Int?, number: Int?) = WatchProgress(
        contentId = contentId,
        contentType = type,
        name = contentId,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = if (season == null) contentId else "$contentId:$season:$number",
        season = season,
        episode = number,
        episodeTitle = null,
        position = 1L,
        duration = 1L,
        lastWatched = 100L
    )
}
