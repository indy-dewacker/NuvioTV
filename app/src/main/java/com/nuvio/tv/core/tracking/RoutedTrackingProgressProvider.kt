package com.nuvio.tv.core.tracking

import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * AniList's side of the progress routing while AniList owns anime (ADR-0001): items with an AniList
 * content id (`mal:` / `anilist:`) are read from and written to [aniList]. Every other item is local,
 * so the router answers nothing for it (empty, false, no-op) and calls no tracker. Aggregates carry
 * only AniList-owned entries; the caller merges them over its local data.
 */
class RoutedTrackingProgressProvider(
    private val aniList: TrackingProgressProvider,
    private val isAniListContentId: (String?) -> Boolean
) : TrackingProgressProvider {

    /**
     * Owners of the `kitsu:<id>` series whose episode video ids the app has asked about together
     * with their parent content id: true when that parent is AniList-owned.
     */
    private val kitsuSeriesOwnedByAniList = ConcurrentHashMap<String, Boolean>()

    private fun owns(contentId: String?): Boolean = isAniListContentId(contentId)

    override val providerId: TrackingProviderId
        get() = aniList.providerId

    override val isAuthenticated: Flow<Boolean>
        get() = aniList.isAuthenticated

    override val allProgress: Flow<List<WatchProgress>>
        get() = aniList.allProgress.map { items -> items.filter { owns(it.contentId) } }

    override val remoteProgressLoaded: Flow<Boolean>
        get() = aniList.remoteProgressLoaded

    override val nextUpSeeds: Flow<List<WatchProgress>>
        get() = aniList.nextUpSeeds.map { items -> items.filter { owns(it.contentId) } }

    override val rewatchingSeriesIds: Flow<Set<String>>
        get() = aniList.rewatchingSeriesIds.map { ids -> ids.filterTo(linkedSetOf()) { owns(it) } }

    override val watchedMovieIds: Flow<Set<String>>
        get() = aniList.watchedMovieIds.map { ids -> ids.filterTo(linkedSetOf()) { owns(it) } }

    override val reportedWatchedMovieIds: Flow<Set<String>>
        get() = aniList.reportedWatchedMovieIds.map { ids -> ids.filterTo(linkedSetOf()) { owns(it) } }

    override val watchedItems: Flow<List<WatchedItem>>
        get() = aniList.watchedItems.map { items -> items.filter { owns(it.contentId) } }

    override fun episodeProgress(contentId: String): Flow<Map<Pair<Int, Int>, WatchProgress>> =
        if (owns(contentId)) aniList.episodeProgress(contentId) else flowOf(emptyMap())

    override fun airedEpisodeOrder(contentId: String): Flow<List<Pair<Int, Int>>> =
        if (owns(contentId)) aniList.airedEpisodeOrder(contentId) else flowOf(emptyList())

    override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?): Flow<Boolean> {
        rememberKitsuSeries(contentId, videoId)
        return if (owns(contentId)) aniList.isWatched(contentId, videoId, season, episode) else flowOf(false)
    }

    override suspend fun watchedShowEpisodes(): Map<String, Set<Pair<Int, Int>>> =
        aniList.watchedShowEpisodes().filterKeys(::owns)

    override suspend fun showIdSiblings(): Map<String, Set<String>> =
        aniList.showIdSiblings().filterKeys(::owns)

    /**
     * Anime episode video ids are `kitsu:<id>:<ep>` under a `mal:` parent, so the video id alone
     * does not name the owner. One whose series was seen with an AniList-owned parent goes to AniList;
     * any other gets null, so the caller falls back to the content-id path.
     */
    override fun isWatchedByVideoId(videoId: String, episode: Int): Boolean? {
        val series = kitsuSeriesKey(videoId) ?: return null
        return if (kitsuSeriesOwnedByAniList[series] == true) aniList.isWatchedByVideoId(videoId, episode) else null
    }

    override suspend fun refresh(intent: TrackingRefreshIntent) = aniList.refresh(intent)

    override suspend fun removeProgress(contentId: String, season: Int?, episode: Int?) {
        if (owns(contentId)) aniList.removeProgress(contentId, season, episode)
    }

    override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
        rememberKitsuSeries(progress.contentId, progress.videoId)
        if (owns(progress.contentId)) aniList.applyOptimisticProgress(progress, quiet)
    }

    override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) {
        if (owns(contentId)) aniList.applyOptimisticRemoval(contentId, season, episode)
    }

    override fun optimisticRestorePoint(contentId: String): () -> Unit =
        if (owns(contentId)) aniList.optimisticRestorePoint(contentId) else ({})

    override fun clearOptimistic() = aniList.clearOptimistic()

    override fun retainsLocalProgress(contentId: String): Boolean =
        owns(contentId) && aniList.retainsLocalProgress(contentId)

    override fun retainsLocalWatchedEpisode(item: WatchedItem): Boolean =
        owns(item.contentId) && aniList.retainsLocalWatchedEpisode(item)

    override fun isHiddenFromProgress(contentId: String): Boolean =
        owns(contentId) && aniList.isHiddenFromProgress(contentId)

    override fun shouldUseAsNextUpSeed(progress: WatchProgress, nowEpochMs: Long): Boolean =
        if (owns(progress.contentId)) aniList.shouldUseAsNextUpSeed(progress, nowEpochMs) else progress.isCompleted()

    override fun normalizeParentContentId(parentContentId: String, videoId: String?): String =
        if (owns(parentContentId)) aniList.normalizeParentContentId(parentContentId, videoId) else parentContentId

    override suspend fun prepareNextUpSeed(progress: WatchProgress): WatchProgress =
        if (owns(progress.contentId)) aniList.prepareNextUpSeed(progress) else progress

    private fun rememberKitsuSeries(contentId: String, videoId: String?) {
        val series = videoId?.let(::kitsuSeriesKey) ?: return
        kitsuSeriesOwnedByAniList[series] = owns(contentId)
    }

    private companion object {
        /** `kitsu:7442` for `kitsu:7442:3`; null for any other video id. */
        fun kitsuSeriesKey(videoId: String): String? {
            val parts = videoId.split(':')
            if (parts.size < 2 || !parts[0].equals("kitsu", ignoreCase = true) || parts[1].isBlank()) return null
            return "kitsu:${parts[1]}"
        }
    }
}
