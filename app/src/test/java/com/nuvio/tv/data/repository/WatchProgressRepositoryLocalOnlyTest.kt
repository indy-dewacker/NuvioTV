package com.nuvio.tv.data.repository

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.data.anilist.FakeAniListOwnership
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The repository is local-only (spec #22 decision 3): a non-AniList item touches only the local stores. */
class WatchProgressRepositoryLocalOnlyTest {
    private val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
    private val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true) {
        coEvery { getAllRawEntries(any()) } returns emptyMap()
    }
    private val watchedPreferences = mockk<WatchedItemsPreferences>(relaxed = true)
    private val metaRepository = mockk<MetaRepository>(relaxed = true)
    private val tmdbService = mockk<TmdbService>(relaxed = true)
    private val repository = WatchProgressRepositoryImpl(
        watchProgressPreferences = progressPreferences,
        watchProgressSettingsDataStore = mockk(relaxed = true),
        watchedItemsPreferences = watchedPreferences,
        metaRepository = metaRepository,
        tmdbService = tmdbService,
        profileManager = profileManager,
        trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
        trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
        serverWatched = mockk(relaxed = true),
        addonEventDispatcher = mockk(relaxed = true),
        aniListOwnership = FakeAniListOwnership()
    )

    @Test
    fun `saving, marking watched, unmarking and deleting tt0111161 changes only the local stores`() = runTest {
        val progress = WatchProgress(
            contentId = "tt0111161",
            contentType = "movie",
            name = "The Shawshank Redemption",
            poster = null,
            backdrop = null,
            logo = null,
            videoId = "tt0111161",
            season = null,
            episode = null,
            episodeTitle = null,
            position = 3_000L,
            duration = 10_000L,
            lastWatched = 100L
        )

        repository.saveProgress(progress, announce = true)
        coVerify(exactly = 1) { progressPreferences.saveProgress(progress, profileId = 1) }

        repository.markAsCompleted(progress)
        coVerify(exactly = 1) {
            progressPreferences.saveProgress(
                match { it.contentId == "tt0111161" && it.position == 10_000L && it.progressPercent == 100f },
                profileId = 1
            )
        }
        coVerify(exactly = 1) {
            watchedPreferences.markAsWatched(match { it.contentId == "tt0111161" && it.season == null }, profileId = 1)
        }

        repository.removeFromHistory("tt0111161")
        coVerify(exactly = 1) { watchedPreferences.unmarkAsWatched("tt0111161", null, null, profileId = 1) }
        coVerify(exactly = 1) { progressPreferences.removeProgress("tt0111161", null, null, 1) }

        repository.removeProgress("tt0111161")
        coVerify(exactly = 2) { progressPreferences.removeProgress("tt0111161", null, null, 1) }

        verify { metaRepository wasNot Called }
        verify { tmdbService wasNot Called }
    }
}
