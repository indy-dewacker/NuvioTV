package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.model.catalogRowLegacyKey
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
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** A layout saved while media servers existed may still hold a server catalog key. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeStoredServerKeyTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private var viewModel: HomeViewModel? = null

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        viewModel?.viewModelScope?.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `a stored server catalog key is dropped from home order and raises no error`() = runTest(dispatcher) {
        val vm = newViewModel()
        val addonKey = catalogRowLegacyKey(ADDON.id, "series", "popular")
        vm.homeCatalogOrderKeys = listOf(catalogRowLegacyKey("srv1:abc", "movie", "library"), addonKey)

        vm.rebuildCatalogOrder(listOf(ADDON))

        assertEquals(listOf(addonKey), vm.catalogOrder.toList())
        assertNull(vm.uiState.value.error)
    }

    private fun newViewModel(): HomeViewModel {
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache = mockk<ContinueWatchingEnrichmentCache>(relaxed = true) {
            every { cacheCleared } returns MutableStateFlow(0)
        }
        val vm = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true) {
                every { getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns emptyFlow()
            },
            watchProgressRepository = mockk(relaxed = true),
            aniListBookmark = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            metaRepository = mockk(relaxed = true),
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true) {
                every { heroCatalogSelections } returns flowOf(emptyList())
            },
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereAccounts } returns flowOf()
            }
        )
        vm.startupGracePeriodActive = false
        viewModel = vm
        return vm
    }

    private companion object {
        val ADDON = Addon(
            id = "anime.addon", name = "Anime Addon", displayName = "Anime Addon", version = "1.0.0",
            description = null, logo = null, baseUrl = "https://anime.example",
            catalogs = listOf(
                CatalogDescriptor(type = ContentType.SERIES, rawType = "series", id = "popular", name = "Popular")
            ),
            types = listOf(ContentType.SERIES), resources = emptyList()
        )
    }
}
