package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happened to an AniList-owned item in Nuvio, before it is turned into a list write. */
@Serializable
sealed interface AniListWriteEvent {
    /** [episode] null with [isMovie] false is a whole-series mark, which writes only for a `MOVIE` format. */
    @Serializable
    @SerialName("watched")
    data class Watched(val episode: Int?, val isMovie: Boolean = false) : AniListWriteEvent

    /** [episode] null unmarks the whole item. */
    @Serializable
    @SerialName("unmarked")
    data class Unmarked(val episode: Int?) : AniListWriteEvent

    /** A status picked with the bookmark. */
    @Serializable
    @SerialName("status")
    data class StatusSet(val status: AniListStatus, val isMovie: Boolean = false) : AniListWriteEvent

    /** The whole entry removed with the bookmark. */
    @Serializable
    @SerialName("removed")
    data object Removed : AniListWriteEvent
}

/**
 * One absolute `saveEntry` write; [setStartDate] asks for a start date because the entry has none.
 * [repeat] is the new rewatch count, null to leave it as it is.
 */
data class AniListPlannedWrite(
    val progress: Int,
    val status: AniListStatus,
    val setStartDate: Boolean = false,
    val repeat: Int? = null
)

/** What a write does: save an entry, or remove it from the list. */
sealed interface AniListPlan {
    data class Save(val write: AniListPlannedWrite) : AniListPlan

    /** Removes the whole entry, [listEntryId] being its id on the list. */
    data class Delete(val listEntryId: Long) : AniListPlan
}

/** The AniList entry an item maps to: its MAL id first (ADR-0002), else its AniList id. */
fun aniListEntryKey(ids: TrackingExternalIds): String? =
    ids.mal?.let { "mal:$it" } ?: ids.anilist?.let { "anilist:$it" }

fun aniListMediaKey(entryKey: String): AniListMediaKey? {
    val id = entryKey.substringAfter(':', "").toLongOrNull() ?: return null
    return when (entryKey.substringBefore(':')) {
        "mal" -> AniListMediaKey.Mal(id)
        "anilist" -> AniListMediaKey.AniList(id)
        else -> null
    }
}

/**
 * The single write [event] asks for on [media], or null when the list already says enough.
 *
 * Watches never move progress backwards and never touch a COMPLETED entry; an explicit unmark is the
 * one write allowed on it. A REPEATING entry stays REPEATING until its last episode, which completes it
 * and counts the rewatch (ADR-20261222-0911), as picking COMPLETED does (ADR-20261222-1729); no write
 * during a rewatch deletes it or sets a date. A picked status writes no dates, and a removal of a title
 * that is not on the list is nothing to do.
 */
fun planAniListWrite(event: AniListWriteEvent, media: AniListMedia): AniListPlan? {
    val entry = media.listEntry
    if (event is AniListWriteEvent.Removed) return entry?.listEntryId?.let(AniListPlan::Delete)
    if (event is AniListWriteEvent.Unmarked) {
        if (entry == null) return null
        // Unmarking from the first episode on leaves nothing watched: the entry goes off the list.
        // A rewatch keeps it, as it holds the finished first viewing.
        if ((event.episode ?: 1) <= 1 && entry.listEntryId != null && entry.status != AniListStatus.REPEATING) {
            return AniListPlan.Delete(entry.listEntryId)
        }
    }
    return planSave(event, media)?.let(AniListPlan::Save)
}

