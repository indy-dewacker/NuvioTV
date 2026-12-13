package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A series once judged "not fully watched" keeps that verdict until a new release. When it is
 * completed on AniList afterwards (spec #2), the title must show as watched; and a badge earned
 * from AniList must go stale when AniList stops renewing it.
 */
class AniListCompletedSeriesBadgeTest {

    private lateinit var tempDir: File
    private lateinit var factory: ProfileDataStoreFactory
    private lateinit var holder: WatchedSeriesStateHolder

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("anilist_completed_badge_test").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns tempDir
        }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        factory = ProfileDataStoreFactory(context)
        holder = WatchedSeriesStateHolder(factory, profileManager)
    }

    @After
    fun tearDown() {
        // The holder persists in the background: an edit queued on its store runs after its writes,
        // so the directory is not deleted under one.
        runBlocking { factory.get(1, "watched_series_cache").edit { } }
        tempDir.deleteRecursively()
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
    fun `the badge of a series completed on AniList goes stale after a day without AniList`() = runTest {
        val repository = mockk<WatchProgressRepository> {
            coEvery { aniListCompletedSeries(any()) } answers {
                firstArg<Collection<String>>().filterTo(linkedSetOf()) { it == COMPLETED }
            }
        }
        val dayAndAMinuteAgo = System.currentTimeMillis() - 24L * 60 * 60 * 1000 - 60_000L

        badgeAniListCompletedSeries(holder, repository, listOf(COMPLETED), now = dayAndAMinuteAgo)

        assertEquals(setOf(COMPLETED), holder.fullyWatchedSeriesIds.value)
        assertEquals(setOf(COMPLETED), holder.filterStaleIds(setOf(COMPLETED)))
    }

    private companion object {
        const val COMPLETED = "mal:11061"
        const val STILL_WATCHING = "mal:5114"
        const val FULLY_WATCHED = "mal:9253"
    }
}
