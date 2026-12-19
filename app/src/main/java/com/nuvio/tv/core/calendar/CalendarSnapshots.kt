package com.nuvio.tv.core.calendar

import com.nuvio.tv.core.util.parseEpisodeReleaseInstant
import com.nuvio.tv.data.local.CalendarRetry
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.model.EpisodeScheduleResult

internal fun CalendarSnapshot.withResults(
    results: List<Pair<CalendarTarget, EpisodeScheduleResult>>,
    nowMs: Long
): CalendarSnapshot {
    if (results.isEmpty()) return this
    val byId = series.associateByTo(LinkedHashMap()) { it.contentId }
    val nextPending = LinkedHashSet(pending)
    val nextRetries = HashMap(retries)
    for ((target, result) in results) {
        val id = target.contentId
        when (result) {
            is EpisodeScheduleResult.Found -> {
                val schedule = result.schedule
                val episodes = trimCalendarEpisodes(schedule.episodes, nowMs)
                byId[id] = CalendarSeries(
                    contentId = id,
                    contentType = target.contentType,
                    name = schedule.name ?: target.name,
                    poster = schedule.poster ?: target.poster,
                    background = schedule.background ?: target.background,
                    logo = schedule.logo ?: target.logo,
                    episodes = episodes,
                    fetchedAt = nowMs,
                    nextRefreshAt = nextCalendarRefreshAt(
                        episodes,
                        nowMs,
                        hasOlderEpisodes = episodes.isEmpty() &&
                            schedule.episodes.any { parseEpisodeReleaseInstant(it.released) != null }
                    )
                )
                nextPending += id
                nextRetries -= id
            }
            EpisodeScheduleResult.Missing -> {
                val existing = byId[id]
                byId[id] = CalendarSeries(
                    contentId = id,
                    contentType = target.contentType,
                    name = existing?.name ?: target.name,
                    poster = existing?.poster ?: target.poster,
                    background = existing?.background ?: target.background,
                    logo = existing?.logo ?: target.logo,
                    episodes = existing?.episodes?.let { trimCalendarEpisodes(it, nowMs) }.orEmpty(),
                    fetchedAt = nowMs,
                    nextRefreshAt = nowMs + CALENDAR_MISSING_RECHECK_MS
                )
                nextPending += id
                nextRetries -= id
            }
            EpisodeScheduleResult.Failed -> {
                val failures = (nextRetries[id]?.failures ?: 0) + 1
                nextRetries[id] = CalendarRetry(failures, calendarRetryAt(failures, nowMs))
            }
        }
    }
    return copy(series = byId.values.toList(), pending = nextPending, retries = nextRetries)
}

internal fun CalendarSnapshot.pruned(trackedIds: Set<String>, nowMs: Long): CalendarSnapshot {
    val kept = series.filter { it.contentId in trackedIds || !isCalendarStale(it, nowMs) }
    if (kept.size == series.size && retries.keys.all { it in trackedIds }) return this
    val keptIds = kept.mapTo(HashSet()) { it.contentId }
    return copy(
        series = kept,
        pending = pending.filterTo(LinkedHashSet()) { it in keptIds },
        retries = retries.filterKeys { it in trackedIds }
    )
}
