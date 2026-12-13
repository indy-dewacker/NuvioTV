package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TRACKING_COMPLETION_BAR_PERCENT
import com.nuvio.tv.core.tracking.TrackingHistoryItem
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingMutationResult
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import kotlinx.coroutines.flow.StateFlow

/** Records a finished playback on AniList; START and PAUSE write nothing. */
class DefaultAniListScrobbler(
    private val queue: DefaultAniListWriteQueue,
    private val activeProfileId: StateFlow<Int>
) : AniListScrobbler {
    override val providerId = TrackingProviderId.ANILIST

    /** Every write is absolute, so a repeated stop is harmless. */
    override val acceptsSessionlessScrobbles: Boolean = true

    override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) {
        if (action != TrackingScrobbleAction.STOP || !event.countsAsWatch()) return
        val entryKey = aniListEntryKey(event.media.ids) ?: return
        queue.submit(activeProfileId.value, entryKey, event.media.watchedEvent())
    }

    private fun TrackingScrobbleEvent.countsAsWatch(): Boolean =
        progressPercent >= TRACKING_COMPLETION_BAR_PERCENT ||
            contentEndPercent?.let { end -> progressPercent >= end } == true
}

/** Turns marks and unmarks of AniList-owned items into AniList list writes. */
class AniListTrackingHistoryWriter(
    private val queue: DefaultAniListWriteQueue
) : TrackingHistoryWriter {
    override val providerId = TrackingProviderId.ANILIST

    /**
     * One write per entry, up to its highest marked episode: marking a season or a whole series is
     * one AniList write, not one per episode. The write completes the entry when it reaches the last
     * episode ([planAniListWrite]).
     */
    override suspend fun addToHistory(
        profileId: Int,
        items: Collection<TrackingHistoryItem>
    ): TrackingMutationResult {
        val byEntry = items
            .mapNotNull { item -> aniListEntryKey(item.media.ids)?.let { key -> key to item.media } }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
        byEntry.forEach { (entryKey, media) -> queue.submit(profileId, entryKey, media.watchedEvent()) }
        return TrackingMutationResult(attemptedCount = byEntry.values.sumOf { it.size })
    }

    /** One write per entry: back to before the lowest unmarked episode, or to PLANNING for a whole item. */
    override suspend fun removeFromHistory(
        profileId: Int,
        items: Collection<TrackingMediaReference>
    ): TrackingMutationResult {
        val byEntry = items
            .mapNotNull { media -> aniListEntryKey(media.ids)?.let { key -> key to media.episode?.number } }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
        byEntry.forEach { (entryKey, episodes) ->
            val lowest = if (episodes.any { it == null }) null else episodes.filterNotNull().min()
            queue.submit(profileId, entryKey, AniListWriteEvent.Unmarked(lowest))
        }
        return TrackingMutationResult(attemptedCount = byEntry.values.sumOf { it.size })
    }
}

private fun TrackingMediaReference.watchedEvent(): AniListWriteEvent.Watched =
    AniListWriteEvent.Watched(episode = episode?.number, isMovie = kind == TrackingMediaKind.MOVIE)

/** The marks of one entry as one watch of its highest episode. */
private fun List<TrackingMediaReference>.watchedEvent(): AniListWriteEvent.Watched =
    AniListWriteEvent.Watched(
        episode = mapNotNull { it.episode?.number }.maxOrNull(),
        isMovie = any { it.kind == TrackingMediaKind.MOVIE }
    )
