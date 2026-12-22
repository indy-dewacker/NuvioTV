package com.nuvio.tv.ui.components

import com.nuvio.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeroStatusBadgeTextTest {

    private val translations = mapOf(
        R.string.series_status_currently_airing to "En cours de diffusion",
        R.string.series_status_finished_airing to "Diffusion terminée",
        R.string.series_status_not_yet_aired to "Pas encore diffusé",
        R.string.movie_status_currently_airing to "Film en cours",
        R.string.movie_status_finished_airing to "Film terminé",
        R.string.movie_status_not_yet_aired to "Film à venir",
        R.string.series_status_ended to "Terminée"
    )

    private fun text(status: String?, isSeries: Boolean = true) =
        heroStatusBadgeText(status, isSeries) { translations.getValue(it) }

    @Test
    fun `airing statuses use their translation in any letter case`() {
        assertEquals("EN COURS DE DIFFUSION", text("Currently Airing"))
        assertEquals("EN COURS DE DIFFUSION", text("CURRENTLY AIRING"))
        assertEquals("DIFFUSION TERMINÉE", text("finished airing"))
        assertEquals("PAS ENCORE DIFFUSÉ", text(" Not yet aired "))
        assertEquals("PAS ENCORE DIFFUSÉ", text("Not Yet Aired"))
    }

    @Test
    fun `movies use the movie translation`() {
        assertEquals("FILM EN COURS", text("Currently Airing", isSeries = false))
        assertEquals("FILM TERMINÉ", text("Finished Airing", isSeries = false))
        assertEquals("FILM À VENIR", text("Not yet aired", isSeries = false))
    }

    @Test
    fun `known statuses still translate and unknown ones show upper-cased`() {
        assertEquals("TERMINÉE", text("Ended"))
        assertEquals("ON HIATUS", text("On Hiatus"))
    }

    @Test
    fun `blank status has no badge`() {
        assertNull(text(null))
        assertNull(text("  "))
    }
}
