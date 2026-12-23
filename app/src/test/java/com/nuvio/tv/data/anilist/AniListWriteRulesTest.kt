package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AniListWriteRulesTest {
    private fun media(
        status: AniListStatus? = null,
        progress: Int = 0,
        episodes: Int? = 64,
        format: String? = "TV",
        hasStartDate: Boolean = true,
        repeat: Int = 0
    ) = AniListMedia(
        id = 7L,
        idMal = 5114L,
        episodes = episodes,
        format = format,
        listEntry = status?.let { AniListEntry(7L, 5114L, it, progress, episodes, format, null, listEntryId = 70L, hasStartDate = hasStartDate, repeat = repeat) }
    )

    private fun plan(event: AniListWriteEvent, media: AniListMedia) =
        (planAniListWrite(event, media) as? AniListPlan.Save)?.write

    private fun watched(episode: Int?, isMovie: Boolean = false) = AniListWriteEvent.Watched(episode, isMovie)

    @Test
    fun `a watch past the current progress moves it forward`() {
        assertEquals(
            AniListPlannedWrite(13, AniListStatus.CURRENT),
            plan(watched(13), media(AniListStatus.CURRENT, progress = 12))
        )
    }

    @Test
    fun `a watch at or below the current progress writes nothing`() {
        assertNull(plan(watched(5), media(AniListStatus.CURRENT, progress = 12)))
        assertNull(plan(watched(12), media(AniListStatus.CURRENT, progress = 12)))
    }

    @Test
    fun `a watch with no entry creates one`() {
        assertEquals(AniListPlannedWrite(3, AniListStatus.CURRENT, setStartDate = true), plan(watched(3), media()))
    }

    @Test
    fun `a watch with no entry of the last episode creates it completed`() {
        assertEquals(AniListPlannedWrite(12, AniListStatus.COMPLETED, setStartDate = true), plan(watched(12), media(episodes = 12)))
    }

    @Test
    fun `the last episode completes the entry`() {
        assertEquals(
            AniListPlannedWrite(64, AniListStatus.COMPLETED),
            plan(watched(64), media(AniListStatus.CURRENT, progress = 63))
        )
    }

    @Test
    fun `a watch on a planning, paused or dropped entry makes it current`() {
        for (status in listOf(AniListStatus.PLANNING, AniListStatus.PAUSED, AniListStatus.DROPPED)) {
            assertEquals(
                status.name,
                AniListPlannedWrite(4, AniListStatus.CURRENT),
                plan(watched(4), media(status, progress = 0))
            )
        }
    }

    @Test
    fun `a watch below the progress of a paused entry keeps the progress and resumes it`() {
        assertEquals(
            AniListPlannedWrite(10, AniListStatus.CURRENT),
            plan(watched(5), media(AniListStatus.PAUSED, progress = 10))
        )
    }

    @Test
    fun `an unknown episode count never completes`() {
        assertEquals(AniListPlannedWrite(500, AniListStatus.CURRENT, setStartDate = true), plan(watched(500), media(episodes = null)))
    }

    @Test
    fun `a movie format watch completes the entry`() {
        assertEquals(
            AniListPlannedWrite(1, AniListStatus.COMPLETED, setStartDate = true),
            plan(watched(null), media(episodes = 1, format = "MOVIE"))
        )
    }

    @Test
    fun `a movie kind watch without an episode count completes at one`() {
        assertEquals(
            AniListPlannedWrite(1, AniListStatus.COMPLETED),
            plan(watched(null, isMovie = true), media(AniListStatus.PLANNING, episodes = null, format = null))
        )
    }

    @Test
    fun `a whole-series watch of a series writes nothing`() {
        assertNull(plan(watched(null), media()))
    }

    @Test
    fun `no watch touches a completed entry`() {
        assertNull(plan(watched(65), media(AniListStatus.COMPLETED, progress = 3)))
        assertNull(plan(watched(null, isMovie = true), media(AniListStatus.COMPLETED, progress = 1)))
        assertNull(plan(watched(1), media(AniListStatus.COMPLETED, progress = 1, format = "MOVIE")))
    }

    private fun rewatching(progress: Int, episodes: Int? = 12, repeat: Int = 0, format: String = "TV") =
        media(AniListStatus.REPEATING, progress, episodes, format, hasStartDate = false, repeat = repeat)

    @Test
    fun `a rewatch watch raises the progress and stays rewatching without a date or count`() {
        assertEquals(AniListPlannedWrite(1, AniListStatus.REPEATING), plan(watched(1), rewatching(0)))
    }

    @Test
    fun `the last episode of a rewatch completes the entry and counts it`() {
        assertEquals(
            AniListPlannedWrite(12, AniListStatus.COMPLETED, repeat = 2),
            plan(watched(12), rewatching(11, repeat = 1))
        )
    }

    @Test
    fun `a rewatch watch at or below the progress writes nothing`() {
        assertNull(plan(watched(3), rewatching(5)))
        assertNull(plan(watched(5), rewatching(5)))
    }

    @Test
    fun `a rewatch with an unknown total stays rewatching`() {
        assertEquals(AniListPlannedWrite(500, AniListStatus.REPEATING), plan(watched(500), rewatching(3, episodes = null)))
    }

    @Test
    fun `watching a rewatching movie completes it and counts it`() {
        assertEquals(
            AniListPlannedWrite(1, AniListStatus.COMPLETED, repeat = 1),
            plan(watched(null, isMovie = true), rewatching(0, episodes = 1, format = "MOVIE"))
        )
    }

    @Test
    fun `an unmark during a rewatch lowers the progress and never deletes`() {
        assertEquals(AniListPlannedWrite(3, AniListStatus.REPEATING), plan(AniListWriteEvent.Unmarked(4), rewatching(5)))
        assertEquals(AniListPlannedWrite(0, AniListStatus.REPEATING), plan(AniListWriteEvent.Unmarked(1), rewatching(5)))
        assertEquals(AniListPlannedWrite(0, AniListStatus.REPEATING), plan(AniListWriteEvent.Unmarked(null), rewatching(5)))
    }

    @Test
    fun `an unmark rolls back to the episode before`() {
        assertEquals(
            AniListPlannedWrite(7, AniListStatus.CURRENT),
            plan(AniListWriteEvent.Unmarked(8), media(AniListStatus.CURRENT, progress = 12))
        )
    }

    @Test
    fun `an unmark reopens a completed entry`() {
        assertEquals(
            AniListPlannedWrite(7, AniListStatus.CURRENT),
            plan(AniListWriteEvent.Unmarked(8), media(AniListStatus.COMPLETED, progress = 64))
        )
    }

    @Test
    fun `an unmark past the progress writes nothing`() {
        assertNull(plan(AniListWriteEvent.Unmarked(20), media(AniListStatus.CURRENT, progress = 12)))
    }

    @Test
    fun `an unmark of the whole item deletes the entry`() {
        assertEquals(
            AniListPlan.Delete(70L),
            planAniListWrite(AniListWriteEvent.Unmarked(null), media(AniListStatus.COMPLETED, progress = 64))
        )
        assertEquals(
            AniListPlan.Delete(70L),
            planAniListWrite(AniListWriteEvent.Unmarked(1), media(AniListStatus.CURRENT, progress = 3))
        )
    }

    @Test
    fun `an unmark from episode 2 on keeps the entry`() {
        assertEquals(
            AniListPlannedWrite(1, AniListStatus.CURRENT),
            plan(AniListWriteEvent.Unmarked(2), media(AniListStatus.CURRENT, progress = 3))
        )
    }

    @Test
    fun `a watch of an entry without a start date asks for one`() {
        assertEquals(
            AniListPlannedWrite(64, AniListStatus.COMPLETED, setStartDate = true),
            plan(watched(64), media(AniListStatus.CURRENT, progress = 10, hasStartDate = false))
        )
        assertEquals(true, plan(watched(3), media(hasStartDate = false))?.setStartDate)
    }

    @Test
    fun `an unmark with no entry writes nothing`() {
        assertNull(plan(AniListWriteEvent.Unmarked(null), media()))
        assertNull(plan(AniListWriteEvent.Unmarked(3), media()))
    }

    private fun picked(status: AniListStatus) = AniListWriteEvent.StatusSet(status)

    @Test
    fun `completed sets progress to the known total`() {
        assertEquals(
            AniListPlannedWrite(12, AniListStatus.COMPLETED),
            plan(picked(AniListStatus.COMPLETED), media(AniListStatus.CURRENT, progress = 5, episodes = 12))
        )
    }

    @Test
    fun `completed on a rewatch counts it once`() {
        val completed = picked(AniListStatus.COMPLETED)
        assertEquals(
            AniListPlannedWrite(12, AniListStatus.COMPLETED, repeat = 2),
            plan(completed, media(AniListStatus.REPEATING, progress = 3, episodes = 12, repeat = 1))
        )
        assertEquals(
            AniListPlannedWrite(12, AniListStatus.COMPLETED),
            plan(completed, media(AniListStatus.COMPLETED, progress = 12, episodes = 12, repeat = 2))
        )
    }

    @Test
    fun `completed on any other status leaves the rewatch count alone`() {
        for (status in AniListStatus.entries - AniListStatus.REPEATING) {
            assertEquals(
                status.name,
                AniListPlannedWrite(12, AniListStatus.COMPLETED),
                plan(picked(AniListStatus.COMPLETED), media(status, progress = 3, episodes = 12, repeat = 1))
            )
        }
    }

    @Test
    fun `completed writes no start date on an entry without one`() {
        assertEquals(
            AniListPlannedWrite(12, AniListStatus.COMPLETED, setStartDate = false),
            plan(picked(AniListStatus.COMPLETED), media(AniListStatus.CURRENT, progress = 3, episodes = 12, hasStartDate = false))
        )
    }

    @Test
    fun `completed keeps the progress when the total is unknown`() {
        assertEquals(
            AniListPlannedWrite(5, AniListStatus.COMPLETED),
            plan(picked(AniListStatus.COMPLETED), media(AniListStatus.CURRENT, progress = 5, episodes = null))
        )
    }

    @Test
    fun `completed gives a movie without a total progress one`() {
        assertEquals(
            AniListPlannedWrite(1, AniListStatus.COMPLETED),
            plan(picked(AniListStatus.COMPLETED), media(episodes = null, format = "MOVIE"))
        )
    }

    @Test
    fun `watching, planning, paused and dropped keep the progress`() {
        for (status in listOf(AniListStatus.CURRENT, AniListStatus.PLANNING, AniListStatus.PAUSED, AniListStatus.DROPPED)) {
            assertEquals(
                status.name,
                AniListPlannedWrite(5, status),
                plan(picked(status), media(AniListStatus.CURRENT, progress = 5, hasStartDate = false))
            )
        }
    }

    @Test
    fun `a status on a title not on the list creates an entry at zero`() {
        assertEquals(AniListPlannedWrite(0, AniListStatus.PLANNING), plan(picked(AniListStatus.PLANNING), media()))
    }

    @Test
    fun `rewatching resets only a completed entry`() {
        val rewatch = picked(AniListStatus.REPEATING)
        assertEquals(
            AniListPlannedWrite(0, AniListStatus.REPEATING),
            plan(rewatch, media(AniListStatus.COMPLETED, progress = 12, episodes = 12))
        )
        for (status in AniListStatus.entries - AniListStatus.COMPLETED) {
            assertNull(status.name, planAniListWrite(rewatch, media(status, progress = 3)))
        }
        assertNull(planAniListWrite(rewatch, media()))
    }

    @Test
    fun `a removal deletes a listed entry only`() {
        assertEquals(
            AniListPlan.Delete(70L),
            planAniListWrite(AniListWriteEvent.Removed, media(AniListStatus.CURRENT, progress = 5))
        )
        assertNull(planAniListWrite(AniListWriteEvent.Removed, media()))
    }

    @Test
    fun `the entry key prefers the MAL id`() {
        assertEquals("mal:5114", aniListEntryKey(TrackingExternalIds(mal = 5114L, anilist = 5114L)))
        assertEquals("anilist:21", aniListEntryKey(TrackingExternalIds(anilist = 21L)))
        assertNull(aniListEntryKey(TrackingExternalIds(imdb = "tt1", tmdb = 2L)))
        assertEquals(AniListMediaKey.Mal(5114L), aniListMediaKey("mal:5114"))
        assertEquals(AniListMediaKey.AniList(21L), aniListMediaKey("anilist:21"))
        assertNull(aniListMediaKey("kitsu:1"))
    }
}
