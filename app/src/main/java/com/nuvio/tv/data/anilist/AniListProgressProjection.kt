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
    val updatedAtEpochSec: Long?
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
    updatedAtEpochSec = updatedAtEpochSec
)

/**
 * The user's AniList anime list projected into Nuvio's watched model. AniList keeps one entry per
 * season with episodes from 1, so episode N of an entry is `(1, N)`. AniList holds no position inside
 * an episode, so nothing here is partial progress.
 */
internal class AniListProgressProjection(
    entries: List<AniListEntry>,
    overrides: Map<String, AniListWatchEntry> = emptyMap()
) {
    private val byKey: Map<String, AniListWatchEntry> =
        entries.map(AniListEntry::toWatchEntry).associateBy(AniListWatchEntry::key) + overrides
    private val byAlias: Map<String, AniListWatchEntry> =
        byKey.values.flatMap { entry -> entry.aliases.map { alias -> alias to entry } }.toMap()

    val watchedMovieIds: Set<String> = byKey.values
        .filter { it.isMovie && it.status == AniListStatus.COMPLETED }
        .mapTo(linkedSetOf(), AniListWatchEntry::key)

    val watchedShowEpisodes: Map<String, Set<Pair<Int, Int>>> = byKey.values
        .filter { !it.isMovie && it.watchedCount > 0 }
        .associate { entry -> entry.key to (1..entry.watchedCount).mapTo(linkedSetOf()) { SEASON to it } }

    /** One seed per CURRENT entry with an episode left; the seed is the last watched episode, so Next Up offers `progress + 1`. */
    val nextUpSeeds: List<WatchProgress> = byKey.values
        .filter { entry ->
            !entry.isMovie && entry.status == AniListStatus.CURRENT &&
                (entry.episodes == null || entry.progress < entry.episodes)
        }
        .map { entry -> entry.completedRow(entry.progress.coerceAtLeast(0)) }

    fun entry(contentId: String): AniListWatchEntry? = aliasesOf(contentId).firstNotNullOfOrNull(byAlias::get)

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
        /** The key [contentId] is stored under in AniList, or null when it carries no `mal:` or `anilist:` id. */
        fun keyOf(contentId: String): String? = aliasesOf(contentId).firstOrNull()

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

private fun AniListStatus.toListStatus(): CardListStatus = when (this) {
    AniListStatus.CURRENT -> CardListStatus.WATCHING
    AniListStatus.REPEATING -> CardListStatus.REWATCHING
    AniListStatus.PLANNING -> CardListStatus.PLANNING
    AniListStatus.PAUSED -> CardListStatus.PAUSED
    AniListStatus.DROPPED -> CardListStatus.DROPPED
    AniListStatus.COMPLETED -> CardListStatus.COMPLETED
}

private const val SEASON = 1
internal const val FORMAT_MOVIE = "MOVIE"
