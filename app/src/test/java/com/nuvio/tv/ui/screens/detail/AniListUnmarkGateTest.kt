package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.core.tracking.buildTrackingMediaReference
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.isAniListOwned
import com.nuvio.tv.domain.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AniListUnmarkGateTest {
    private val connected = AniListAuthState.Connected(42, "neo", 2_000_000_000_000L)
    private val episode3 = video("kitsu:7442:3", 1, 3)

    private fun gate(useAniListForAnime: Boolean = true) =
        AniListUnmarkGate { media -> isAniListOwned(media.ids, connected, useAniListForAnime) }

    private fun episodeMedia(parent: String, video: Video) = buildTrackingMediaReference(
        contentType = "series",
        parentMetaId = parent,
        videoId = video.id,
        seasonNumber = video.season,
        episodeNumber = video.episode
    )

    private fun seasonMedia(parent: String, season: Int) =
        buildTrackingMediaReference(contentType = "series", parentMetaId = parent, seasonNumber = season)

    @Test
    fun `an AniList-owned episode unmark waits for confirmation naming that episode`() {
        val gate = gate()

        val held = gate.holds(episodeMedia("mal:16498", episode3), AniListUnmarkRequest.Episode(episode3, 1, 3))

        assertTrue(held)
        assertEquals(AniListUnmarkRequest.Episode(episode3, 1, 3), gate.pending.value)
    }

    @Test
    fun `confirm hands out the episode once so the removal runs`() {
        val gate = gate()
        gate.holds(episodeMedia("mal:16498", episode3), AniListUnmarkRequest.Episode(episode3, 1, 3))

        assertEquals(AniListUnmarkRequest.Episode(episode3, 1, 3), gate.confirm())
        assertNull(gate.pending.value)
        assertNull(gate.confirm())
    }

    @Test
    fun `cancel drops the request so nothing is removed`() {
        val gate = gate()
        gate.holds(seasonMedia("mal:5114", 2), AniListUnmarkRequest.Season(2))

        gate.cancel()

        assertNull(gate.pending.value)
        assertNull(gate.confirm())
    }

    @Test
    fun `an AniList-owned season unmark waits for confirmation naming that season`() {
        val gate = gate()

        assertTrue(gate.holds(seasonMedia("mal:5114", 2), AniListUnmarkRequest.Season(2)))
        assertEquals(AniListUnmarkRequest.Season(2), gate.confirm())
    }

    @Test
    fun `a second press while one waits shows one confirmation and writes at most one removal`() {
        val gate = gate()
        val episode4 = video("kitsu:7442:4", 1, 4)

        assertTrue(gate.holds(episodeMedia("mal:16498", episode3), AniListUnmarkRequest.Episode(episode3, 1, 3)))
        assertTrue(gate.holds(episodeMedia("mal:16498", episode4), AniListUnmarkRequest.Episode(episode4, 1, 4)))

        assertEquals(AniListUnmarkRequest.Episode(episode3, 1, 3), gate.pending.value)
        assertEquals(AniListUnmarkRequest.Episode(episode3, 1, 3), gate.confirm())
        assertNull(gate.confirm())
    }

    @Test
    fun `an imdb-only series or a mal item with the toggle off unmarks without a dialog`() {
        val imdbEpisode = video("tt0903747:1:3", 1, 3)
        val on = gate()
        val off = gate(useAniListForAnime = false)

        assertFalse(on.holds(episodeMedia("tt0903747", imdbEpisode), AniListUnmarkRequest.Episode(imdbEpisode, 1, 3)))
        assertFalse(on.holds(seasonMedia("tt0903747", 1), AniListUnmarkRequest.Season(1)))
        assertFalse(off.holds(episodeMedia("mal:16498", episode3), AniListUnmarkRequest.Episode(episode3, 1, 3)))
        assertFalse(off.holds(seasonMedia("mal:16498", 1), AniListUnmarkRequest.Season(1)))
        assertNull(on.pending.value)
        assertNull(off.pending.value)
    }

    private fun video(id: String, season: Int, episode: Int) = Video(
        id = id,
        title = "Episode $episode",
        released = null,
        thumbnail = null,
        season = season,
        episode = episode,
        overview = null
    )
}
