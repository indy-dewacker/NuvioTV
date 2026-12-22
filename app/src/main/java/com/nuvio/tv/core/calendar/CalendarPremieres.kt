package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListStatus
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries

private const val PREMIERE_DAY_MS = 24 * 3_600_000L
internal const val PREMIERE_LEAD_MS = 7 * PREMIERE_DAY_MS
internal const val PREMIERE_WINDOW_MS = 7 * PREMIERE_DAY_MS

/**
 * Watching and Planning series with nothing watched, each with just its first episode. The local
 * watch state is checked too, because it knows about an episode before the next AniList read does.
 */
internal fun aniListPremiereSeries(
    shows: List<AniListAiringShow>,
    progressContentIds: Set<String>,
    progressSeriesIds: Set<String>,
    watchedEpisodes: Map<String, Set<Pair<Int, Int>>>,
    siblings: Map<String, Set<String>>
): List<CalendarSeries> = shows.mapNotNull { show ->
    val onList = show.status == AniListStatus.CURRENT || show.status == AniListStatus.PLANNING
    if (!onList || show.progress > 0 || show.format == "MOVIE") return@mapNotNull null
    val airingAt = show.firstEpisodeAiringAtEpochSec ?: return@mapNotNull null
    val id = show.contentId
    val watched = id in progressSeriesIds || siblings.validSiblingIds(id).any { sibling ->
        sibling in progressContentIds || watchedEpisodes[sibling].orEmpty().isNotEmpty()
    }
    if (watched) return@mapNotNull null
    // AniList items address an episode as `<id>:<episode>`; the add-on's own id replaces it once known.
    toCalendarSeries(show, listOf(show.calendarEpisode(1, airingAt).copy(videoId = "$id:1")))
}

internal fun CalendarSeries.premiereEpisode(): CalendarEpisode? =
    episodes.firstOrNull { it.season == 1 && it.episode == 1 }
