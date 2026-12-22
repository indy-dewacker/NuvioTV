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
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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

    @Test
    fun `a mark whose local save fails reads back unwatched and sends nothing to AniList`() = runBlocking {
        val marks = listOf<suspend (WatchProgressRepositoryImpl) -> Unit>(
            { it.markAsCompleted(episode("mal:5114", 1, 3)) },
            { it.markAsCompletedBatch(listOf(episode("mal:5114", 1, 3), episode("mal:5114", 1, 4))) }
        )
        for (failing in LocalStore.entries) for (mark in marks) {
            val harness = Harness(failing = failing)
            delay(500)

            assertEquals("disk full", runCatching { mark(harness.repository) }.exceptionOrNull()?.message)

            assertEquals(emptySet<Pair<Int, Int>>(), harness.watchedOnAniList())
            assertEquals(0, harness.aniList.adds.size)
        }
    }

    @Test
    fun `an unmark whose local removal fails reads back watched and sends nothing to AniList`() = runBlocking {
        val unmarks = listOf<suspend (WatchProgressRepositoryImpl) -> Unit>(
            { it.removeFromHistory("mal:5114", "mal:5114:1:3", 1, 3) },
            { it.removeFromHistoryBatch("mal:5114", null, listOf(Triple(1, 3, "mal:5114:1:3"))) }
        )
        for (failing in LocalStore.entries) for (unmark in unmarks) {
            val harness = Harness(failing = failing)
            harness.aniListProvider.watched.value = setOf(1 to 3)
            delay(500)

            assertEquals("disk full", runCatching { unmark(harness.repository) }.exceptionOrNull()?.message)

            assertEquals(setOf(1 to 3), harness.watchedOnAniList())
            assertEquals(0, harness.aniList.removals.size)
        }
    }

    @Test
    fun `when only the AniList send fails the marks and unmarks stand`() = runBlocking {
        val harness = Harness(aniListFailure = IllegalStateException("offline"))
        delay(500)

        harness.repository.markAsCompleted(episode("mal:5114", 1, 3))
        harness.repository.markAsCompletedBatch(listOf(episode("mal:5114", 1, 4), episode("mal:5114", 1, 5)))

        assertEquals(setOf(1 to 3, 1 to 4, 1 to 5), harness.watchedOnAniList())
        assertEquals(2, harness.aniList.adds.size)

        harness.repository.removeFromHistory("mal:5114", "mal:5114:1:5", 1, 5)

        assertEquals(setOf(1 to 3, 1 to 4), harness.watchedOnAniList())
        assertEquals(1, harness.aniList.removals.size)
    }

    private enum class LocalStore { PROGRESS, WATCHED_ITEMS }

    private class Harness(
        connected: Boolean = true,
        registerAniListWriter: Boolean = true,
        aniListFailure: Throwable? = null,
        failing: LocalStore? = null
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
            val watchedItems = mockk<WatchedItemsPreferences>(relaxed = true)
            when (failing) {
                LocalStore.PROGRESS -> {
                    coEvery { progressPreferences.saveProgress(any(), any()) } throws IOException("disk full")
                    coEvery { progressPreferences.saveProgressBatch(any(), any()) } throws IOException("disk full")
                    coEvery { progressPreferences.removeProgress(any(), any(), any(), any()) } throws IOException("disk full")
                    coEvery { progressPreferences.removeProgressBatch(any(), any(), any()) } throws IOException("disk full")
                }
                LocalStore.WATCHED_ITEMS -> {
                    coEvery { watchedItems.markAsWatched(any(), any()) } throws IOException("disk full")
                    coEvery { watchedItems.markAsWatchedBatch(any(), any()) } throws IOException("disk full")
                    coEvery { watchedItems.unmarkAsWatched(any(), any(), any(), any()) } throws IOException("disk full")
                    coEvery { watchedItems.unmarkAsWatchedBatch(any(), any(), any()) } throws IOException("disk full")
                }
                null -> Unit
            }
            val writers = if (registerAniListWriter) setOf(aniList) else emptySet()

            repository = WatchProgressRepositoryImpl(
                watchProgressPreferences = progressPreferences,
                watchProgressSettingsDataStore = mockk(relaxed = true),
                watchedItemsPreferences = watchedItems,
                metaRepository = mockk(relaxed = true),
                profileManager = profileManager,
                trackingProgressProviders = TrackingProgressProviderRegistry(setOf(aniListProvider)),
                trackingHistoryWriters = TrackingHistoryWriterRegistry(writers),
                addonEventDispatcher = mockk(relaxed = true),
                aniListOwnership = RuleOwnership(connected)
            )
        }

        /** The episodes 1 to 5 of mal:5114 the repository reads back as watched. */
        suspend fun watchedOnAniList(): Set<Pair<Int, Int>> = (1..5)
            .filter { repository.isWatched("mal:5114", "mal:5114:1:$it", 1, it).first() }
            .map { 1 to it }
            .toSet()
    }

    private class RuleOwnership(connected: Boolean) : AniListOwnership {
        private val state: AniListAuthState =
            if (connected) AniListAuthState.Connected(42, "neo", 2_000_000_000_000L) else AniListAuthState.Disconnected
        override fun ownsWrite(media: TrackingMediaReference) = isAniListOwned(media.ids, state)
        override val readRoutingActive: StateFlow<Boolean> =
            MutableStateFlow(state is AniListAuthState.Connected)
        override fun isAniListContentId(contentId: String?) =
            contentId != null && (contentId.startsWith("mal:") || contentId.startsWith("anilist:"))
    }

    /** A progress provider that records the contents it was handed an optimistic write for. */
    private class RecordingProvider(override val providerId: TrackingProviderId) :
        TrackingProgressProvider by mockk<TrackingProgressProvider>(relaxed = true) {
        override val isAuthenticated = MutableStateFlow(true)
        val optimistic = mutableListOf<String>()
        val quietFlags = mutableListOf<Boolean>()
        val watched = MutableStateFlow(emptySet<Pair<Int, Int>>())

        override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
            optimistic += progress.contentId
            quietFlags += quiet
            watched.value += (progress.season ?: 0) to (progress.episode ?: 0)
        }

        override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) {
            watched.value -= (season ?: 0) to (episode ?: 0)
        }

        override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?) =
            watched.map { (season to episode) in it }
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
