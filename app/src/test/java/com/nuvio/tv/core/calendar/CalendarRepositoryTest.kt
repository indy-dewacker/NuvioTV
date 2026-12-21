package com.nuvio.tv.core.calendar

import android.content.Context
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CalendarStore
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.model.EpisodeSchedule
import com.nuvio.tv.domain.model.EpisodeScheduleResult
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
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
        val repository = newRepository(libraryIds = (1..8).map { "tt$it" })

        refreshAndWait(repository, 1)

        assertEquals((1..8).map { "tt$it" }.toSet(), fetched.toSet())
        assertTrue(peakConcurrency.get() <= CALENDAR_FETCH_CONCURRENCY)
        assertEquals(8, repository.series.first().size)
        assertEquals(8, newStore().read("local_p1").series.size)
    }

    @Test
    fun `a second refresh with nothing due makes no requests`() = runBlocking {
        val repository = newRepository(libraryIds = listOf("tt1", "tt2"))
        refreshAndWait(repository, 1)
        fetched.clear()

        refreshAndWait(repository, 2)

        assertTrue(fetched.isEmpty())
    }

    @Test
    fun `expiring the calendar makes every series due again`() = runBlocking {
        val repository = newRepository(libraryIds = listOf("tt1", "tt2"))
        refreshAndWait(repository, 1)
        fetched.clear()

        repository.expireAll()
        refreshAndWait(repository, 2)

        assertEquals(setOf("tt1", "tt2"), fetched.toSet())
    }

    @Test
    fun `the snapshot lives under local_p2 for profile 2 whatever account data is stored`() = runBlocking {
        val store = newStore()
        val now = System.currentTimeMillis()
        // A snapshot a signed-in session saved under its account key is left alone, not migrated.
        store.write("user_p2", CalendarSnapshot(series = listOf(storedSeries("tt9", "From the account", now))))
        store.write("local_p2", CalendarSnapshot(series = listOf(storedSeries("tt1", "Stored locally", now))))
        val repository = newRepository(libraryIds = listOf("tt1", "tt2"), profileId = 2)

        assertEquals("Stored locally", repository.series.first().single { it.contentId == "tt1" }.name)

        refreshAndWait(repository, 1)

        assertEquals(listOf("tt2"), fetched.toList())
        assertEquals(setOf("tt1", "tt2"), newStore().read("local_p2").series.map { it.contentId }.toSet())
        assertEquals(listOf("tt9"), newStore().read("user_p2").series.map { it.contentId })
        assertTrue(newStore().read("local_p1").series.isEmpty())
    }

    @Test
    fun `fetching waits while the player is open`() = runBlocking {
        val repository = newRepository(libraryIds = listOf("tt1"))
        val session = PlayerSessionTracker.open()
        try {
            repository.refresh()
            delay(300)
            assertTrue(fetched.isEmpty())
        } finally {
            session.close()
        }

        withTimeout(5_000) { repository.completedRefreshes.first { it >= 1 } }
        assertEquals(listOf("tt1"), fetched.toList())
    }

    private suspend fun refreshAndWait(repository: CalendarRepository, runs: Int) {
        repository.refresh()
        withTimeout(5_000) { repository.completedRefreshes.first { it >= runs } }
    }

    private fun newStore(): CalendarStore {
        val context = mockk<Context> { every { filesDir } returns folder.root }
        return CalendarStore(context)
    }

    private fun newRepository(libraryIds: List<String>, profileId: Int = 1): CalendarRepository {
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(profileId) }
        val libraryRepository = mockk<LibraryRepository> {
            every { libraryItems } returns flowOf(libraryIds.mapIndexed { index, id -> libraryEntry(id, index.toLong()) })
        }
        val watchProgressRepository = mockk<WatchProgressRepository> {
            every { allProgress } returns flowOf(emptyList())
            every { watchedItems } returns flowOf(emptyList())
            every { observeNextUpSeeds() } returns flowOf(emptyList())
            every { isDroppedShow(any()) } returns false
            coEvery { getWatchedShowEpisodes() } returns emptyMap()
            coEvery { getShowIdSiblings() } returns emptyMap()
        }
        return CalendarRepository(
            store = newStore(),
            metaRepository = metaRepository,
            profileManager = profileManager,
            libraryRepository = libraryRepository,
            watchProgressRepository = watchProgressRepository,
            cwEnrichmentCache = mockk {
                every { snapshotVersion } returns MutableStateFlow(0)
                coEvery { getNextUpSnapshot() } returns emptyList()
            },
            aniListAiring = mockk(relaxed = true) { every { series } returns flowOf(emptyList()) }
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

    private fun libraryEntry(id: String, listedAt: Long) = LibraryEntry(
        id = id,
        type = "series",
        name = id,
        poster = null,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList(),
        addonBaseUrl = null,
        listedAt = listedAt
    )
}
