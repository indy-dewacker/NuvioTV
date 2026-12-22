package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarTargetsTest {

    @Test
    fun `only Watching series are fetched from add-ons`() {
        val targets = watchingTargets(
            listOf(
                show(1, AniListStatus.CURRENT),
                show(2, AniListStatus.PLANNING),
                show(3, AniListStatus.CURRENT, format = "MOVIE"),
                show(4, AniListStatus.PAUSED),
                show(5, AniListStatus.CURRENT, idMal = null)
            )
        )

        assertEquals(listOf("mal:1", "anilist:5"), targets.map { it.contentId })
        assertEquals("series", targets.first().contentType)
    }

    @Test
    fun `targets are capped`() {
        val shows = (1L..300L).map { show(it, AniListStatus.CURRENT) }

        assertEquals(listOf("mal:1", "mal:2"), watchingTargets(shows, limit = 2).map { it.contentId })
    }

    @Test
    fun `valid sibling ids skip the ambiguous marker and ambiguous siblings`() {
        val siblings = mapOf(
            "tt-anthology" to setOf("__ambiguous__"),
            "tmdb:1" to setOf("tt-anthology", "tvdb:1")
        )

        assertEquals(setOf("tt-anthology"), siblings.validSiblingIds("tt-anthology"))
        assertEquals(setOf("tmdb:1", "tvdb:1"), siblings.validSiblingIds("tmdb:1"))
        assertEquals(setOf("tt-other"), siblings.validSiblingIds("tt-other"))
    }

    @Test
    fun `the series id is read from known video id namespaces`() {
        assertEquals("tt7441658", videoSeriesId("tt7441658:1:2"))
        assertEquals("kitsu:13209", videoSeriesId("kitsu:13209:42"))
        assertEquals("mal:63292", videoSeriesId("mal:63292:1"))
        assertEquals(null, videoSeriesId("tt7441658"))
        assertEquals(null, videoSeriesId("custom:abc:1"))
        assertEquals(null, videoSeriesId("kitsu::1"))
    }

    private fun show(id: Long, status: AniListStatus, format: String? = "TV", idMal: Long? = id) =
        AniListAiringShow(id, idMal, "Title $id", null, null, emptyList(), status = status, format = format)
}
