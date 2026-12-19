package com.nuvio.tv.data.repository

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
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.domain.model.WatchProgress
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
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
    }

    @Test
    fun `a progress write for an AniList-owned item reaches the AniList provider`() = runBlocking {
        val harness = Harness()
        // The AniList route settles after a short debounce.
        delay(500)

        harness.repository.saveProgress(episode("mal:5114", 1, 3), announce = false)

        assertEquals(listOf("mal:5114"), harness.aniListProvider.optimistic)
    }

    @Test
    fun `an unannounced save of mal 1 episode 3 is a quiet AniList update`() = runBlocking {
        val harness = Harness()
        delay(500)

        harness.repository.saveProgress(episode("mal:1", 1, 3), announce = false)

        assertEquals(listOf("mal:1"), harness.aniListProvider.optimistic)
        assertEquals(listOf(true), harness.aniListProvider.quietFlags)
    }

    @Test
    fun `an announced save of mal 1 episode 3 is a loud AniList update`() = runBlocking {
        val harness = Harness()
        delay(500)

        harness.repository.saveProgress(episode("mal:1", 1, 3), announce = true)

        assertEquals(listOf("mal:1"), harness.aniListProvider.optimistic)
        assertEquals(listOf(false), harness.aniListProvider.quietFlags)
    }

    @Test
    fun `a progress write for tt0944947 stays local and no tracker is called`() = runBlocking {
        val harness = Harness()

        harness.repository.saveProgress(movie("tt0944947"), announce = false)

        assertEquals(emptyList<String>(), harness.aniListProvider.optimistic)
        coVerify { harness.progressPreferences.saveProgress(match { it.contentId == "tt0944947" }, any()) }
    }

    @Test
    fun `with only AniList bound, mal 1535 finished at 100 percent reaches the AniList provider and the writer`() = runBlocking {
        val harness = Harness()
        delay(500)

        harness.repository.saveProgress(episode("mal:1535", 1, 1), announce = false)
        assertEquals(listOf("mal:1535"), harness.aniListProvider.optimistic)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:1535", 1, 1)))
        assertEquals(listOf(1535L), harness.aniList.adds.single().map { it.media.ids.mal })
    }

    @Test
    fun `AniList disconnected, a progress write for mal 1535 is local only`() = runBlocking {
        val harness = Harness(connected = false)

        delay(500)

        harness.repository.saveProgress(episode("mal:1535", 1, 1), announce = true)

        assertEquals(emptyList<String>(), harness.aniListProvider.optimistic)
        assertEquals(0, harness.aniList.adds.size)
        coVerify { harness.progressPreferences.saveProgress(match { it.contentId == "mal:1535" }, any()) }
    }

    @Test
    fun `a tt item alone calls no tracker`() = runBlocking {
        val harness = Harness()

        harness.repository.markAsCompletedBatch(listOf(movie("tt0944947")))
        harness.repository.removeFromHistory("tt0944947")

        assertEquals(0, harness.aniList.adds.size)
        assertEquals(0, harness.aniList.removals.size)
    }

    @Test
    fun `removing an anilist item calls only the AniList writer`() = runBlocking {
        val harness = Harness()

        harness.repository.removeFromHistory("anilist:21", season = 1, episode = 2)

        assertEquals(listOf(21L), harness.aniList.removals.single().map { it.ids.anilist })
    }

    @Test
    fun `a tmdb item is not sent to any tracker`() = runBlocking {
        val harness = Harness()

        harness.repository.removeFromHistory("tmdb:1396", season = 1, episode = 2)

        assertEquals(0, harness.aniList.removals.size)
    }

    @Test
    fun `AniList disconnected, a mal item is written locally only`() = runBlocking {
        val harness = Harness(connected = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:1535", 1, 1)))

        assertEquals(0, harness.aniList.adds.size)
    }

    @Test
    fun `with the toggle off AniList gets nothing`() = runBlocking {
        val harness = Harness(useAniListForAnime = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))

        assertEquals(0, harness.aniList.adds.size)
    }

    @Test
    fun `without an AniList writer the owned items are dropped without error`() = runBlocking {
        val harness = Harness(registerAniListWriter = false)

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))
        harness.repository.removeFromHistory("mal:5114", season = 1, episode = 3)

    }

    @Test
    fun `an AniList failure does not fail the local write`() = runBlocking {
        val harness = Harness(aniListFailure = IllegalStateException("offline"))

        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), movie("tt0944947")))

        assertEquals(1, harness.aniList.adds.size)
    }

    private class Harness(
        useAniListForAnime: Boolean = true,
        connected: Boolean = true,
        registerAniListWriter: Boolean = true,
        aniListFailure: Throwable? = null
    ) {
        val aniList = RecordingWriter(TrackingProviderId.ANILIST, aniListFailure)
        val repository: WatchProgressRepositoryImpl
        val aniListProvider = RecordingProvider(TrackingProviderId.ANILIST)
        val progressPreferences: WatchProgressPreferences

        init {
            val profileManager = mockk<ProfileManager>()
            every { profileManager.activeProfileId } returns MutableStateFlow(1)
            progressPreferences = mockk<WatchProgressPreferences>(relaxed = true)
            coEvery { progressPreferences.getAllRawEntries(any()) } returns emptyMap()
            every { progressPreferences.allProgress } returns flowOf(emptyList())
            val writers = if (registerAniListWriter) setOf(aniList) else emptySet()

            repository = WatchProgressRepositoryImpl(
                watchProgressPreferences = progressPreferences,
                watchProgressSettingsDataStore = mockk(relaxed = true),
                watchedItemsPreferences = mockk(relaxed = true),
                metaRepository = mockk(relaxed = true),
                tmdbService = mockk(relaxed = true),
                profileManager = profileManager,
                trackingProgressProviders = TrackingProgressProviderRegistry(setOf(aniListProvider)),
                trackingHistoryWriters = TrackingHistoryWriterRegistry(writers),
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
        override val readRoutingActive: StateFlow<Boolean> =
            MutableStateFlow(useAniListForAnime && state is AniListAuthState.Connected)
        override fun isAniListContentId(contentId: String?) =
            contentId != null && (contentId.startsWith("mal:") || contentId.startsWith("anilist:"))
    }

    /** A progress provider that records the contents it was handed an optimistic write for. */
    private class RecordingProvider(override val providerId: TrackingProviderId) :
        TrackingProgressProvider by mockk<TrackingProgressProvider>(relaxed = true) {
        override val isAuthenticated = MutableStateFlow(true)
        val optimistic = mutableListOf<String>()
        val quietFlags = mutableListOf<Boolean>()

        override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
            optimistic += progress.contentId
            quietFlags += quiet
        }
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
