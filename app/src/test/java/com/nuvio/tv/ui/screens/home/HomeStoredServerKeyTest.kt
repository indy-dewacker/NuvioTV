package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
        val vm = testHomeViewModel(
            catalogRepository = mockk(relaxed = true) {
                every { getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns emptyFlow()
            },
            layoutPreferenceDataStore = mockk(relaxed = true) {
                every { heroCatalogSelections } returns flowOf(emptyList())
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