private fun planSave(event: AniListWriteEvent, media: AniListMedia): AniListPlannedWrite? {
    val entry = media.listEntry
    val needsStart = entry == null || !entry.hasStartDate
    return when (event) {
        is AniListWriteEvent.Watched -> {
            if (entry?.status == AniListStatus.COMPLETED) return null
            if (entry?.status == AniListStatus.REPEATING) return planRewatch(event, entry, media)
            if (event.isMovie || media.format == MOVIE_FORMAT) {
                return AniListPlannedWrite(media.episodes ?: 1, AniListStatus.COMPLETED, needsStart)
            }
            val episode = event.episode ?: return null
            if (entry != null && entry.status == AniListStatus.CURRENT && entry.progress >= episode) return null
            val progress = maxOf(entry?.progress ?: 0, episode)
            val total = media.episodes
            if (total != null && progress >= total) {
                AniListPlannedWrite(total, AniListStatus.COMPLETED, needsStart)
            } else {
                AniListPlannedWrite(progress, AniListStatus.CURRENT, needsStart)
            }
        }
        is AniListWriteEvent.Unmarked -> {
            if (entry == null) return null
            val rewatching = entry.status == AniListStatus.REPEATING
            val episode = event.episode
                ?: return AniListPlannedWrite(0, if (rewatching) AniListStatus.REPEATING else AniListStatus.PLANNING)
            if (entry.progress < episode) return null
            val status = if (rewatching) AniListStatus.REPEATING else AniListStatus.CURRENT
            AniListPlannedWrite((episode - 1).coerceAtLeast(0), status)
        }
        is AniListWriteEvent.StatusSet -> planStatus(event.status, media)
        // A removal saves nothing: planAniListWrite turns it into a delete.
        AniListWriteEvent.Removed -> null
    }
}

/** A watch during a rewatch: the last episode, or the movie, completes the entry and counts it. */
private fun planRewatch(
    event: AniListWriteEvent.Watched,
    entry: AniListEntry,
    media: AniListMedia
): AniListPlannedWrite? {
    val completed = { total: Int -> AniListPlannedWrite(total, AniListStatus.COMPLETED, repeat = entry.repeat + 1) }
    if (event.isMovie || media.format == MOVIE_FORMAT) return completed(media.episodes ?: 1)
    val episode = event.episode ?: return null
    if (entry.progress >= episode) return null
    val total = media.episodes
    return if (total != null && episode >= total) completed(total)
    else AniListPlannedWrite(episode, AniListStatus.REPEATING)
}

private fun planStatus(status: AniListStatus, media: AniListMedia): AniListPlannedWrite? {
    val entry = media.listEntry
    val progress = entry?.progress ?: 0
    return when (status) {
        AniListStatus.COMPLETED -> {
            val total = media.episodes ?: 1.takeIf { media.format == MOVIE_FORMAT }
            // Finishes the rewatch. Sent again, the entry is COMPLETED and nothing is added.
            val repeat = entry?.takeIf { it.status == AniListStatus.REPEATING }?.let { it.repeat + 1 }
            AniListPlannedWrite(total ?: progress, status, repeat = repeat)
        }
        // Only a finished title starts over: resetting any other entry would destroy partial progress.
        AniListStatus.REPEATING ->
            if (entry?.status == AniListStatus.COMPLETED) AniListPlannedWrite(0, status) else null
        AniListStatus.CURRENT,
        AniListStatus.PLANNING,
        AniListStatus.PAUSED,
        AniListStatus.DROPPED -> AniListPlannedWrite(progress, status)
    }
}

/**
 * The one event that stands for [queued] followed by [newer] on the same entry, or null when both have
 * to be sent. [queued] is the last write waiting for the entry; a removal is handled by the queue.
 *
 * Watches never move progress backwards, so of two episode watches the later or equal episode wins.
 */
fun mergeAniListEvents(queued: AniListWriteEvent, newer: AniListWriteEvent): AniListWriteEvent? = when {
    queued is AniListWriteEvent.Watched && newer is AniListWriteEvent.Watched -> {
        val queuedEpisode = queued.episode
        val newerEpisode = newer.episode
        if (queuedEpisode != null && newerEpisode != null && newerEpisode < queuedEpisode) queued else newer
    }
    queued is AniListWriteEvent.Watched && newer is AniListWriteEvent.Unmarked -> newer
    queued is AniListWriteEvent.StatusSet && queued == newer -> newer
    else -> null
}

private const val MOVIE_FORMAT = "MOVIE"
