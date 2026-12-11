package com.nuvio.tv.core.tracking

import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutedTrackingProgressProviderTest {

    private val simkl = FakeProgressProvider(TrackingProviderId.SIMKL)
    private val aniList = FakeProgressProvider(TrackingProviderId.ANILIST)
    private val routed = RoutedTrackingProgressProvider(simkl, aniList, ::isAniListId)

    @Test
    fun `isWatched asks AniList for an AniList id and Simkl for any other`() = runBlocking {
        aniList.watchedIds.value = setOf(ANIME)
        simkl.watchedIds.value = setOf(SHOW)

        assertTrue(routed.isWatched(ANIME, null, 1, 3).first())
        assertTrue(routed.isWatched(SHOW, null, 1, 1).first())

        assertEquals(listOf("isWatched:$ANIME"), aniList.calls)
        assertEquals(listOf("isWatched:$SHOW"), simkl.calls)
    }

    @Test
    fun `isWatched routes an anime episode by its content id, not its kitsu video id`() = runBlocking {
        routed.isWatched("mal:16498", "kitsu:7442:3", 1, 3).first()

        assertEquals(listOf("isWatched:mal:16498"), aniList.calls)
        assertEquals(emptyList<String>(), simkl.calls)
    }

    @Test
    fun `a kitsu video id whose AniList parent was seen goes to AniList`() = runBlocking {
        aniList.watchedByVideoId = true
        simkl.watchedByVideoId = false
        routed.isWatched("mal:16498", "kitsu:7442:3", 1, 3).first()

        assertEquals(true, routed.isWatchedByVideoId("kitsu:7442:5", 5))
        assertTrue("byVideoId:kitsu:7442:5" in aniList.calls)
        assertFalse(simkl.calls.any { it.startsWith("byVideoId") })
    }

    @Test
    fun `an unknown kitsu video id gets null and reaches neither provider`() {
        aniList.watchedByVideoId = true
        simkl.watchedByVideoId = true

        assertNull(routed.isWatchedByVideoId("kitsu:9999:1", 1))
        assertEquals(emptyList<String>(), aniList.calls)
        assertEquals(emptyList<String>(), simkl.calls)
    }

    @Test
    fun `a non-kitsu video id goes to the base`() {
        simkl.watchedByVideoId = true

        assertEquals(true, routed.isWatchedByVideoId("tt0903747:1:2", 2))
        assertEquals(emptyList<String>(), aniList.calls)
    }

    @Test
    fun `watched show episodes take AniList's anime and the base's everything else`() = runBlocking {
        simkl.showEpisodes = mapOf(
            ANIME to setOf(1 to 1),
            SHOW to setOf(1 to 1, 1 to 2)
        )
        aniList.showEpisodes = mapOf(ANIME to (1..12).map { 1 to it }.toSet())

        val merged = routed.watchedShowEpisodes()

        assertEquals(setOf(ANIME, SHOW), merged.keys)
        assertEquals(12, merged.getValue(ANIME).size)
        assertTrue((1 to 12) in merged.getValue(ANIME))
        assertEquals(setOf(1 to 1, 1 to 2), merged.getValue(SHOW))
    }

    @Test
    fun `next up seeds drop the base's anime seeds and add AniList's`() = runBlocking {
        simkl.seeds.value = listOf(progress(ANIME, lastWatched = 1L), progress(SHOW, lastWatched = 2L))
        aniList.seeds.value = listOf(progress(ANIME, lastWatched = 3L))

        val seeds = routed.nextUpSeeds.first()

        assertEquals(listOf(SHOW to 2L, ANIME to 3L), seeds.map { it.contentId to it.lastWatched })
    }

    @Test
    fun `watched movie ids drop the base's mal and anilist ids and add AniList's`() = runBlocking {
        simkl.watchedIds.value = setOf("tt0000001", "mal:1", "anilist:2")
        aniList.watchedIds.value = setOf("mal:3")

        assertEquals(setOf("tt0000001", "mal:3"), routed.watchedMovieIds.first())
    }

    @Test
    fun `reported watched ids carry AniList's reports, not the base's anime reports`() = runBlocking {
        simkl.watchedIds.value = setOf("tt0000001", "mal:1")
        aniList.watchedIds.value = setOf("mal:3")

        assertEquals(setOf("tt0000001", "mal:3"), routed.reportedWatchedMovieIds.first())
    }

    @Test
    fun `all progress and watched items are merged the same way`() = runBlocking {
        simkl.progress.value = listOf(progress(ANIME, 1L), progress(SHOW, 2L))
        aniList.progress.value = listOf(progress(ANIME, 3L))
        simkl.items.value = listOf(watched(ANIME), watched(SHOW))
        aniList.items.value = listOf(watched("anilist:9"))

        assertEquals(listOf(SHOW to 2L, ANIME to 3L), routed.allProgress.first().map { it.contentId to it.lastWatched })
        assertEquals(listOf(SHOW, "anilist:9"), routed.watchedItems.first().map { it.contentId })
    }

    @Test
    fun `refresh reaches both providers even when one fails`() = runBlocking {
        simkl.refreshFailure = IllegalStateException("simkl down")
        aniList.refreshDelayMs = 50

        val error = runCatching { routed.refresh(TrackingRefreshIntent.USER_INITIATED) }.exceptionOrNull()

        assertEquals("simkl down", error?.message)
        assertEquals(listOf("refresh", "refreshed"), aniList.calls)
        assertEquals(listOf("refresh"), simkl.calls)
    }

    @Test
    fun `remote progress is loaded once both have loaded`() = runBlocking {
        simkl.loaded.value = true
        aniList.loaded.value = false
        assertFalse(routed.remoteProgressLoaded.first())

        aniList.loaded.value = true
        assertTrue(routed.remoteProgressLoaded.first())
    }

    @Test
    fun `optimistic writes reach only the owner`() {
        routed.applyOptimisticRemoval(ANIME, 1, 8)
        routed.applyOptimisticProgress(progress(SHOW, 1L), quiet = false)

        assertEquals(listOf("optimisticRemoval:$ANIME"), aniList.calls)
        assertEquals(listOf("optimisticProgress:$SHOW"), simkl.calls)
    }

    @Test
    fun `clearing optimistic state clears both`() {
        routed.clearOptimistic()

        assertEquals(listOf("clearOptimistic"), aniList.calls)
        assertEquals(listOf("clearOptimistic"), simkl.calls)
    }

    @Test
    fun `per-content calls go to the owner`() = runBlocking {
        aniList.hidden = setOf(ANIME)
        simkl.hidden = setOf(SHOW)
        assertTrue(routed.isHiddenFromProgress(ANIME))
        assertTrue(routed.isHiddenFromProgress(SHOW))

        routed.removeProgress(ANIME, 1, 2)
        routed.normalizeParentContentId(SHOW, null)

        assertEquals(listOf("hidden:$ANIME", "remove:$ANIME"), aniList.calls)
        assertEquals(listOf("hidden:$SHOW", "normalize:$SHOW"), simkl.calls)
    }

    @Test
    fun `source-wide settings are the base's`() = runBlocking {
        simkl.threshold = 80.0
        aniList.threshold = 50.0

        assertEquals(TrackingProviderId.SIMKL, routed.providerId)
        assertEquals(80.0, routed.completionThresholdPercent(null)!!, 0.0)
    }

    private class FakeProgressProvider(override val providerId: TrackingProviderId) : TrackingProgressProvider {
        val calls = mutableListOf<String>()
        val watchedIds = MutableStateFlow(emptySet<String>())
        val seeds = MutableStateFlow(emptyList<WatchProgress>())
        val progress = MutableStateFlow(emptyList<WatchProgress>())
        val items = MutableStateFlow(emptyList<WatchedItem>())
        val loaded = MutableStateFlow(true)
        var showEpisodes: Map<String, Set<Pair<Int, Int>>> = emptyMap()
        var watchedByVideoId: Boolean? = null
        var hidden: Set<String> = emptySet()
        var threshold: Double? = null
        var refreshFailure: Throwable? = null
        var refreshDelayMs = 0L

        override val isAuthenticated: Flow<Boolean> = flowOf(true)
        override val allProgress: Flow<List<WatchProgress>> = progress
        override val remoteProgressLoaded: Flow<Boolean> = loaded
        override val nextUpSeeds: Flow<List<WatchProgress>> = seeds
        override val watchedMovieIds: Flow<Set<String>> = watchedIds
        override val watchedItems: Flow<List<WatchedItem>> = items

        override fun episodeProgress(contentId: String): Flow<Map<Pair<Int, Int>, WatchProgress>> =
            flowOf(emptyMap())

        override fun airedEpisodeOrder(contentId: String): Flow<List<Pair<Int, Int>>> = flowOf(emptyList())

        override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?): Flow<Boolean> {
            calls += "isWatched:$contentId"
            return flowOf(contentId in watchedIds.value)
        }

        override suspend fun watchedShowEpisodes(): Map<String, Set<Pair<Int, Int>>> = showEpisodes

        override suspend fun showIdSiblings(): Map<String, Set<String>> = emptyMap()

        override fun isWatchedByVideoId(videoId: String, episode: Int): Boolean? {
            calls += "byVideoId:$videoId"
            return watchedByVideoId
        }

        override suspend fun refresh(intent: TrackingRefreshIntent) {
            calls += "refresh"
            refreshFailure?.let { throw it }
            delay(refreshDelayMs)
            calls += "refreshed"
        }

        override suspend fun removeProgress(contentId: String, season: Int?, episode: Int?) {
            calls += "remove:$contentId"
        }

        override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
            calls += "optimisticProgress:${progress.contentId}"
        }

        override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) {
            calls += "optimisticRemoval:$contentId"
        }

        override fun clearOptimistic() {
            calls += "clearOptimistic"
        }

        override fun isHiddenFromProgress(contentId: String): Boolean {
            calls += "hidden:$contentId"
            return contentId in hidden
        }

        override fun normalizeParentContentId(parentContentId: String, videoId: String?): String {
            calls += "normalize:$parentContentId"
            return parentContentId
        }

        override suspend fun prepareNextUpSeed(progress: WatchProgress): WatchProgress = progress

        override suspend fun completionThresholdPercent(contentEndPercent: Double?): Double? = threshold
    }

    private companion object {
        const val ANIME = "mal:5114"
        const val SHOW = "tt0903747"

        fun isAniListId(contentId: String?): Boolean =
            contentId != null && (contentId.startsWith("mal:") || contentId.startsWith("anilist:"))

        fun progress(contentId: String, lastWatched: Long) = WatchProgress(
            contentId = contentId,
            contentType = "series",
            name = contentId,
            poster = null,
            backdrop = null,
            logo = null,
            videoId = contentId,
            season = 1,
            episode = 1,
            episodeTitle = null,
            position = 1L,
            duration = 1L,
            lastWatched = lastWatched
        )

        fun watched(contentId: String) = WatchedItem(
            contentId = contentId,
            contentType = "series",
            title = contentId,
            season = 1,
            episode = 1,
            watchedAt = 1L
        )
    }
}
