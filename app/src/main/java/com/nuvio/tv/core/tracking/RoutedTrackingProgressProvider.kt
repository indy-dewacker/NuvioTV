package com.nuvio.tv.core.tracking

import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.supervisorScope

/**
 * The watch progress source while AniList owns anime reads (ADR-0001): items with an AniList
 * content id (`mal:` / `anilist:`) are read from [aniList], everything else from [base], the
 * profile's own source. Aggregates are the base's without its AniList-owned entries, plus AniList's,
 * so the base's own anime entries never decide what shows as watched. Nothing is removed from the
 * base. Source-wide settings are the base's, so code keyed on the profile's source keeps working.
 */
class RoutedTrackingProgressProvider(
    private val base: TrackingProgressProvider,
    private val aniList: TrackingProgressProvider,
    private val isAniListContentId: (String?) -> Boolean
) : TrackingProgressProvider {

    /**
     * Owners of the `kitsu:<id>` series whose episode video ids the app has asked about together
     * with their parent content id: true when that parent is AniList-owned.
     */
    private val kitsuSeriesOwnedByAniList = ConcurrentHashMap<String, Boolean>()

    private fun owner(contentId: String?): TrackingProgressProvider =
        if (isAniListContentId(contentId)) aniList else base

    override val providerId: TrackingProviderId
        get() = base.providerId

    override val isAuthenticated: Flow<Boolean>
        get() = base.isAuthenticated

    override val allProgress: Flow<List<WatchProgress>>
        get() = mergeLists(base.allProgress, aniList.allProgress, WatchProgress::contentId)

    override val remoteProgressLoaded: Flow<Boolean>
        get() = combine(base.remoteProgressLoaded, aniList.remoteProgressLoaded) { baseLoaded, aniListLoaded ->
            baseLoaded && aniListLoaded
        }.distinctUntilChanged()

    override val nextUpSeeds: Flow<List<WatchProgress>>
        get() = mergeLists(base.nextUpSeeds, aniList.nextUpSeeds, WatchProgress::contentId)

    override val watchedMovieIds: Flow<Set<String>>
        get() = mergeIds(base.watchedMovieIds, aniList.watchedMovieIds)

    override val reportedWatchedMovieIds: Flow<Set<String>>
        get() = mergeIds(base.reportedWatchedMovieIds, aniList.reportedWatchedMovieIds)

    override val ownsCompletedHistoryProjection: Boolean
        get() = base.ownsCompletedHistoryProjection

    override val clearsLocalProgressOnSelection: Boolean
        get() = base.clearsLocalProgressOnSelection

    override val watchedItems: Flow<List<WatchedItem>>
        get() = mergeLists(base.watchedItems, aniList.watchedItems, WatchedItem::contentId)

    override fun episodeProgress(contentId: String): Flow<Map<Pair<Int, Int>, WatchProgress>> =
        owner(contentId).episodeProgress(contentId)

    override fun airedEpisodeOrder(contentId: String): Flow<List<Pair<Int, Int>>> =
        owner(contentId).airedEpisodeOrder(contentId)

    override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?): Flow<Boolean> {
        rememberKitsuSeries(contentId, videoId)
        return owner(contentId).isWatched(contentId, videoId, season, episode)
    }

    override suspend fun watchedShowEpisodes(): Map<String, Set<Pair<Int, Int>>> =
        base.watchedShowEpisodes().filterKeys { contentId -> !isAniListContentId(contentId) } +
            aniList.watchedShowEpisodes()

    override suspend fun showIdSiblings(): Map<String, Set<String>> =
        base.showIdSiblings().filterKeys { contentId -> !isAniListContentId(contentId) } +
            aniList.showIdSiblings()

    /**
     * Anime episode video ids are `kitsu:<id>:<ep>` under a `mal:` parent, so the video id alone
     * does not name the owner. One whose series was seen with its parent goes to that parent's
     * owner; an unknown one gets null, so the caller falls back to the content-id path.
     */
    override fun isWatchedByVideoId(videoId: String, episode: Int): Boolean? {
        val series = kitsuSeriesKey(videoId) ?: return base.isWatchedByVideoId(videoId, episode)
        return when (kitsuSeriesOwnedByAniList[series]) {
            true -> aniList.isWatchedByVideoId(videoId, episode)
            false -> base.isWatchedByVideoId(videoId, episode)
            null -> null
        }
    }

    override suspend fun refresh(intent: TrackingRefreshIntent) {
        val failures = supervisorScope {
            listOf(base, aniList)
                .map { provider -> async { provider.refresh(intent) } }
                .mapNotNull { refresh -> runCatching { refresh.await() }.exceptionOrNull() }
        }
        failures.firstOrNull()?.let { first ->
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    override suspend fun removeProgress(contentId: String, season: Int?, episode: Int?) =
        owner(contentId).removeProgress(contentId, season, episode)

    override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
        rememberKitsuSeries(progress.contentId, progress.videoId)
        owner(progress.contentId).applyOptimisticProgress(progress, quiet)
    }

    override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) =
        owner(contentId).applyOptimisticRemoval(contentId, season, episode)

    override fun clearOptimistic() {
        base.clearOptimistic()
        aniList.clearOptimistic()
    }

    override fun retainsLocalProgress(contentId: String): Boolean =
        owner(contentId).retainsLocalProgress(contentId)

    override fun retainsLocalWatchedEpisode(item: WatchedItem): Boolean =
        owner(item.contentId).retainsLocalWatchedEpisode(item)

    override fun isHiddenFromProgress(contentId: String): Boolean =
        owner(contentId).isHiddenFromProgress(contentId)

    override fun continueWatchingCutoffEpochMs(daysCap: Int, nowEpochMs: Long): Long? =
        base.continueWatchingCutoffEpochMs(daysCap, nowEpochMs)

    override fun shouldUseAsNextUpSeed(progress: WatchProgress, nowEpochMs: Long): Boolean =
        owner(progress.contentId).shouldUseAsNextUpSeed(progress, nowEpochMs)

    override fun normalizeParentContentId(parentContentId: String, videoId: String?): String =
        owner(parentContentId).normalizeParentContentId(parentContentId, videoId)

    override suspend fun prepareNextUpSeed(progress: WatchProgress): WatchProgress =
        owner(progress.contentId).prepareNextUpSeed(progress)

    override suspend fun completionThresholdPercent(contentEndPercent: Double?): Double? =
        base.completionThresholdPercent(contentEndPercent)

    private fun rememberKitsuSeries(contentId: String, videoId: String?) {
        val series = videoId?.let(::kitsuSeriesKey) ?: return
        kitsuSeriesOwnedByAniList[series] = isAniListContentId(contentId)
    }

    private fun <T> mergeLists(
        baseItems: Flow<List<T>>,
        aniListItems: Flow<List<T>>,
        contentId: (T) -> String
    ): Flow<List<T>> = combine(baseItems, aniListItems) { fromBase, fromAniList ->
        fromBase.filterNot { item -> isAniListContentId(contentId(item)) } + fromAniList
    }

    private fun mergeIds(baseIds: Flow<Set<String>>, aniListIds: Flow<Set<String>>): Flow<Set<String>> =
        combine(baseIds, aniListIds) { fromBase, fromAniList ->
            fromBase.filterNotTo(linkedSetOf()) { id -> isAniListContentId(id) } + fromAniList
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
