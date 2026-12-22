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

/** One absolute `saveEntry` write; [setStartDate] asks for a start date because the entry has none. */
data class AniListPlannedWrite(val progress: Int, val status: AniListStatus, val setStartDate: Boolean = false)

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
 * Watches never move progress backwards and never touch a COMPLETED or REPEATING entry; an explicit
 * unmark is the one write allowed on a COMPLETED entry.
 */
fun planAniListWrite(event: AniListWriteEvent, media: AniListMedia): AniListPlan? {
    val entry = media.listEntry
    if (event is AniListWriteEvent.Unmarked) {
        if (entry == null) return null
        // Unmarking from the first episode on leaves nothing watched: the entry goes off the list.
        if ((event.episode ?: 1) <= 1 && entry.listEntryId != null) return AniListPlan.Delete(entry.listEntryId)
    }
    return planSave(event, media)?.let(AniListPlan::Save)
}

private fun planSave(event: AniListWriteEvent, media: AniListMedia): AniListPlannedWrite? {
    val entry = media.listEntry
    val needsStart = entry == null || !entry.hasStartDate
    return when (event) {
        is AniListWriteEvent.Watched -> {
            if (entry != null && (entry.status == AniListStatus.COMPLETED || entry.status == AniListStatus.REPEATING)) {
                return null
            }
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
            val episode = event.episode ?: return AniListPlannedWrite(0, AniListStatus.PLANNING)
            if (entry.progress >= episode) AniListPlannedWrite((episode - 1).coerceAtLeast(0), AniListStatus.CURRENT) else null
        }
        // No write yet: the write ticket plans these.
        is AniListWriteEvent.StatusSet -> null
        AniListWriteEvent.Removed -> null
    }
}

/**
 * Whether [newer] replaces [queued] for the same entry. Watches never move progress backwards, so a
 * queued episode watch gives way only to an unmark or to a watch of the same or a later episode.
 */
fun aniListEventSupersedes(newer: AniListWriteEvent, queued: AniListWriteEvent): Boolean {
    if (newer !is AniListWriteEvent.Watched || queued !is AniListWriteEvent.Watched) return true
    val newerEpisode = newer.episode ?: return true
    val queuedEpisode = queued.episode ?: return true
    return newerEpisode >= queuedEpisode
}

private const val MOVIE_FORMAT = "MOVIE"
