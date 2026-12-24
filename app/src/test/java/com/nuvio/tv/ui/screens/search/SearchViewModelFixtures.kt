package com.nuvio.tv.ui.screens.search

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.SearchHistoryDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal fun movieAddon(catalogs: List<CatalogDescriptor>): Addon = Addon(
    id = "addon",
    name = "Addon",
    version = "1",
    description = null,
    logo = null,
    baseUrl = "https://example.test",
    catalogs = catalogs,
    types = listOf(ContentType.MOVIE),
    resources = emptyList()
)

internal fun moviePreview(id: String, name: String): MetaPreview = MetaPreview(
    id = id,
    type = ContentType.MOVIE,
    name = name,
    poster = null,
    posterShape = PosterShape.POSTER,
    background = null,
    logo = null,
    description = null,
    releaseInfo = null,
    genres = emptyList()
)

internal class SingleAddonRepository(private val addon: Addon) : AddonRepository {
    override fun getInstalledAddons(): Flow<List<Addon>> = flowOf(listOf(addon))
    override fun currentInstalledAddons(): List<Addon> = listOf(addon)
    override suspend fun fetchAddon(baseUrl: String): NetworkResult<Addon> = error("unused")
    override suspend fun addAddon(url: String) = error("unused")
    override suspend fun removeAddon(url: String) = error("unused")
    override suspend fun setAddonOrder(urls: List<String>) = error("unused")
    override suspend fun setAddonEnabled(url: String, enabled: Boolean) = error("unused")
}

internal fun testSearchViewModel(
    addonRepository: AddonRepository,
    catalogRepository: CatalogRepository,
    discoverLocation: DiscoverLocation = DiscoverLocation.OFF,
    history: SearchHistoryDataStore = mockk(relaxed = true)
): SearchViewModel {
    val layoutPreferences = mockk<LayoutPreferenceDataStore>()
    every { layoutPreferences.discoverLocation } returns flowOf(discoverLocation)
    every { layoutPreferences.posterCardWidthDp } returns flowOf(126)
    every { layoutPreferences.posterLabelsEnabled } returns flowOf(true)
    every { layoutPreferences.catalogAddonNameEnabled } returns flowOf(true)
    every { layoutPreferences.posterCardHeightDp } returns flowOf(189)
    every { layoutPreferences.posterCardCornerRadiusDp } returns flowOf(12)
    every { layoutPreferences.catalogTypeSuffixEnabled } returns flowOf(true)
    every { layoutPreferences.hideUnreleasedContent } returns flowOf(false)

    every { history.recentSearches } returns flowOf(emptyList())

    val watchProgress = mockk<WatchProgressRepository>()
    every { watchProgress.observeWatchedMovieIds() } returns flowOf(emptySet())

    val watchedSeries = mockk<WatchedSeriesStateHolder>()
    every { watchedSeries.fullyWatchedSeriesIds } returns MutableStateFlow(emptySet())

    return SearchViewModel(
        addonRepository = addonRepository,
        catalogRepository = catalogRepository,
        metaRepository = mockk(relaxed = true),
        discoverSelectionDataStore = mockk(relaxed = true),
        layoutPreferenceDataStore = layoutPreferences,
        searchHistoryDataStore = history,
        watchProgressRepository = watchProgress,
        watchedSeriesStateHolder = watchedSeries,
        context = mockk<Context>(relaxed = true)
    )
}
