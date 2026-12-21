package com.nuvio.tv.domain.model

import com.nuvio.tv.ui.screens.detail.formatMalScoreBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeMetaOverlayTest {

    private fun meta(description: String?, genres: List<String>, malScore: Double? = null) = Meta(
        id = "mal:1", type = ContentType.SERIES, name = "X", poster = null,
        posterShape = PosterShape.POSTER, background = null, logo = null,
        description = description, releaseInfo = null, genres = genres, runtime = null,
        director = emptyList(), cast = emptyList(), videos = emptyList(),
        country = null, awards = null, language = null, links = emptyList(), malScore = malScore
    )

    @Test
    fun `aio description genres and score replace the other addon's`() {
        val result = meta("Crunchyroll text", listOf("Drama")).withAnimeFieldsFrom(meta("MAL text", listOf("Mystery"), 9.1))
        assertEquals("MAL text", result.description)
        assertEquals(listOf("Mystery"), result.genres)
        assertEquals(9.1, result.malScore!!, 0.0001)
    }

    @Test
    fun `empty aio description stays empty`() {
        val result = meta("Crunchyroll text", listOf("Drama")).withAnimeFieldsFrom(meta("", emptyList()))
        assertNull(result.description)
        assertEquals(emptyList<String>(), result.genres)
        assertNull(result.malScore)
    }

    @Test
    fun `no aio meta keeps text but drops a score from another addon`() {
        val original = meta("Crunchyroll text", listOf("Drama"), 7.5)
        assertEquals(meta("Crunchyroll text", listOf("Drama")), original.withAnimeFieldsFrom(null))
    }

    @Test
    fun `anime ids are mal anilist and kitsu only`() {
        assertTrue(isAnimeContentId("mal:5114"))
        assertTrue(isAnimeContentId("anilist:1"))
        assertTrue(isAnimeContentId("kitsu:7442"))
        assertFalse(isAnimeContentId("tt0944947"))
    }

    @Test
    fun `badge reads label and one decimal`() {
        assertEquals("MAL 9.1", formatMalScoreBadge("MAL", 9.1))
        assertEquals("MAL 9.0", formatMalScoreBadge("MAL", 9.0))
    }
}
