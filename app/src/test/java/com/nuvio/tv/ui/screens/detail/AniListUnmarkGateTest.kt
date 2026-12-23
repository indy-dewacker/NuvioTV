package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus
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

    private fun gate() =
        AniListUnmarkGate { media -> isAniListOwned(media.ids, connected) }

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
    fun `an imdb-only series unmarks without a dialog`() {
        val imdbEpisode = video("tt0903747:1:3", 1, 3)
        val on = gate()

        assertFalse(on.holds(episodeMedia("tt0903747", imdbEpisode), AniListUnmarkRequest.Episode(imdbEpisode, 1, 3)))
        assertFalse(on.holds(seasonMedia("tt0903747", 1), AniListUnmarkRequest.Season(1)))
        assertNull(on.pending.value)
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

    @Test
    fun `a rewatch turns the entry removal message into a lowered progress message`() {
        val first = AniListUnmarkRequest.Episode(video("kitsu:7442:1", 1, 1), 1, 1)
        val later = AniListUnmarkRequest.Episode(episode3, 1, 3)
        val wholeSeason = AniListUnmarkRequest.Season(1, removesEntry = true)
        val partSeason = AniListUnmarkRequest.Season(2, removesEntry = false)
        val wholeTitle = AniListUnmarkRequest.Title("Show", removesEntry = true)
        val laterTitle = AniListUnmarkRequest.Title("Show", removesEntry = false)
        val rewatching = CardListStatus.REWATCHING
        val watching = CardListStatus.WATCHING

        assertEquals(R.string.anilist_unmark_removes_message, unmarkMessageRes(first, watching))
        assertEquals(R.string.anilist_unmark_removes_message, unmarkMessageRes(first, null))
        assertEquals(R.string.anilist_unmark_removes_message, unmarkMessageRes(wholeSeason, watching))
        assertEquals(R.string.anilist_unmark_rewatch_message, unmarkMessageRes(first, rewatching))
        assertEquals(R.string.anilist_unmark_rewatch_message, unmarkMessageRes(wholeSeason, rewatching))
        assertEquals(R.string.anilist_unmark_episode_message, unmarkMessageRes(later, rewatching))
        assertEquals(R.string.anilist_unmark_season_message, unmarkMessageRes(partSeason, rewatching))
        assertEquals(R.string.anilist_unmark_removes_message, unmarkMessageRes(wholeTitle, CardListStatus.COMPLETED))
        assertEquals(R.string.anilist_unmark_rewatch_message, unmarkMessageRes(wholeTitle, rewatching))
        assertEquals(R.string.anilist_unmark_title_message, unmarkMessageRes(laterTitle, watching))
    }
}
