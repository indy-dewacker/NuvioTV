package com.nuvio.tv.data.repository

import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.WatchProgressSyncService
import com.nuvio.tv.core.sync.WatchStateMutationStore
import com.nuvio.tv.core.sync.WatchedItemsSyncService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TrackingPlaybackScenariosTest {
    @Test
    fun `scenario 3 - switching profiles isolates progress for the same content without cross-profile leakage`() = runTest {
        val activeProfile = MutableStateFlow(1)
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns activeProfile
        }
        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true)

        val profile1Progress = WatchProgress(
            contentId = "tt_shared_movie",
            contentType = "movie",
            name = "Shared Movie",
            poster = "poster.jpg",
            backdrop = null,
            logo = null,
            videoId = "tt_shared_movie",
            season = null,
            episode = null,
            episodeTitle = null,
            position = 30_000L,
            duration = 100_000L,
            lastWatched = 100L
        )

        val profile2Progress = WatchProgress(
            contentId = "tt_shared_movie",
            contentType = "movie",
            name = "Shared Movie",
            poster = "poster.jpg",
            backdrop = null,
            logo = null,
            videoId = "tt_shared_movie",
            season = null,
            episode = null,
            episodeTitle = null,
            position = 85_000L,
            duration = 100_000L,
            lastWatched = 200L
        )

        coEvery { progressPreferences.getProgress("tt_shared_movie", 1) } returns flowOf(profile1Progress)
        coEvery { progressPreferences.getProgress("tt_shared_movie", 2) } returns flowOf(profile2Progress)

        val traktSettings = mockk<TraktSettingsDataStore>(relaxed = true) {
        }

        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            traktSettingsDataStore = traktSettings,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchProgressSyncService = mockk<WatchProgressSyncService>(relaxed = true),
            watchedItemsPreferences = mockk<WatchedItemsPreferences>(relaxed = true),
            watchedItemsSyncService = mockk<WatchedItemsSyncService>(relaxed = true),
            authManager = mockk<AuthManager>(relaxed = true) { every { isAuthenticated } returns false },
            metaRepository = mockk<MetaRepository>(relaxed = true),
            tmdbService = mockk<TmdbService>(relaxed = true),
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            mutationStore = mockk<WatchStateMutationStore>(relaxed = true),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )

        // Profile 1 saves its progress
        repository.saveProgress(profile1Progress, profileId = 1, syncRemote = false)
        coVerify(exactly = 1) { progressPreferences.saveProgress(profile1Progress, profileId = 1) }

        // Switch to Profile 2
        activeProfile.value = 2
        repository.saveProgress(profile2Progress, profileId = 2, syncRemote = false)
        coVerify(exactly = 1) { progressPreferences.saveProgress(profile2Progress, profileId = 2) }

        // Verify Profile 1's progress was not touched when Profile 2 saved
        coVerify(exactly = 0) { progressPreferences.saveProgress(profile2Progress, profileId = 1) }
    }
}
