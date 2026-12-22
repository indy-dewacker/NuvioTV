package com.nuvio.tv.core.calendar

import com.nuvio.tv.data.anilist.AniListAiringEpisode
import com.nuvio.tv.data.anilist.AniListAiringShow
import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.AniListApi
import com.nuvio.tv.data.anilist.AniListApiException
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListAuthScope
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.local.CalendarStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.rules.TemporaryFolder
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

    @get:Rule
    val folder = TemporaryFolder()

    private val connected = AniListAuthState.Connected(5L, "me", Long.MAX_VALUE)
    private val state = MutableStateFlow<AniListAuthState>(connected)
    private val profile = MutableStateFlow(1)
    private var failing = false
    private val api = mockk<AniListApi> {
        coEvery { airingSchedule(any(), any()) } coAnswers {
            if (failing) throw AniListApiException.Server(500)
            listOf(AniListAiringShow(1, 10, "Title", null, null, emptyList()))
        }
    }

    @Test
    fun `a failed refresh keeps the last list, also after a restart`() = runBlocking {
        val calendar = newCalendar()
        calendar.refresh()
        failing = true
        calendar.refresh()

        assertEquals(listOf("mal:10"), calendar.shows.first().map { it.contentId })
        assertEquals(listOf("mal:10"), newCalendar().shows.first { it.isNotEmpty() }.map { it.contentId })
    }

    @Test
    fun `disconnecting empties the list and a reconnect needed keeps it`() = runBlocking {
        val calendar = newCalendar()
        calendar.refresh()

        state.value = AniListAuthState.NeedsReconnection(5L, "me", null)
        assertEquals(1, calendar.shows.first().size)
        state.value = AniListAuthState.Disconnected
        assertEquals(emptyList<AniListAiringShow>(), calendar.shows.first())
    }

    @Test
    fun `another profile or user never sees the list`() = runBlocking {
        val calendar = newCalendar()
        calendar.refresh()

        profile.value = 2
        assertEquals(emptyList<AniListAiringShow>(), calendar.shows.first())
        profile.value = 1
        state.value = AniListAuthState.Connected(6L, "other", Long.MAX_VALUE)
        assertEquals(emptyList<AniListAiringShow>(), calendar.shows.first())
        state.value = connected
        assertEquals(1, calendar.shows.first().size)
    }

    @Test
    fun `the account follows the profile and is null when disconnected`() = runBlocking {
        val calendar = newCalendar()

        assertEquals(AniListListAccount(1, 5L), calendar.account.first())
        state.value = AniListAuthState.Disconnected
        assertNull(calendar.account.first())
    }

    private fun newCalendar(): AniListAiringCalendar {
        val context = mockk<Context> { every { filesDir } returns folder.root }
        val auth = mockk<AniListAuthRepository> {
            every { this@mockk.state } returns this@AniListAiringCalendarTest.state
            coEvery { authScope(any()) } coAnswers { AniListAuthScope(firstArg(), 5L, "token") }
            coEvery { isCurrent(any()) } returns true
        }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns profile }
        return AniListAiringCalendar(api, auth, profileManager, CalendarStore(context))
    }
}
