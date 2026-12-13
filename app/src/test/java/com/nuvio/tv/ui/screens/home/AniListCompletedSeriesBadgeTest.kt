package com.nuvio.tv.ui.screens.home

import android.content.Context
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
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A series once judged "not fully watched" keeps that verdict until a new release. When it is
 * completed on AniList afterwards (spec #2), the verdict must expire so Home's badge pipeline
 * resolves it again and the title shows as watched.
 */
class AniListCompletedSeriesBadgeTest {

    private lateinit var tempDir: File
    private lateinit var holder: WatchedSeriesStateHolder

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("anilist_completed_badge_test").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns tempDir
        }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        holder = WatchedSeriesStateHolder(ProfileDataStoreFactory(context), profileManager)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `a series completed on AniList after a not fully watched verdict is resolved again`() = runTest {
        // Earlier verdicts: COMPLETED and STILL_WATCHING not fully watched, FULLY_WATCHED badged.
        holder.updateWithValidation(
            ids = setOf(FULLY_WATCHED),
            validatedIds = setOf(COMPLETED, STILL_WATCHING, FULLY_WATCHED),
            revalidateAt = mapOf(COMPLETED to Long.MAX_VALUE, STILL_WATCHING to Long.MAX_VALUE)
        )
        val askedAbout = mutableListOf<String>()
        val repository = mockk<WatchProgressRepository> {
            coEvery { aniListCompletedSeries(any()) } answers {
                val ids = firstArg<Collection<String>>()
                askedAbout += ids
                ids.filterTo(linkedSetOf()) { it == COMPLETED || it == FULLY_WATCHED }
            }
        }

        val expired = expireVerdictsOfAniListCompletedSeries(
            holder,
            repository,
            listOf(COMPLETED, STILL_WATCHING, FULLY_WATCHED)
        )

        assertEquals(setOf(COMPLETED), expired)
        assertFalse(holder.hasBeenValidated(COMPLETED))
        assertTrue(holder.isSeriesValidationFresh(STILL_WATCHING))
        assertTrue(holder.isSeriesValidationFresh(FULLY_WATCHED))
        assertEquals(listOf(COMPLETED, STILL_WATCHING), askedAbout)
    }

    private companion object {
        const val COMPLETED = "mal:11061"
        const val STILL_WATCHING = "mal:5114"
        const val FULLY_WATCHED = "mal:9253"
    }
}
