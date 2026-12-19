package com.nuvio.tv.data.repository

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchProgressRepositoryProfileIsolationTest {
    @Test
    fun `explicit save writes only its playback profile`() = runTest {
        val harness = harness(activeProfileId = 2)
        val progress = progress("item", position = 2_000L, duration = 10_000L)

        harness.repository.saveProgress(progress, profileId = 1, announce = true)

        coVerify(exactly = 1) {
            harness.progressPreferences.saveProgress(progress, profileId = 1)
        }
        coVerify(exactly = 0) {
            harness.progressPreferences.saveProgress(progress, profileId = 2)
        }
    }

    @Test
    fun `completion writes progress and watched state for one profile`() = runTest {
        val harness = harness(activeProfileId = 2)
        val progress = progress("item", position = 2_000L, duration = 10_000L)

        harness.repository.markAsCompleted(
            progress = progress,
            profileId = 1,
            broadcastTrackingHistory = false
        )

        coVerify(exactly = 1) {
            harness.progressPreferences.saveProgress(
                match { it.contentId == "item" && it.position == 10_000L && it.duration == 10_000L },
                profileId = 1
            )
        }
        coVerify(exactly = 1) {
            harness.watchedPreferences.markAsWatched(
                match { it.contentId == "item" },
                profileId = 1
            )
        }
    }

    @Test
    fun `removing progress deletes it from the active profile only`() = runTest {
        val harness = harness(activeProfileId = 1)

        harness.repository.removeProgress("item")

        coVerify(exactly = 1) {
            harness.progressPreferences.removeProgress("item", null, null, 1)
        }
        coVerify(exactly = 0) {
            harness.progressPreferences.removeProgress("item", null, null, 2)
        }
    }

    @Test
    fun `optimistic watched toggle only applies to the profile that made it`() = runTest {
        val harness = harness(activeProfileId = 1)
        every { harness.progressPreferences.allProgress } returns flowOf(emptyList())
        every { harness.watchedPreferences.allItems } returns flowOf(emptyList())

        harness.repository.applyOptimisticWatchedMovie(setOf("tt0000001"), add = true)
        assertEquals(setOf("tt0000001"), harness.repository.observeWatchedMovieIds().first())

        harness.activeProfile.value = 2
        assertEquals(emptySet<String>(), harness.repository.observeWatchedMovieIds().first())

        harness.activeProfile.value = 1
        assertEquals(setOf("tt0000001"), harness.repository.observeWatchedMovieIds().first())
    }

    @Test
    fun `reverting an optimistic toggle after a profile switch clears it`() = runTest {
        val harness = harness(activeProfileId = 1)
        every { harness.progressPreferences.allProgress } returns flowOf(emptyList())
        every { harness.watchedPreferences.allItems } returns flowOf(emptyList())

        harness.repository.applyOptimisticWatchedMovie(setOf("tt0000001"), add = true)
        harness.activeProfile.value = 2
        harness.repository.revertOptimisticWatchedMovie(setOf("tt0000001"), add = true)

        harness.activeProfile.value = 1
        assertEquals(emptySet<String>(), harness.repository.observeWatchedMovieIds().first())
    }

    private fun harness(activeProfileId: Int): Harness {
        val activeProfile = MutableStateFlow(activeProfileId)
        val profileManager = mockk<ProfileManager>()
        every { profileManager.activeProfileId } returns activeProfile

        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true)
        coEvery { progressPreferences.getAllRawEntries(any()) } returns emptyMap()
        val watchedPreferences = mockk<WatchedItemsPreferences>(relaxed = true)

        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchedItemsPreferences = watchedPreferences,
            metaRepository = mockk<MetaRepository>(relaxed = true),
            tmdbService = mockk<TmdbService>(relaxed = true),
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )
        return Harness(
            repository = repository,
            activeProfile = activeProfile,
            progressPreferences = progressPreferences,
            watchedPreferences = watchedPreferences
        )
    }

    private fun progress(contentId: String, position: Long, duration: Long) = WatchProgress(
        contentId = contentId,
        contentType = "movie",
        name = contentId,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = contentId,
        season = null,
        episode = null,
        episodeTitle = null,
        position = position,
        duration = duration,
        lastWatched = 100L
    )

    private data class Harness(
        val repository: WatchProgressRepositoryImpl,
        val activeProfile: MutableStateFlow<Int>,
        val progressPreferences: WatchProgressPreferences,
        val watchedPreferences: WatchedItemsPreferences
    )
}
