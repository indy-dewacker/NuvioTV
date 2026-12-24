package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.calendar.CalendarRepository
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.recommendations.TvRecommendationManager
import com.nuvio.tv.data.anilist.AniListBookmark
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.FakeAniListOwnership
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.data.local.EpisodeShuffleStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** A HomeViewModel over relaxed mocks; a test passes only the collaborators it controls. */
internal fun testHomeViewModel(
    addonRepository: AddonRepository = mockk(relaxed = true),
    addonRefreshSignal: AddonRefreshSignal = AddonRefreshSignal(),
    catalogRepository: CatalogRepository = mockk(relaxed = true),
    watchProgressRepository: WatchProgressRepository = mockk(relaxed = true),
    aniListBookmark: AniListBookmark = mockk(relaxed = true),
    aniListOwnership: AniListOwnership = FakeAniListOwnership(),
    metaRepository: MetaRepository = mockk(relaxed = true),
    episodeShuffleStore: EpisodeShuffleStore = mockk(relaxed = true),
    collectionsDataStore: CollectionsDataStore = mockk(relaxed = true),
    layoutPreferenceDataStore: LayoutPreferenceDataStore = mockk(relaxed = true),
    watchProgressSettingsDataStore: WatchProgressSettingsDataStore = mockk(relaxed = true),
    playerSettingsDataStore: PlayerSettingsDataStore = mockk(relaxed = true),
    watchedSeriesStateHolder: WatchedSeriesStateHolder = mockk(relaxed = true),
    cwEnrichmentCache: ContinueWatchingEnrichmentCache = mockk(relaxed = true) {
        every { cacheCleared } returns MutableStateFlow(0)
    },
    profileManager: ProfileManager = mockk(relaxed = true) {
        every { activeProfileReady } returns MutableStateFlow(false)
        every { activeProfileId } returns MutableStateFlow(1)
    },
    calendarRepository: CalendarRepository = mockk(relaxed = true) {
        every { premieres } returns flowOf(emptyList())
        every { premiereAccounts } returns flowOf()
    },
    startupGrace: Boolean = false
): HomeViewModel {
    val viewModel = HomeViewModel(
        appContext = mockk(relaxed = true),
        addonRepository = addonRepository,
        addonRefreshSignal = addonRefreshSignal,
        catalogRepository = catalogRepository,
        watchProgressRepository = watchProgressRepository,
        aniListBookmark = aniListBookmark,
        aniListOwnership = aniListOwnership,
        metaRepository = metaRepository,
        episodeShuffleStore = episodeShuffleStore,
        episodeShuffle = EpisodeShuffle(),
        collectionsDataStore = collectionsDataStore,
        layoutPreferenceDataStore = layoutPreferenceDataStore,
        playerSettingsDataStore = playerSettingsDataStore,
        watchProgressSettingsDataStore = watchProgressSettingsDataStore,
        watchedSeriesStateHolder = watchedSeriesStateHolder,
        cwEnrichmentCache = cwEnrichmentCache,
        profileManager = profileManager,
        tvRecommendationManager = mockk<TvRecommendationManager>(relaxed = true),
        calendarRepository = calendarRepository
    )
    if (!startupGrace) viewModel.startupGracePeriodActive = false
    return viewModel
}
