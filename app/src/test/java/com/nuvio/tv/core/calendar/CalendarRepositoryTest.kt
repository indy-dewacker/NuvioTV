package com.nuvio.tv.core.calendar

import android.content.Context
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.AniListAiringEpisode
import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListStatus
import com.nuvio.tv.data.local.CalendarStore
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.model.EpisodeSchedule
import com.nuvio.tv.domain.model.EpisodeScheduleResult
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class CalendarRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val fetched: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val concurrent = AtomicInteger()
    private val peakConcurrency = AtomicInteger()

    private val metaRepository = mockk<MetaRepository> {
        coEvery { getEpisodeSchedule(any(), any()) } coAnswers {
            val id = secondArg<String>()
            peakConcurrency.accumulateAndGet(concurrent.incrementAndGet(), ::maxOf)
            delay(20)
            concurrent.decrementAndGet()
            fetched += id
            EpisodeScheduleResult.Found(
                EpisodeSchedule(
                    name = "Name $id",
                    poster = null,
                    background = null,
                    logo = null,
                    episodes = listOf(CalendarEpisode("$id:1:1", 1, 1, "Pilot", upcomingRelease()))
                )
            )
        }
    }

    @Test
    fun `first refresh fetches every series and saves them locally`() = runBlocking {
        val repository = newRepository(watching = (1..8).map { "mal:$it" })

        refreshAndWait(repository, 1)

        assertEquals((1..8).map { "mal:$it" }.toSet(), fetched.toSet())
        assertTrue(peakConcurrency.get() <= CALENDAR_FETCH_CONCURRENCY)
        assertEquals(8, repository.series.first().size)
        assertEquals(8, newStore().read("local_p1").series.size)
    }

    @Test
    fun `a second refresh with nothing due makes no requests`() = runBlocking {
        val repository = newRepository(watching = listOf("mal:1", "mal:2"))
        refreshAndWait(repository, 1)
        fetched.clear()

        refreshAndWait(repository, 2)

        assertTrue(fetched.isEmpty())
    }

    @Test
    fun `expiring the calendar makes every series due again`() = runBlocking {
        val repository = newRepository(watching = listOf("mal:1", "mal:2"))
        refreshAndWait(repository, 1)
        fetched.clear()

        repository.expireAll()
        refreshAndWait(repository, 2)

        assertEquals(setOf("mal:1", "mal:2"), fetched.toSet())
    }

    @Test
    fun `the snapshot lives under local_p2 for profile 2 whatever account data is stored`() = runBlocking {
        val store = newStore()
        val now = System.currentTimeMillis()
        // A snapshot a signed-in session saved under its account key is left alone, not migrated.
        store.write("user_p2", CalendarSnapshot(series = listOf(storedSeries("mal:9", "From the account", now))))
        store.write("local_p2", CalendarSnapshot(series = listOf(storedSeries("mal:1", "Stored locally", now))))
        val repository = newRepository(watching = listOf("mal:1", "mal:2"), profileId = 2)

        assertEquals("Stored locally", repository.series.first().single { it.contentId == "mal:1" }.name)

        refreshAndWait(repository, 1)

        assertEquals(listOf("mal:2"), fetched.toList())
        assertEquals(setOf("mal:1", "mal:2"), newStore().read("local_p2").series.map { it.contentId }.toSet())
        assertEquals(listOf("mal:9"), newStore().read("user_p2").series.map { it.contentId })
        assertTrue(newStore().read("local_p1").series.isEmpty())
    }

    @Test
    fun `fetching waits while the player is open`() = runBlocking {
        val repository = newRepository(watching = listOf("mal:1"))
        val session = PlayerSessionTracker.open()
        try {
            repository.refresh()
            delay(300)
            assertTrue(fetched.isEmpty())
        } finally {
            session.close()
        }

        withTimeout(5_000) { repository.completedRefreshes.first { it >= 1 } }
        assertEquals(listOf("mal:1"), fetched.toList())
    }

    @Test
    fun `Watching and Planning titles show their upcoming episodes and nothing else does`() = runBlocking {
        val watching = show("mal:1", AniListStatus.CURRENT)
        val planning = show("mal:2", AniListStatus.PLANNING, upcoming = true)
        val repository = newRepository(shows = listOf(watching, planning))
        newStore().write("local_p1", CalendarSnapshot(series = listOf(storedSeries("tt7", "Watched yesterday", 0L))))
        refreshAndWait(repository, 1)

        val series = repository.series.first()

        assertEquals(listOf("mal:1", "mal:2"), series.map { it.contentId })
        assertEquals("Name mal:1", series.first().name)
        assertEquals("mal:2:1:4", series.last().episodes.single().videoId)
        assertEquals(listOf("mal:1"), fetched.toList())
    }

    @Test
    fun `an empty AniList list leaves the calendar and premieres empty`() = runBlocking {
        val repository = newRepository(shows = emptyList())
        newStore().write("local_p1", CalendarSnapshot(series = listOf(storedSeries("tt7", "Old", 0L))))
        refreshAndWait(repository, 1)

        assertTrue(repository.series.first().isEmpty())
        assertTrue(repository.premieres.first().isEmpty())
    }

    @Test
    fun `reading premieres for 300 Planning titles sends no add-on request`() = runBlocking {
        val shows = (1..300).map { show("mal:$it", AniListStatus.PLANNING, upcoming = true) }
        val repository = newRepository(shows = shows)

        repository.refreshPremieres()

        assertEquals(300, repository.premieres.first().size)
        coVerify(exactly = 0) { metaRepository.getEpisodeSchedule(any(), any()) }
    }

    private suspend fun refreshAndWait(repository: CalendarRepository, runs: Int) {
        repository.refresh()
        withTimeout(5_000) { repository.completedRefreshes.first { it >= runs } }
    }

    private fun newStore(): CalendarStore {
        val context = mockk<Context> { every { filesDir } returns folder.root }
        return CalendarStore(context)
    }

    private fun newRepository(
        watching: List<String> = emptyList(),
        profileId: Int = 1,
        shows: List<AniListAiringShow> = watching.map { show(it, AniListStatus.CURRENT) }
    ): CalendarRepository {
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(profileId) }
        val watchProgressRepository = mockk<WatchProgressRepository> {
            every { allProgress } returns flowOf(emptyList())
            coEvery { getWatchedShowEpisodes() } returns emptyMap()
            coEvery { getShowIdSiblings() } returns emptyMap()
        }
        val airing = mockk<AniListAiringCalendar>(relaxed = true) {
            every { this@mockk.shows } returns flowOf(shows)
            every { account } returns flowOf(null)
        }
        return CalendarRepository(
            store = newStore(),
            metaRepository = metaRepository,
            profileManager = profileManager,
            watchProgressRepository = watchProgressRepository,
            aniListAiring = airing
        )
    }

    private fun show(contentId: String, status: AniListStatus, upcoming: Boolean = false): AniListAiringShow {
        val id = contentId.substringAfter(':').toLong()
        val airingAt = Instant.now().plusSeconds(3 * 86_400L).epochSecond
        return AniListAiringShow(
            id, id, contentId, null, null,
            episodes = if (upcoming) listOf(AniListAiringEpisode(4, airingAt)) else emptyList(),
            status = status,
            firstEpisodeAiringAtEpochSec = airingAt
        )
    }

    private fun storedSeries(id: String, name: String, fetchedAt: Long) = CalendarSeries(
        contentId = id,
        contentType = "series",
        name = name,
        episodes = listOf(CalendarEpisode("$id:1:1", 1, 1, "Pilot", upcomingRelease())),
        fetchedAt = fetchedAt,
        nextRefreshAt = fetchedAt + 86_400_000L
    )

    private fun upcomingRelease(): String = Instant.now().plusSeconds(3 * 86_400L).toString()
}
