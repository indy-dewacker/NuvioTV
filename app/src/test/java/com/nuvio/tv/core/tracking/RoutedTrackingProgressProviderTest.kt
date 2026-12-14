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

    private val aniList = FakeProgressProvider(TrackingProviderId.ANILIST)
    private val routed = RoutedTrackingProgressProvider(aniList, ::isAniListId)

    @Test
    fun `isWatched asks AniList for an AniList id and no tracker for any other`() = runBlocking {
        aniList.watchedIds.value = setOf(ANIME, SHOW)

        assertTrue(routed.isWatched(ANIME, null, 1, 3).first())
        assertFalse(routed.isWatched(SHOW, null, 1, 1).first())

        assertEquals(listOf("isWatched:$ANIME"), aniList.calls)
    }

    @Test
    fun `isWatched routes an anime episode by its content id, not its kitsu video id`() = runBlocking {
        routed.isWatched("mal:16498", "kitsu:7442:3", 1, 3).first()

        assertEquals(listOf("isWatched:mal:16498"), aniList.calls)
    }

    @Test
    fun `a kitsu video id whose AniList parent was seen goes to AniList`() = runBlocking {
        aniList.watchedByVideoId = true
        routed.isWatched("mal:16498", "kitsu:7442:3", 1, 3).first()

        assertEquals(true, routed.isWatchedByVideoId("kitsu:7442:5", 5))
        assertTrue("byVideoId:kitsu:7442:5" in aniList.calls)
    }

    @Test
    fun `an unknown kitsu video id and a non-kitsu one get null and reach no tracker`() {
        aniList.watchedByVideoId = true

        assertNull(routed.isWatchedByVideoId("kitsu:9999:1", 1))
        assertNull(routed.isWatchedByVideoId("tt0903747:1:2", 2))
        assertEquals(emptyList<String>(), aniList.calls)
    }

    @Test
    fun `watched show episodes carry only AniList's anime`() = runBlocking {
        aniList.showEpisodes = mapOf(
            ANIME to (1..12).map { 1 to it }.toSet(),
            SHOW to setOf(1 to 1)
        )

        val merged = routed.watchedShowEpisodes()

        assertEquals(setOf(ANIME), merged.keys)
        assertEquals(12, merged.getValue(ANIME).size)
    }

    @Test
    fun `aggregates carry only the AniList-owned entries`() = runBlocking {
        aniList.seeds.value = listOf(progress(ANIME, 3L), progress(SHOW, 4L))
        aniList.progress.value = listOf(progress(ANIME, 3L), progress(SHOW, 4L))
        aniList.items.value = listOf(watched("anilist:9"), watched(SHOW))
        aniList.watchedIds.value = setOf("tt0000001", "mal:3", "anilist:2")

        assertEquals(listOf(ANIME), routed.nextUpSeeds.first().map { it.contentId })
        assertEquals(listOf(ANIME), routed.allProgress.first().map { it.contentId })
        assertEquals(listOf("anilist:9"), routed.watchedItems.first().map { it.contentId })
        assertEquals(setOf("mal:3", "anilist:2"), routed.watchedMovieIds.first())
        assertEquals(setOf("mal:3", "anilist:2"), routed.reportedWatchedMovieIds.first())
    }

    @Test
    fun `refresh reaches AniList`() = runBlocking {
        routed.refresh(TrackingRefreshIntent.USER_INITIATED)

        assertEquals(listOf("refresh", "refreshed"), aniList.calls)
    }

    @Test
    fun `optimistic writes reach AniList only for an AniList-owned item`() {
        routed.applyOptimisticRemoval(ANIME, 1, 8)
        routed.applyOptimisticProgress(progress(SHOW, 1L), quiet = false)
        routed.applyOptimisticProgress(progress("mal:1535", 1L), quiet = false)

        assertEquals(listOf("optimisticRemoval:$ANIME", "optimisticProgress:mal:1535"), aniList.calls)
    }

    @Test
    fun `per-content calls reach AniList only for an AniList-owned item`() = runBlocking {
        aniList.hidden = setOf(ANIME, SHOW)
        assertTrue(routed.isHiddenFromProgress(ANIME))
        assertFalse(routed.isHiddenFromProgress(SHOW))

        routed.removeProgress(ANIME, 1, 2)
        routed.removeProgress(SHOW, 1, 2)
        assertEquals(SHOW, routed.normalizeParentContentId(SHOW, null))

        assertEquals(listOf("hidden:$ANIME", "remove:$ANIME"), aniList.calls)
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
