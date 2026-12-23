package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.addon.AddonRefreshSignal
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.calendar.AniListListAccount
import com.nuvio.tv.core.calendar.CalendarRepository
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.data.local.EpisodeShuffleProfile
import com.nuvio.tv.data.local.EpisodeShuffleStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class HomeLibraryPremieresStartupTest {

    private val created = mutableListOf<HomeViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After
    fun tearDown() = runBlocking {
        created.forEach { viewModel ->
            viewModel.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
        }
        created.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `home uiState emits loaded content without waiting for premieres flow`() = runBlocking {
        val pendingPremieres = flow<List<CalendarSeries>> { awaitCancellation() }
        val viewModel = newViewModel(premieresFlow = pendingPremieres)
        val expectedRow = CatalogRow(
            addonId = "test.addon",
            addonName = "Test Addon",
            addonBaseUrl = "https://addon.example",
            catalogId = "popular",
            catalogName = "Popular",
            type = ContentType.SERIES,
            items = emptyList()
        )

        val stateFlow = viewModel.uiState
        viewModel._uiState.value = HomeUiState(
            catalogRows = listOf(expectedRow),
            isLoading = false,
            layoutPreferencesReady = true
        )

        val emitted = withTimeout(2_000) {
            stateFlow.first { it.layoutPreferencesReady && !it.isLoading }
        }
        assertFalse(emitted.isLoading)
        assertTrue(emitted.layoutPreferencesReady)
        assertEquals(listOf(expectedRow), emitted.catalogRows)
    }

    @Test
    fun `late premieres emission merges into home uiState after initial render`() = runBlocking {
        val premieres = MutableStateFlow<List<CalendarSeries>>(emptyList())
        val viewModel = newViewModel(premieresFlow = premieres)

        val stateFlow = viewModel.uiState
        viewModel._uiState.value = HomeUiState(
            isLoading = false,
            layoutPreferencesReady = true,
            continueWatchingEnabled = true
        )
        withTimeout(2_000) {
            stateFlow.first { it.layoutPreferencesReady && !it.isLoading }
        }

        val airedRecently = Instant.now().minusSeconds(24 * 3_600L).toString()
        premieres.value = listOf(
            CalendarSeries(
                contentId = "tt-premiere",
                contentType = "series",
                name = "Premiere Show",
                episodes = listOf(
                    CalendarEpisode(
                        videoId = "tt-premiere:1:1",
                        season = 1,
                        episode = 1,
                        released = airedRecently
                    )
                ),
                fetchedAt = System.currentTimeMillis(),
                nextRefreshAt = System.currentTimeMillis() + 86_400_000L
            )
        )

        val updated = withTimeout(2_000) {
            stateFlow.first { state ->
                state.continueWatchingItems.any { it.contentId() == "tt-premiere" }
            }
        }
        assertEquals(listOf("tt-premiere"), updated.continueWatchingItems.map { it.contentId() })
    }

    @Test
    fun `disabling premieres in Continue Watching skips subscribing to calendar premieres`() = runBlocking {
        val subscriptions = AtomicInteger(0)
        val trackedPremieres = flow<List<CalendarSeries>> { awaitCancellation() }
            .onStart { subscriptions.incrementAndGet() }
        val viewModel = newViewModel(
            premieresFlow = trackedPremieres,
            showPremieresInCw = MutableStateFlow(false)
        )

        val stateFlow = viewModel.uiState
        viewModel._uiState.value = HomeUiState(
            isLoading = false,
            layoutPreferencesReady = true
        )

        val emitted = withTimeout(2_000) {
            stateFlow.first { it.layoutPreferencesReady && !it.isLoading }
        }
        assertTrue(emitted.continueWatchingItems.isEmpty())
        assertEquals(0, subscriptions.get())
    }

    @Test
    fun `home reads the AniList lists once continue watching is resolved`() = runBlocking {
        val calendar = mockk<CalendarRepository>(relaxed = true) {
            every { premieres } returns flowOf(emptyList())
            every { premiereAccounts } returns flowOf(AniListListAccount(1, 5L))
        }
        val viewModel = newViewModel(premieresFlow = flowOf(emptyList()), calendar = calendar)

        viewModel._initialCwResolved.value = true
        viewModel.observeLibraryPremiereRefresh()

        coVerify(timeout = 15_000) { calendar.refreshPremieres() }
    }

    @Test
    fun `enrichment run replaces a premiere card's video id with the add-on's`() = runBlocking {
        val addonMeta = Meta(
            id = "mal:7", type = ContentType.SERIES, name = "Premiere Show", poster = null,
            posterShape = PosterShape.POSTER, background = null, logo = null, description = null,
            releaseInfo = null, genres = emptyList(), runtime = null, director = emptyList(),
            cast = emptyList(), country = null, awards = null, language = null, links = emptyList(),
            videos = listOf(
                Video(id = "addon-episode-1", title = "Pilot", released = null, thumbnail = null,
                    season = 1, episode = 1, overview = null)
            )
        )
        val metaRepository = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), "mal:7") } returns flowOf(NetworkResult.Success(addonMeta))
        }
        val premiere = CalendarSeries(
            contentId = "mal:7",
            contentType = "series",
            name = "Premiere Show",
            episodes = listOf(
                CalendarEpisode("mal:7:1", 1, 1, released = Instant.now().minusSeconds(24 * 3_600L).toString())
            ),
            fetchedAt = 0L,
            nextRefreshAt = 0L
        )
        val viewModel = newViewModel(premieresFlow = flowOf(listOf(premiere)), metaRepository = metaRepository)
        val stateFlow = viewModel.uiState
        viewModel._uiState.value = HomeUiState(
            isLoading = false,
            layoutPreferencesReady = true,
            continueWatchingEnabled = true
        )
        fun HomeUiState.videoIds() = continueWatchingItems.map { (it as ContinueWatchingItem.NextUp).info.videoId }

        val before = withTimeout(2_000) { stateFlow.first { it.videoIds().isNotEmpty() } }
        assertEquals(listOf("mal:7:1"), before.videoIds())

        viewModel._initialCwResolved.value = true
        withTimeout(15_000) { stateFlow.first { it.videoIds() == listOf("addon-episode-1") } }
        Unit
    }

    private fun newViewModel(
        metaRepository: MetaRepository = mockk(relaxed = true),
        premieresFlow: Flow<List<CalendarSeries>>,
        showPremieresInCw: Flow<Boolean> = MutableStateFlow(true),
        calendar: CalendarRepository? = null
    ): HomeViewModel {
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache = mockk<ContinueWatchingEnrichmentCache>(relaxed = true) {
            every { cacheCleared } returns MutableStateFlow(0)
        }
        val episodeShuffleStore = mockk<EpisodeShuffleStore>(relaxed = true) {
            every { profiles } returns MutableStateFlow(EpisodeShuffleProfile(profileId = 1))
        }
        val watchProgressRepository = mockk<WatchProgressRepository>(relaxed = true) {
            every { watchedItems } returns MutableStateFlow(emptyList())
            every { allProgress } returns MutableStateFlow(emptyList())
            every { observeNextUpSeeds() } returns MutableStateFlow(emptyList())
        }
        val watchProgressSettingsDataStore = mockk<WatchProgressSettingsDataStore>(relaxed = true) {
            every { continueWatchingDaysCap } returns MutableStateFlow(WatchProgressSettingsDataStore.CONTINUE_WATCHING_DAYS_CAP_ALL)
            every { dismissedNextUpKeys } returns MutableStateFlow(emptySet())
            every { showUnairedNextUp } returns MutableStateFlow(true)
        }
        val layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true) {
            every { this@mockk.showPremieresInCw } returns showPremieresInCw
        }
        val calendarRepository = calendar ?: mockk<CalendarRepository>(relaxed = true) {
            every { premieres } returns premieresFlow
            every { premiereAccounts } returns flowOf()
        }

        val viewModel = HomeViewModel(
            episodeShuffleStore = episodeShuffleStore,
            episodeShuffle = EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = watchProgressRepository,
            aniListBookmark = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            metaRepository = metaRepository,
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = layoutPreferenceDataStore,
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = watchProgressSettingsDataStore,
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = calendarRepository,
        )
        viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }
}
