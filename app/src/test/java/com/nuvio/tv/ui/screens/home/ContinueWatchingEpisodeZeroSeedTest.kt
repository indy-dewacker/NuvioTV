package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueWatchingEpisodeZeroSeedTest {
    @Test
    fun `a seed at episode 0 offers the season's first episode`() {
        val next = resolveNextUpVideoFromMeta(seed(episode = 0), meta(1..12), showUnairedNextUp = false)

        assertEquals("kitsu:1:1", next?.id)
        assertEquals(1, next?.episode)
    }

    @Test
    fun `a seed at episode 0 offers the first video when the season has no episode 1`() {
        val next = resolveNextUpVideoFromMeta(seed(episode = 0), meta(2..12), showUnairedNextUp = false)

        assertEquals(2, next?.episode)
    }

    @Test
    fun `an ordinary seed still offers the episode after it`() {
        val next = resolveNextUpVideoFromMeta(seed(episode = 12), meta(1..64), showUnairedNextUp = false)

        assertEquals(13, next?.episode)
    }

    @Test
    fun `a seed past episode 0 that the meta lacks is still dropped`() {
        assertNull(resolveNextUpVideoFromMeta(seed(episode = 20), meta(1..12), showUnairedNextUp = false))
    }

    private fun seed(episode: Int) = WatchProgress(
        "mal:103", "series", "mal:103", null, null, null, "mal:103:$episode", 1, episode, null,
        0, 0, 1, progressPercent = 100f
    )

    private fun meta(episodes: IntRange) = CwMetaSummary(
        "mal:103", "Anime", null, null, null, null, emptyList(), null, null, null, null,
        episodes.map { episode ->
            CwVideoSummary("kitsu:1:$episode", "Episode $episode", "2020-01-01T00:00:00Z", null, 1, episode, null)
        }
    )
}
