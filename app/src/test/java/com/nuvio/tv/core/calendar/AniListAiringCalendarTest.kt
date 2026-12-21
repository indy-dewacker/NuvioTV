package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringEpisode
import com.nuvio.tv.data.anilist.AniListAiringShow
import org.junit.Assert.assertEquals
import org.junit.Test

class AniListAiringCalendarTest {
    @Test
    fun `show with MAL id maps to a mal content id and ISO release`() {
        val series = toCalendarSeries(
            AniListAiringShow(1, 10, "Title", "p", "b", listOf(AniListAiringEpisode(2, 1_800_000_000L)))
        )

        assertEquals("mal:10", series.contentId)
        assertEquals("series", series.contentType)
        assertEquals("mal:10:1:2", series.episodes.single().videoId)
        assertEquals("2027-01-15T08:00:00Z", series.episodes.single().released)
    }

    @Test
    fun `show without MAL id falls back to the AniList id`() {
        val series = toCalendarSeries(
            AniListAiringShow(7, null, "T", null, null, listOf(AniListAiringEpisode(1, 1_800_000_000L)))
        )

        assertEquals("anilist:7", series.contentId)
    }
}
