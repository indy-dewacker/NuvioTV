package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarPremieresTest {

    @Test
    fun `Watching and Planning series with nothing watched premiere with episode 1`() {
        val series = premieres(show(1, AniListStatus.CURRENT), show(2, AniListStatus.PLANNING))

        assertEquals(listOf("mal:1", "mal:2"), series.map { it.contentId })
        val episode = series.first().premiereEpisode()!!
        assertEquals("mal:1:1:1", episode.videoId)
        assertEquals("2027-01-15T08:00:00Z", episode.released)
    }

    @Test
    fun `progress, other lists, movies and a missing air time give no premiere`() {
        val series = premieres(
            show(1, AniListStatus.PLANNING, progress = 1),
            show(2, AniListStatus.CURRENT, progress = 1),
            show(3, AniListStatus.PAUSED),
            show(4, AniListStatus.DROPPED),
            show(5, AniListStatus.COMPLETED),
            show(6, AniListStatus.REPEATING),
            show(7, AniListStatus.PLANNING, format = "MOVIE"),
            show(8, AniListStatus.PLANNING, airingAt = null),
            show(9, AniListStatus.PLANNING)
        )

        assertEquals(listOf("mal:9"), series.map { it.contentId })
    }

    @Test
    fun `a title watched locally before AniList knows gives no premiere`() {
        val series = aniListPremiereSeries(
            shows = (1L..4L).map { show(it, AniListStatus.CURRENT) },
            progressContentIds = setOf("mal:1"),
            progressSeriesIds = setOf("mal:2"),
            watchedEpisodes = mapOf("tt3" to setOf(1 to 1)),
            siblings = mapOf("mal:3" to setOf("tt3"))
        )

        assertEquals(listOf("mal:4"), series.map { it.contentId })
    }

    private fun premieres(vararg shows: AniListAiringShow) =
        aniListPremiereSeries(shows.toList(), emptySet(), emptySet(), emptyMap(), emptyMap())

    private fun show(
        id: Long,
        status: AniListStatus,
        progress: Int = 0,
        format: String? = "TV",
        airingAt: Long? = 1_800_000_000L
    ) = AniListAiringShow(
        id, id, "Title $id", null, null, emptyList(),
        status = status, progress = progress, format = format, firstEpisodeAiringAtEpochSec = airingAt
    )
}
