package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.local.CalendarRetry
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.model.EpisodeSchedule
import com.nuvio.tv.domain.model.EpisodeScheduleResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CalendarSnapshotsTest {

    private val now = Instant.parse("2026-11-30T12:00:00Z").toEpochMilli()
    private val target = CalendarTarget("tt1", "series", "Library Name", "library.jpg", null, null)

    @Test
    fun `a schedule whose episodes all aired long ago is checked monthly, one without dates every two weeks`() {
        val ended = EpisodeSchedule(null, null, null, null, listOf(episode("2025-01-10T02:00:00Z")))
        val undated = EpisodeSchedule(null, null, null, null, emptyList())

        val endedRow = CalendarSnapshot().withResults(listOf(target to EpisodeScheduleResult.Found(ended)), now).series.single()
        val undatedRow = CalendarSnapshot().withResults(listOf(target to EpisodeScheduleResult.Found(undated)), now).series.single()

        assertTrue(endedRow.episodes.isEmpty())
        assertEquals(now + CALENDAR_ENDED_RECHECK_MS, endedRow.nextRefreshAt)
        assertEquals(now + CALENDAR_IDLE_RECHECK_MS, undatedRow.nextRefreshAt)
    }

    @Test
    fun `found schedule replaces the row and is queued for push`() {
        val snapshot = CalendarSnapshot(retries = mapOf("tt1" to CalendarRetry(2, now)))
        val schedule = EpisodeSchedule(
            name = "Addon Name",
            poster = null,
            background = "bg.jpg",
            logo = null,
            episodes = listOf(episode("2026-12-02T02:00:00Z"))
        )

        val updated = snapshot.withResults(listOf(target to EpisodeScheduleResult.Found(schedule)), now)

        val row = updated.series.single()
        assertEquals("Addon Name", row.name)
        assertEquals("library.jpg", row.poster)
        assertEquals("bg.jpg", row.background)
        assertEquals(now, row.fetchedAt)
        assertEquals(Instant.parse("2026-12-02T02:00:00Z").toEpochMilli() + CALENDAR_AFTER_AIR_MS, row.nextRefreshAt)
        assertEquals(setOf("tt1"), updated.pending)
        assertTrue(updated.retries.isEmpty())
    }

    @Test
    fun `missing keeps known episodes and waits a week`() {
        val existing = row(episodes = listOf(episode("2026-12-02T02:00:00Z")), fetchedAt = now - 1000)
        val updated = CalendarSnapshot(series = listOf(existing))
            .withResults(listOf(target to EpisodeScheduleResult.Missing), now)

        val row = updated.series.single()
        assertEquals(1, row.episodes.size)
        assertEquals(now + CALENDAR_MISSING_RECHECK_MS, row.nextRefreshAt)
        assertEquals(setOf("tt1"), updated.pending)
    }

    @Test
    fun `failure keeps the row and backs off locally`() {
        val existing = row(fetchedAt = now - 1000)
        val first = CalendarSnapshot(series = listOf(existing))
            .withResults(listOf(target to EpisodeScheduleResult.Failed), now)
        val second = first.withResults(listOf(target to EpisodeScheduleResult.Failed), now)

        assertSame(existing, second.series.single())
        assertTrue(second.pending.isEmpty())
        assertEquals(CalendarRetry(2, calendarRetryAt(2, now)), second.retries["tt1"])
    }

    @Test
    fun `prune drops stale untracked rows and their retries`() {
        val snapshot = CalendarSnapshot(
            series = listOf(
                row("tracked", fetchedAt = now - CALENDAR_STALE_MS - 1),
                row("fresh", fetchedAt = now),
                row("stale", fetchedAt = now - CALENDAR_STALE_MS - 1)
            ),
            pending = setOf("stale", "fresh"),
            retries = mapOf("gone" to CalendarRetry(1, now))
        )

        val pruned = snapshot.pruned(setOf("tracked"), now)

        assertEquals(listOf("tracked", "fresh"), pruned.series.map { it.contentId })
        assertEquals(setOf("fresh"), pruned.pending)
        assertTrue(pruned.retries.isEmpty())
    }

    @Test
    fun `prune returns the same snapshot when nothing changes`() {
        val snapshot = CalendarSnapshot(series = listOf(row("tt1", fetchedAt = now)))

        assertSame(snapshot, snapshot.pruned(setOf("tt1"), now))
    }

    private fun episode(released: String) =
        CalendarEpisode(videoId = "tt1:1:1", season = 1, episode = 1, released = released)

    private fun row(
        id: String = "tt1",
        episodes: List<CalendarEpisode> = emptyList(),
        fetchedAt: Long
    ) = CalendarSeries(
        contentId = id,
        contentType = "series",
        name = id,
        episodes = episodes,
        fetchedAt = fetchedAt,
        nextRefreshAt = fetchedAt + 1
    )
}
