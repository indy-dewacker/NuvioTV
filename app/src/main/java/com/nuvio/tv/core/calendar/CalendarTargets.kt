package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListStatus

internal const val CALENDAR_MAX_TARGETS = 150
private const val AMBIGUOUS_SIBLING = "__ambiguous__"
private val VIDEO_SERIES_NAMESPACES = setOf("kitsu", "mal", "anilist", "anidb", "tmdb", "tvdb")

data class CalendarTarget(
    val contentId: String,
    val contentType: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val logo: String?
)

/** Watching series keep the past and upcoming episodes their add-on knows; Planning needs no request. */
internal fun watchingTargets(
    shows: List<AniListAiringShow>,
    limit: Int = CALENDAR_MAX_TARGETS
): List<CalendarTarget> = shows.asSequence()
    .filter { it.status == AniListStatus.CURRENT && it.format != "MOVIE" }
    .map { CalendarTarget(it.contentId, "series", it.title, it.poster, it.banner, null) }
    .take(limit)
    .toList()

internal fun Map<String, Set<String>>.validSiblingIds(id: String): Set<String> {
    val known = this[id] ?: return setOf(id)
    if (AMBIGUOUS_SIBLING in known) return setOf(id)
    return known.filterTo(HashSet()) { sibling -> this[sibling]?.contains(AMBIGUOUS_SIBLING) != true } + id
}

internal fun videoSeriesId(videoId: String): String? {
    val first = videoId.indexOf(':')
    if (first <= 0) return null
    if (videoId.startsWith("tt") && first > 2 && (2 until first).all { videoId[it].isDigit() }) {
        return videoId.substring(0, first)
    }
    val second = videoId.indexOf(':', first + 1)
    if (second <= first + 1) return null
    if (VIDEO_SERIES_NAMESPACES.none { it.length == first && videoId.regionMatches(0, it, 0, first, ignoreCase = true) }) {
        return null
    }
    return videoId.substring(0, second)
}

