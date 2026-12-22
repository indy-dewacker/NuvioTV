package com.nuvio.tv.ui.components

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus.PLANNING
import com.nuvio.tv.core.tracking.CardListStatus.WATCHING
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeLabelsTest {
    private val context = mockk<Context> {
        every { getString(R.string.episode_number, 11) } returns "Episode 11"
        every { getString(R.string.episode_number_short, 11) } returns "Ep 11"
        every { getString(R.string.season_episode_format, any(), 11) } answers { "S${secondArg<Array<Any>>()[0]} E11" }
    }

    @Test
    fun `a per-season id drops the season`() {
        assertEquals("Episode 11", episodeLabel(context, "mal:123", 1, 11))
        assertEquals("Episode 11", episodeLabel(context, "anilist:123", 1, 11))
        assertEquals("Ep 11", episodeLabel(context, "mal:123", 1, 11, compact = true))
    }

    @Test
    fun `other ids and specials keep the season`() {
        assertEquals("S3 E11", episodeLabel(context, "tt0123456", 3, 11))
        assertEquals("S0 E11", episodeLabel(context, "mal:123", 0, 11))
    }

    @Test
    fun `a row implies a status only when nearly all its cards share it`() {
        assertEquals(PLANNING, impliedListStatus(List(9) { PLANNING } + WATCHING))
        assertNull(impliedListStatus(listOf(PLANNING, PLANNING, null, null)))
        assertNull(impliedListStatus(listOf(PLANNING)))
        assertNull(impliedListStatus(listOf(null, null, null)))
    }
}
