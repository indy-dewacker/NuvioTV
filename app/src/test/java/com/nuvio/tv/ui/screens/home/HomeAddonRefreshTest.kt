package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.repository.CatalogRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * The refresh button in addon settings goes through [AddonRefreshSignal] (spec #22, #75): Home
 * re-requests the catalogs it has on screen, with no Nuvio account or remote addon pull involved.
 * runTest fails on an exception thrown in any coroutine, which covers "never throws".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeAddonRefreshTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val created = mutableListOf<HomeViewModel>()
    private val catalogRequests = AtomicInteger()
    private val signal = AddonRefreshSignal()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `a refresh request re-requests the visible catalog once`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        showCatalog(viewModel)

        signal.requestRefresh()
        runCurrent()

        assertEquals(1, catalogRequests.get())
    }

    @Test
    fun `a refresh request with no addons loaded requests nothing`() = runTest(dispatcher) {
        newViewModel()

        signal.requestRefresh()
        runCurrent()

        assertEquals(0, catalogRequests.get())
    }

    @Test
    fun `two quick refresh requests refresh at least once and never throw`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        showCatalog(viewModel)

        signal.requestRefresh()
        signal.requestRefresh()
        runCurrent()

        assertTrue("expected at least one refresh, got ${catalogRequests.get()}", catalogRequests.get() >= 1)
    }

    /** Puts one addon with one loaded catalog row on Home, as a finished first load leaves it. */
    private fun showCatalog(viewModel: HomeViewModel) {
        viewModel.addonsCache = listOf(ADDON)
        val key = viewModel.catalogKey(addonId = ADDON.id, type = "series", catalogId = "popular")
        synchronized(viewModel.catalogStateLock) {
            viewModel.catalogsMap[key] = CatalogRow(
                addonId = ADDON.id,
                addonName = ADDON.name,
                addonBaseUrl = ADDON.baseUrl,
                catalogId = "popular",
                catalogName = "Popular",
                type = ContentType.SERIES,
                items = emptyList()
            )
        }
    }

    private fun newViewModel(): HomeViewModel {
        val catalogRepository = mockk<CatalogRepository>(relaxed = true) {
            every { getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
                catalogRequests.incrementAndGet()
                emptyFlow()
            }
        }
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache = mockk<ContinueWatchingEnrichmentCache>(relaxed = true) {
            every { cacheCleared } returns MutableStateFlow(0)
        }
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = signal,
            catalogRepository = catalogRepository,
            watchProgressRepository = mockk(relaxed = true),
            libraryRepository = mockk(relaxed = true),
            metaRepository = mockk(relaxed = true),
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            tmdbSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            authSessionNoticeDataStore = mockk(relaxed = true),
            tmdbService = mockk(relaxed = true),
            tmdbMetadataService = mockk(relaxed = true),
            imdbEpisodeRatingsRepository = mockk(relaxed = true),
            trailerService = mockk(relaxed = true),
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            serverCatalog = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereRefreshIds } returns flowOf(emptySet())
            },
            trailerPlayerPool = mockk(relaxed = true),
            backgroundTrailerController = mockk(relaxed = true)
        )
        viewModel.startupGracePeriodActive = false
        viewModel.currentTmdbSettings = TmdbSettings(enabled = false)
        created += viewModel
        return viewModel
    }

    private companion object {
        val ADDON = Addon(
            id = "anime.addon",
            name = "Anime Addon",
            displayName = "Anime Addon",
            version = "1.0.0",
            description = null,
            logo = null,
            baseUrl = "https://anime.example",
            catalogs = listOf(
                CatalogDescriptor(
                    type = ContentType.SERIES,
                    rawType = "series",
                    id = "popular",
                    name = "Popular"
                )
            ),
            types = listOf(ContentType.SERIES),
            resources = emptyList()
        )
    }
}
