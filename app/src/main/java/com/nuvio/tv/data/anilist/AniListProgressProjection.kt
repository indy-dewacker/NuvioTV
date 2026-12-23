package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.parseTrackingExternalIds
import com.nuvio.tv.domain.model.WatchProgress

/** One AniList list entry as the watched model reads it, keyed `mal:<idMal>` or `anilist:<mediaId>` (ADR-0002). */
internal data class AniListWatchEntry(
    val key: String,
    val mediaId: Long?,
    val idMal: Long?,
    val status: AniListStatus,
    val progress: Int,
    val episodes: Int?,
    val isMovie: Boolean,
    val updatedAtEpochSec: Long?,
    /** A score, a start date or a completion date, or a cached list too old to say. */
    val hasUserData: Boolean = false,
    /** Taken off the list in Nuvio; kept so it hides the cached entry until AniList is read again. */
    val removed: Boolean = false
) {
    val aliases: Set<String>
        get() = setOfNotNull(key, idMal?.let { "mal:$it" }, mediaId?.let { "anilist:$it" })

    /** Episodes `1..watchedCount` are watched; a COMPLETED entry counts every episode it has. */
    val watchedCount: Int
        get() = if (status == AniListStatus.COMPLETED) maxOf(progress, episodes ?: 0) else progress.coerceAtLeast(0)
}

internal fun AniListEntry.toWatchEntry(): AniListWatchEntry = AniListWatchEntry(
    key = idMal?.let { "mal:$it" } ?: "anilist:$mediaId",
    mediaId = mediaId,
    idMal = idMal,
    status = status,
    progress = progress,
    episodes = episodes,
    isMovie = format == FORMAT_MOVIE,
    updatedAtEpochSec = updatedAtEpochSec,
    hasUserData = hasScore || hasStartDate || hasCompletionDate || detailsUnknown
)

/** A title Nuvio knows nothing about yet, as it starts out on the list. */
internal fun emptyWatchEntry(key: String, isMovie: Boolean) = AniListWatchEntry(
    key = key,
    mediaId = null,
    idMal = null,
    status = AniListStatus.CURRENT,
    progress = 0,
    episodes = null,
    isMovie = isMovie,
    updatedAtEpochSec = null
)

/** A removed entry comes back without its progress, score and dates. */
private fun AniListWatchEntry.relisted(): AniListWatchEntry =
    if (removed) copy(status = AniListStatus.CURRENT, progress = 0, hasUserData = false, removed = false) else this

/** [episode] null completes the entry. */
internal fun AniListWatchEntry.afterWatched(episode: Int?): AniListWatchEntry =
    relisted().copy(hasUserData = true).let { entry ->
    if (episode == null) {
        entry.copy(status = AniListStatus.COMPLETED)
    } else {
        entry.copy(
            progress = maxOf(entry.progress, episode),
            status = when (entry.status) {
                AniListStatus.COMPLETED, AniListStatus.REPEATING -> entry.status
                else -> AniListStatus.CURRENT
            }
        )
    }
}

private fun AniListWatchEntry.offList(): AniListWatchEntry = copy(progress = 0, hasUserData = false, removed = true)

/**
 * AniList keeps a counter, so unwatching episode N also unwatches every later one; null unwatches all.
 * Unmarking from the first episode on takes the entry off the list, except during a rewatch, as
 * [planAniListWrite] does.
 */
internal fun AniListWatchEntry.afterUnmarked(episode: Int?): AniListWatchEntry = when {
    removed -> this
    (episode ?: 1) <= 1 && status != AniListStatus.REPEATING -> offList()
    episode == null -> copy(progress = 0)
    else -> copy(
        progress = minOf(watchedCount, episode - 1).coerceAtLeast(0),
        status = if (status == AniListStatus.COMPLETED) AniListStatus.CURRENT else status
    )
}

/** The entry as it shows once [event] is applied to [current]; null when there is nothing to change. */
internal fun aniListEntryAfter(current: AniListWatchEntry?, key: String, event: AniListWriteEvent): AniListWatchEntry? =
    when (event) {
        is AniListWriteEvent.StatusSet -> (current?.relisted() ?: emptyWatchEntry(key, event.isMovie)).let { entry ->
            entry.copy(
                status = event.status,
                progress = when (event.status) {
                    AniListStatus.COMPLETED -> entry.episodes ?: entry.progress
                    AniListStatus.REPEATING -> 0
                    else -> entry.progress
                }
            )
        }
        AniListWriteEvent.Removed -> current?.offList()
        is AniListWriteEvent.Watched -> {
            val isMovie = event.isMovie || current?.isMovie == true
            // A whole-series mark writes only for a movie.
            if (event.episode == null && !isMovie) {
                null
            } else {
                (current ?: emptyWatchEntry(key, isMovie)).afterWatched(event.episode.takeUnless { isMovie })
            }
        }
        is AniListWriteEvent.Unmarked -> current?.afterUnmarked(event.episode)
    }

/**
 * The user's AniList anime list projected into Nuvio's watched model. AniList keeps one entry per
 * season with episodes from 1, so episode N of an entry is `(1, N)`. AniList holds no position inside
 * an episode, so nothing here is partial progress.
 */
