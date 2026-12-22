package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A series once judged "not fully watched" keeps that verdict until a new release. When it is
 * completed on AniList afterwards (spec #2), the title must show as watched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AniListCompletedSeriesBadgeTest {

    private lateinit var holder: WatchedSeriesStateHolder

    @Before
    fun setUp() {
        // The holder persists on its own Dispatchers.IO scope, which a test cannot join. An on-disk
        // store raced that write against the temp directory's deletion, and the write's
        // AccessDeniedException leaked into the next coroutine test (LibrarySortingTest) as
        // UncaughtExceptionsBeforeTest. An in-memory store has no file to lose.
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns store }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        holder = WatchedSeriesStateHolder(factory, profileManager)
    }

    @Test
    fun `a series completed on AniList after a not fully watched verdict is badged`() = runTest {
        // Earlier verdicts: COMPLETED and STILL_WATCHING not fully watched, FULLY_WATCHED badged.
        holder.updateWithValidation(
            ids = setOf(FULLY_WATCHED),
            validatedIds = setOf(COMPLETED, STILL_WATCHING, FULLY_WATCHED),
            revalidateAt = mapOf(COMPLETED to Long.MAX_VALUE, STILL_WATCHING to Long.MAX_VALUE)
        )
        val repository = mockk<WatchProgressRepository> {
            coEvery { aniListCompletedSeries(any()) } answers {
                firstArg<Collection<String>>().filterTo(linkedSetOf()) { it == COMPLETED || it == FULLY_WATCHED }
            }
        }

        val badged = badgeAniListCompletedSeries(
            holder,
            repository,
            listOf(COMPLETED, STILL_WATCHING, FULLY_WATCHED)
        )

        assertEquals(setOf(COMPLETED, FULLY_WATCHED), badged)
        assertEquals(setOf(COMPLETED, FULLY_WATCHED), holder.fullyWatchedSeriesIds.value)
        assertTrue(holder.isSeriesValidationFresh(COMPLETED))
        // STILL_WATCHING keeps its verdict.
        assertTrue(holder.isSeriesValidationFresh(STILL_WATCHING))
        assertFalse(STILL_WATCHING in holder.fullyWatchedSeriesIds.value)
    }

    @Test
    fun `a mid-session completion badges only the newly completed series`() = runTest {
        holder.updateWithValidation(
            ids = emptySet(),
            validatedIds = setOf(COMPLETED, STILL_WATCHING),
            revalidateAt = mapOf(COMPLETED to Long.MAX_VALUE, STILL_WATCHING to Long.MAX_VALUE)
        )
        val completedSet = MutableStateFlow(emptySet<String>())
        val repository = mockk<WatchProgressRepository> {
            every { observeAniListCompletedSeries() } returns completedSet
            coEvery { aniListCompletedSeries(any()) } answers {
                firstArg<Collection<String>>().filterTo(linkedSetOf()) { it in completedSet.value }
            }
        }
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            observeAniListCompletions(holder, repository)
        }

        assertTrue(holder.fullyWatchedSeriesIds.value.isEmpty())
        completedSet.value = setOf(COMPLETED)

        assertEquals(setOf(COMPLETED), holder.fullyWatchedSeriesIds.value)
        assertTrue(holder.isSeriesValidationFresh(STILL_WATCHING))
        job.cancel()
    }

    @Test
    fun `a series moved to Rewatching loses its badge and nothing else`() = runTest {
        holder.updateWithValidation(
            ids = setOf(COMPLETED, FULLY_WATCHED),
            validatedIds = setOf(COMPLETED, FULLY_WATCHED, STILL_WATCHING),
            revalidateAt = mapOf(COMPLETED to Long.MAX_VALUE, STILL_WATCHING to Long.MAX_VALUE)
        )
        val rewatching = MutableStateFlow(emptySet<String>())
        val repository = mockk<WatchProgressRepository> {
            every { observeAniListRewatchingSeries() } returns rewatching
        }
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            observeAniListRewatches(holder, repository)
        }

        rewatching.value = setOf(COMPLETED)

        assertEquals(setOf(FULLY_WATCHED), holder.fullyWatchedSeriesIds.value)
        assertFalse(holder.isSeriesValidationFresh(COMPLETED))
        assertTrue(holder.isSeriesValidationFresh(STILL_WATCHING))
        job.cancel()
    }

    private companion object {
        const val COMPLETED = "mal:11061"
        const val STILL_WATCHING = "mal:5114"
        const val FULLY_WATCHED = "mal:9253"
    }
}