internal class AniListProgressProjection(
    entries: List<AniListEntry>,
    overrides: Map<String, AniListWatchEntry> = emptyMap(),
    /** Writes AniList has not been read back for, oldest first, applied over [entries]. */
    writes: List<AniListQueuedWrite> = emptyList()
) {
    private val listed: Map<String, AniListWatchEntry> = LinkedHashMap<String, AniListWatchEntry>().also { all ->
        entries.map(AniListEntry::toWatchEntry).associateByTo(all, AniListWatchEntry::key)
        writes.forEach { write ->
            val key = all.values.firstOrNull { write.entryKey in it.aliases }?.key ?: write.entryKey
            aniListEntryAfter(all[key], key, write.event)?.let { all[key] = it }
        }
        all.putAll(overrides)
    }
    private val byKey: Map<String, AniListWatchEntry> = listed.filterValues { !it.removed }
    private val byAlias: Map<String, AniListWatchEntry> =
        byKey.values.flatMap { entry -> entry.aliases.map { alias -> alias to entry } }.toMap()

    val watchedMovieIds: Set<String> = byKey.values
        .filter { it.isMovie && it.status == AniListStatus.COMPLETED }
        .mapTo(linkedSetOf(), AniListWatchEntry::key)

    val watchedShowEpisodes: Map<String, Set<Pair<Int, Int>>> = byKey.values
        .filter { !it.isMovie && it.watchedCount > 0 }
        .associate { entry -> entry.key to (1..entry.watchedCount).mapTo(linkedSetOf()) { SEASON to it } }

    /** Every id of each series being rewatched. */
    val rewatchingSeriesIds: Set<String> = byKey.values
        .filter { !it.isMovie && it.status == AniListStatus.REPEATING }
        .flatMapTo(linkedSetOf()) { it.aliases }

    /** One seed per CURRENT or REPEATING entry with an episode left; the seed is the last watched episode, so Next Up offers `progress + 1`. */
    val nextUpSeeds: List<WatchProgress> = byKey.values
        .filter { entry ->
            !entry.isMovie &&
                (entry.status == AniListStatus.CURRENT || entry.status == AniListStatus.REPEATING) &&
                (entry.episodes == null || entry.progress < entry.episodes)
        }
        .map { entry -> entry.completedRow(entry.progress.coerceAtLeast(0)) }

    fun entry(contentId: String): AniListWatchEntry? = aliasesOf(contentId).firstNotNullOfOrNull(byAlias::get)

    /** The key [contentId] is listed or written under, a removed entry included. */
    fun keyFor(contentId: String): String? {
        val aliases = aliasesOf(contentId)
        return listed.values.firstOrNull { entry -> aliases.any { it in entry.aliases } }?.key ?: aliases.firstOrNull()
    }

    /** The list status of [contentId], matched through its `mal:` or `anilist:` alias (ADR-0002). */
    fun listStatus(contentId: String): CardListStatus? = entry(contentId)?.status?.toListStatus()

    val listStatusLookup: ListStatusLookup = ListStatusLookup(::listStatus)

    fun isWatched(contentId: String, episode: Int?): Boolean {
        val entry = entry(contentId) ?: return false
        if (entry.status == AniListStatus.COMPLETED) return true
        return episode != null && !entry.isMovie && episode in 1..entry.progress
    }

    fun episodeProgress(contentId: String): Map<Pair<Int, Int>, WatchProgress> {
        val entry = entry(contentId)?.takeUnless(AniListWatchEntry::isMovie) ?: return emptyMap()
        return (1..entry.watchedCount).associate { episode -> (SEASON to episode) to entry.completedRow(episode) }
    }

    companion object {
        private fun aliasesOf(contentId: String): List<String> {
            val ids = parseTrackingExternalIds(contentId)
            return listOfNotNull(ids.mal?.let { "mal:$it" }, ids.anilist?.let { "anilist:$it" })
        }
    }
}

private fun AniListWatchEntry.completedRow(episode: Int): WatchProgress = WatchProgress(
    contentId = key,
    contentType = if (isMovie) "movie" else "series",
    name = key,
    poster = null,
    backdrop = null,
    logo = null,
    videoId = if (isMovie) key else "$key:$episode",
    season = if (isMovie) null else SEASON,
    episode = if (isMovie) null else episode,
    episodeTitle = null,
    position = 0L,
    duration = 0L,
    lastWatched = (updatedAtEpochSec ?: 0L) * 1_000L,
    progressPercent = 100f,
    source = WatchProgress.SOURCE_REMOTE_HISTORY,
    trackingProviderId = TrackingProviderId.ANILIST.storageId
)

internal fun CardListStatus.toAniListStatus(): AniListStatus = when (this) {
    CardListStatus.WATCHING -> AniListStatus.CURRENT
    CardListStatus.REWATCHING -> AniListStatus.REPEATING
    CardListStatus.PLANNING -> AniListStatus.PLANNING
    CardListStatus.PAUSED -> AniListStatus.PAUSED
    CardListStatus.DROPPED -> AniListStatus.DROPPED
    CardListStatus.COMPLETED -> AniListStatus.COMPLETED
}

internal fun AniListStatus.toListStatus(): CardListStatus = when (this) {
    AniListStatus.CURRENT -> CardListStatus.WATCHING
    AniListStatus.REPEATING -> CardListStatus.REWATCHING
    AniListStatus.PLANNING -> CardListStatus.PLANNING
    AniListStatus.PAUSED -> CardListStatus.PAUSED
    AniListStatus.DROPPED -> CardListStatus.DROPPED
    AniListStatus.COMPLETED -> CardListStatus.COMPLETED
}

private const val SEASON = 1
internal const val FORMAT_MOVIE = "MOVIE"
