package com.nuvio.tv.ui.screens.collection

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.findCollectionCatalog
import com.nuvio.tv.domain.model.mergeCatalogPage
import com.nuvio.tv.domain.model.nextCatalogSkip
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.home.GridItem
import com.nuvio.tv.ui.screens.home.HomeRow
import com.nuvio.tv.ui.screens.home.HomeUiState
import com.nuvio.tv.ui.screens.home.ModernCarouselRowBuildCache
import com.nuvio.tv.ui.screens.home.ModernHomePresentationInput
import com.nuvio.tv.domain.model.PLACEHOLDER_IMAGE_URL
import com.nuvio.tv.ui.screens.home.buildModernHomePresentation
import com.nuvio.tv.ui.screens.home.homeItemStatusKey
import com.nuvio.tv.domain.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FolderDetailUiState(
    val folder: CollectionFolder? = null,
    val collectionTitle: String = "",
    val viewMode: FolderViewMode = FolderViewMode.TABBED_GRID,
    val homeLayout: HomeLayout = HomeLayout.MODERN,
    val posterLabelsEnabled: Boolean = true,
    val modernPosterLabelsEnabled: Boolean = false,
    val catalogAddonNameEnabled: Boolean = true,
    val catalogTypeSuffixEnabled: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val showFullReleaseDate: Boolean = true,
    val modernLandscapePostersEnabled: Boolean = false,
    val modernHeroFullScreenBackdropEnabled: Boolean = false,
    val alwaysShowLandscapeClearlogo: Boolean = false,
    val heroDescriptionAutoScrollEnabled: Boolean = false,
    val focusedPosterBackdropExpandEnabled: Boolean = false,
    val focusedPosterBackdropExpandDelaySeconds: Int = 3,
    val classicFocusGradientEnabled: Boolean = false,
    val posterCardWidthDp: Int = 126,
    val posterCardHeightDp: Int = 189,
    val posterCardCornerRadiusDp: Int = 12,
    val tabs: List<FolderTab> = emptyList(),
    val selectedTabIndex: Int = 0,
    val isLoading: Boolean = true,
    val followLayoutHomeState: HomeUiState? = null,
    val movieWatchedStatus: Map<String, Boolean> = emptyMap()
)

data class FolderTab(
    val label: String,
    val typeLabel: String = "",
    val rawType: String = "",
    val source: CollectionSource? = null,
    val catalogRow: CatalogRow? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val isAllTab: Boolean = false
)

data class FolderDetailGridFocusState(
    val verticalScrollIndex: Int = 0,
    val verticalScrollOffset: Int = 0,
    val focusedItemKey: String? = null,
    val hasSavedFocus: Boolean = false
)

@HiltViewModel
class FolderDetailViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val collectionsDataStore: CollectionsDataStore,
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val watchProgressRepository: WatchProgressRepository,
    private val watchedSeriesStateHolder: com.nuvio.tv.data.local.WatchedSeriesStateHolder
) : ViewModel() {

    private val collectionId: String = savedStateHandle["collectionId"] ?: ""
    private val folderId: String = savedStateHandle["folderId"] ?: ""

    private val _uiState = MutableStateFlow(FolderDetailUiState())
    val uiState: StateFlow<FolderDetailUiState> = _uiState.asStateFlow()

    private var movieWatchedJob: Job? = null
    private val modernCarouselRowBuildCache = ModernCarouselRowBuildCache()

    private val _scrollToTopTrigger = MutableStateFlow(0)
    val scrollToTopTrigger: StateFlow<Int> = _scrollToTopTrigger.asStateFlow()

    private val _rowsFocusState = MutableStateFlow(com.nuvio.tv.ui.screens.home.HomeScreenFocusState())
    val rowsFocusState: StateFlow<com.nuvio.tv.ui.screens.home.HomeScreenFocusState> = _rowsFocusState.asStateFlow()

    private val _followLayoutFocusState = MutableStateFlow(com.nuvio.tv.ui.screens.home.HomeScreenFocusState())
    val followLayoutFocusState: StateFlow<com.nuvio.tv.ui.screens.home.HomeScreenFocusState> = _followLayoutFocusState.asStateFlow()

    private val _tabFocusStates = MutableStateFlow<Map<Int, FolderDetailGridFocusState>>(emptyMap())
    val tabFocusStates: StateFlow<Map<Int, FolderDetailGridFocusState>> = _tabFocusStates.asStateFlow()

    init {
        loadFolder()
        observeWatchedStatusCombined()
    }

    private fun observeWatchedStatusCombined() {
        movieWatchedJob = viewModelScope.launch {
            combine(
                watchProgressRepository.observeWatchedMovieIds(),
                watchedSeriesStateHolder.fullyWatchedSeriesIds,
                _uiState.map { state -> state.tabs.flatMap { it.catalogRow?.items.orEmpty() } }
                    .distinctUntilChanged()
            ) { movieWatchedIds, seriesWatchedIds, allItems ->
                Triple(movieWatchedIds, seriesWatchedIds, allItems)
            }.collectLatest { (movieWatchedIds, seriesWatchedIds, allItems) ->
                val newStatus = mutableMapOf<String, Boolean>()
                allItems.forEach { item ->
                    val key = com.nuvio.tv.ui.screens.home.homeItemStatusKey(item.id, item.apiType)
                    val isWatched = when (item.apiType) {
                        "series", "tv" -> item.id in seriesWatchedIds
                        else -> !isSeriesLikeType(item.apiType) && item.id in movieWatchedIds
                    }
                    newStatus[key] = isWatched
                }
                _uiState.update { s ->
                    if (s.movieWatchedStatus == newStatus) s else s.copy(movieWatchedStatus = newStatus)
                }
                rebuildFollowLayoutState()
            }
        }
    }

    private val hasAllTab: Boolean
        get() {
            val state = _uiState.value
            val folder = state.folder ?: return false
            return state.tabs.firstOrNull()?.isAllTab == true && folder.sources.size >= 2
        }

    private fun loadFolder() {
        viewModelScope.launch {
            val collections = collectionsDataStore.collections.first()
            val collection = collections.find { it.id == collectionId }
            val folder = collection?.folders?.find { it.id == folderId }

            if (folder == null || folder.sources.isEmpty()) {
                _uiState.update {
                    it.copy(
                        folder = folder,
                        collectionTitle = collection?.title ?: "",
                        viewMode = collection?.viewMode ?: FolderViewMode.TABBED_GRID,
                        isLoading = false
                    )
                }
                return@launch
            }

            val addonSources = folder.sources.filterIsInstance<AddonCatalogCollectionSource>()
            val addons = addonRepository.getInstalledAddons().first().enabledAddons()
            val homeLayout = layoutPreferenceDataStore.selectedLayout.first()
            val posterLabelsEnabled = layoutPreferenceDataStore.posterLabelsEnabled.first()
            val modernPosterLabelsEnabled = layoutPreferenceDataStore.modernPosterLabelsEnabled.first()
            val catalogAddonNameEnabled = layoutPreferenceDataStore.catalogAddonNameEnabled.first()
            val catalogTypeSuffixEnabled = layoutPreferenceDataStore.catalogTypeSuffixEnabled.first()
            val hideUnreleasedContent = layoutPreferenceDataStore.hideUnreleasedContent.first()
            val showFullReleaseDate = layoutPreferenceDataStore.showFullReleaseDate.first()
            val modernLandscapePosters = layoutPreferenceDataStore.modernLandscapePostersEnabled.first()
            val modernFullScreenBackdrop = layoutPreferenceDataStore.modernHeroFullScreenBackdropEnabled.first()
            val alwaysShowLandscapeClearlogo = layoutPreferenceDataStore.alwaysShowLandscapeClearlogo.first()
            val heroDescriptionAutoScrollEnabled = layoutPreferenceDataStore.heroDescriptionAutoScrollEnabled.first()
            val focusedPosterBackdropExpandEnabled = layoutPreferenceDataStore.focusedPosterBackdropExpandEnabled.first()
            val focusedPosterBackdropExpandDelaySeconds = layoutPreferenceDataStore.focusedPosterBackdropExpandDelaySeconds.first()
            val classicFocusGradientEnabled = layoutPreferenceDataStore.classicFocusGradientEnabled.first()
            val posterCardWidthDp = layoutPreferenceDataStore.posterCardWidthDp.first()
            val posterCardHeightDp = layoutPreferenceDataStore.posterCardHeightDp.first()
            val posterCardCornerRadiusDp = layoutPreferenceDataStore.posterCardCornerRadiusDp.first()
            val showAll = (collection?.showAllTab ?: true) && addonSources.size >= 2

            val viewMode = collection?.viewMode ?: FolderViewMode.TABBED_GRID
            val useShimmerPlaceholders = viewMode == FolderViewMode.FOLLOW_LAYOUT &&
                (homeLayout == HomeLayout.MODERN || homeLayout == HomeLayout.CLASSIC)

            val sourceTabs = addonSources.map { source ->
                val (name, typeLabel, rawType) = run {
                    val addon = addons.find { it.id == source.addonId }
                    val catalog = addon?.catalogs?.findCollectionCatalog(source.type, source.catalogId)
                        ?: addon?.catalogs?.findCollectionCatalog(source.type, source.catalogId.substringBefore(","))
                        ?: addons.firstNotNullOfOrNull { a -> a.catalogs.findCollectionCatalog(source.type, source.catalogId) }
                    val labels = buildAddonTabLabels(source, catalog?.name)
                    Triple(labels.first, labels.second, catalog?.apiType ?: source.type)
                }
                // Generate placeholder CatalogRow with shimmer items for Modern/Classic follow-layout
                val placeholderRow = if (useShimmerPlaceholders) {
                    val placeholderAddonId = source.addonId
                    val placeholderCatalogId = source.catalogId
                    val placeholderBaseUrl = addons.find { it.id == source.addonId }?.baseUrl ?: ""
                    val apiType = rawType.ifBlank { "movie" }
                    val fakeItems = (0 until 8).map { i ->
                        MetaPreview(
                            id = "__placeholder_${placeholderCatalogId}_$i",
                            type = com.nuvio.tv.domain.model.ContentType.fromString(apiType),
                            rawType = apiType,
                            name = " ",
                            poster = PLACEHOLDER_IMAGE_URL,
                            posterShape = com.nuvio.tv.domain.model.PosterShape.POSTER,
                            background = null,
                            logo = null,
                            description = null,
                            releaseInfo = " ",
                            imdbRating = null,
                            genres = emptyList()
                        )
                    }
                    CatalogRow(
                        addonId = placeholderAddonId,
                        addonName = "",
                        addonBaseUrl = placeholderBaseUrl,
                        catalogId = placeholderCatalogId,
                        catalogName = name,
                        type = com.nuvio.tv.domain.model.ContentType.fromString(apiType),
                        rawType = apiType,
                        items = fakeItems,
                        isLoading = true,
                        hasMore = false
                    )
                } else null
                FolderTab(label = name, typeLabel = typeLabel, rawType = rawType, source = source, catalogRow = placeholderRow, isLoading = true)
            }

            val tabs = if (showAll) {
                listOf(
                    FolderTab(
                        label = appContext.getString(com.nuvio.tv.R.string.collections_tab_all),
                        typeLabel = appContext.getString(com.nuvio.tv.R.string.collections_tab_combined),
                        isLoading = true,
                        isAllTab = true
                    )
                ) + sourceTabs
            } else {
                sourceTabs
            }

            _uiState.update {
                it.copy(
                    folder = folder,
                    collectionTitle = collection?.title ?: "",
                    viewMode = viewMode,
                    homeLayout = homeLayout,
                    posterLabelsEnabled = posterLabelsEnabled,
                    modernPosterLabelsEnabled = modernPosterLabelsEnabled,
                    catalogAddonNameEnabled = catalogAddonNameEnabled,
                    catalogTypeSuffixEnabled = catalogTypeSuffixEnabled,
                    hideUnreleasedContent = hideUnreleasedContent,
                    showFullReleaseDate = showFullReleaseDate,
                    modernLandscapePostersEnabled = modernLandscapePosters,
                    modernHeroFullScreenBackdropEnabled = modernFullScreenBackdrop,
                    alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                    heroDescriptionAutoScrollEnabled = heroDescriptionAutoScrollEnabled,
                    focusedPosterBackdropExpandEnabled = focusedPosterBackdropExpandEnabled,
                    focusedPosterBackdropExpandDelaySeconds = focusedPosterBackdropExpandDelaySeconds,
                    classicFocusGradientEnabled = classicFocusGradientEnabled && homeLayout == HomeLayout.CLASSIC,
                    posterCardWidthDp = posterCardWidthDp,
                    posterCardHeightDp = posterCardHeightDp,
                    posterCardCornerRadiusDp = posterCardCornerRadiusDp,
                    tabs = tabs,
                    isLoading = false
                )
            }

            // The offset for source tab indices when "All" tab is present
            val tabOffset = if (showAll) 1 else 0

            // Immediately build shimmer placeholders for FOLLOW_LAYOUT mode
            rebuildFollowLayoutState()

            addonSources.forEachIndexed { index, source ->
                loadAddonCatalogForTab(index + tabOffset, source)
            }
        }
    }

    private fun rebuildAllTab() {
        val state = _uiState.value
        if (!hasAllTab) return
        val sourceTabs = state.tabs.drop(1) // skip the All tab
        val anyLoading = sourceTabs.any { tab ->
            tab.catalogRow?.isLoading == true || tab.isLoading
        }
        // Only include real loaded rows (exclude placeholder shimmer rows)
        val loadedRows = sourceTabs.mapNotNull { tab ->
            tab.catalogRow?.takeIf { !it.isLoading }
        }

        if (loadedRows.isEmpty()) return

        val currentAllRow = state.tabs.getOrNull(0)?.catalogRow

        if (anyLoading && currentAllRow != null && currentAllRow.items.isNotEmpty()) {
            _uiState.update { s ->
                val tabs = s.tabs.toMutableList()
                tabs[0] = tabs[0].copy(
                    isLoading = false,
                    catalogRow = currentAllRow.copy(isLoading = true)
                )
                s.copy(tabs = tabs)
            }
            return
        }

        // All pending loads completed — compute the new batch of items via round-robin
        // and APPEND them to the existing ALL tab content (stable scroll position).
        val mergedItems = roundRobinMerge(loadedRows.map { it.items })
        val existingItems = currentAllRow?.items.orEmpty()
        val existingIds = existingItems.mapTo(mutableSetOf()) { it.id }
        val newItems = mergedItems.filter { it.id !in existingIds }
        val finalItems = existingItems + newItems

        val templateRow = loadedRows.first()
        val hasMore = sourceTabs.any { tab -> tab.catalogRow?.hasMore == true }
        val mergedRow = templateRow.copy(
            catalogName = "All",
            items = finalItems,
            hasMore = hasMore,
            isLoading = false
        )

        _uiState.update { s ->
            val tabs = s.tabs.toMutableList()
            tabs[0] = tabs[0].copy(
                catalogRow = mergedRow,
                isLoading = false
            )
            s.copy(tabs = tabs)
        }
    }

    private fun rebuildFollowLayoutState() {
        val state = _uiState.value
        if (state.viewMode != FolderViewMode.FOLLOW_LAYOUT) return
        val sourceTabs = state.tabs.filter { !it.isAllTab }
        val loadedRows = sourceTabs.mapNotNull { it.catalogRow }
        val useShimmer = state.homeLayout == HomeLayout.MODERN || state.homeLayout == HomeLayout.CLASSIC

        // Build rows including placeholder shimmer rows for tabs still loading (Modern/Classic)
        val allRows = if (useShimmer) {
            sourceTabs.map { tab ->
                if (tab.catalogRow != null) {
                    tab.catalogRow
                } else if (tab.isLoading) {
                    // Generate a placeholder CatalogRow with shimmer items
                    val (phAddonId, phCatalogId, phBaseUrl) = when (val src = tab.source) {
                        is AddonCatalogCollectionSource -> Triple(src.addonId, src.catalogId, "")
                        else -> Triple("placeholder", tab.label, "")
                    }
                    val apiType = tab.rawType.ifBlank { "movie" }
                    val fakeItems = (0 until 8).map { i ->
                        MetaPreview(
                            id = "__placeholder_${phCatalogId}_$i",
                            type = com.nuvio.tv.domain.model.ContentType.fromString(apiType),
                            rawType = apiType,
                            name = " ",
                            poster = PLACEHOLDER_IMAGE_URL,
                            posterShape = com.nuvio.tv.domain.model.PosterShape.POSTER,
                            background = null,
                            logo = null,
                            description = null,
                            releaseInfo = " ",
                            imdbRating = null,
                            genres = emptyList()
                        )
                    }
                    CatalogRow(
                        addonId = phAddonId,
                        addonName = "",
                        addonBaseUrl = phBaseUrl,
                        catalogId = phCatalogId,
                        catalogName = tab.label,
                        type = com.nuvio.tv.domain.model.ContentType.fromString(apiType),
                        rawType = apiType,
                        items = fakeItems,
                        isLoading = true,
                        hasMore = false
                    )
                } else {
                    null // error state or other – skip
                }
            }.filterNotNull()
        } else {
            loadedRows
        }

        if (allRows.isEmpty()) return

        val homeRows = allRows.map { HomeRow.Catalog(it) }
        // Only include real (non-placeholder) rows in grid items
        val realRows = allRows.filter { !it.isLoading }
        val gridItems = buildList<GridItem> {
            realRows.forEach { row ->
                add(GridItem.SectionDivider(
                    catalogName = row.catalogName,
                    catalogId = row.catalogId,
                    addonBaseUrl = row.addonBaseUrl,
                    addonId = row.addonId,
                    type = row.apiType
                ))
                row.items.forEach { item ->
                    add(GridItem.Content(
                        item = item,
                        addonBaseUrl = row.addonBaseUrl,
                        catalogId = row.catalogId,
                        catalogName = row.catalogName
                    ))
                }
                if (row.hasMore && !row.isLoading) {
                    add(GridItem.SeeAll(
                        catalogId = row.catalogId,
                        addonId = row.addonId,
                        addonBaseUrl = row.addonBaseUrl,
                        type = row.apiType
                    ))
                }
            }
        }

        val anyLoading = sourceTabs.any { it.isLoading }

        // Build modern presentation off the main thread to avoid jank.
        val needsModernPresentation = _uiState.value.homeLayout == HomeLayout.MODERN
        if (needsModernPresentation) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                val modernPresentation = buildModernHomePresentation(
                    input = ModernHomePresentationInput(
                        homeRows = homeRows,
                        catalogRows = allRows,
                        continueWatchingItems = emptyList(),
                        upcomingItems = emptyList(),
                        useLandscapePosters = state.modernLandscapePostersEnabled,
                        showCatalogTypeSuffix = state.catalogTypeSuffixEnabled,
                        showFullReleaseDate = state.showFullReleaseDate,
                        showImdbRatings = false,
                        localeTag = com.nuvio.tv.LocaleCache.localeTag
                    ),
                    cache = modernCarouselRowBuildCache,
                    context = appContext
                )
                _uiState.update { s ->
                    val homeState = HomeUiState(
                        catalogRows = allRows,
                        homeRows = homeRows,
                        gridItems = gridItems,
                        heroItems = emptyList(),
                        heroSectionEnabled = false,
                        isLoading = anyLoading,
                        homeLayout = s.homeLayout,
                        homeImdbRatingsVisibility = HomeImdbRatingsVisibility.HIDE_ALL,
                        posterLabelsEnabled = if (s.homeLayout == HomeLayout.MODERN) s.modernPosterLabelsEnabled else s.posterLabelsEnabled,
                        modernLandscapePostersEnabled = s.modernLandscapePostersEnabled,
                        modernHeroFullScreenBackdropEnabled = s.modernHeroFullScreenBackdropEnabled,
                        alwaysShowLandscapeClearlogo = s.alwaysShowLandscapeClearlogo,
                        heroDescriptionAutoScrollEnabled = s.heroDescriptionAutoScrollEnabled,
                        catalogAddonNameEnabled = s.catalogAddonNameEnabled,
                        catalogTypeSuffixEnabled = s.catalogTypeSuffixEnabled,
                        focusedPosterBackdropExpandEnabled = s.focusedPosterBackdropExpandEnabled,
                        focusedPosterBackdropExpandDelaySeconds = s.focusedPosterBackdropExpandDelaySeconds,
                        posterCardWidthDp = s.posterCardWidthDp,
                        posterCardHeightDp = s.posterCardHeightDp,
                        posterCardCornerRadiusDp = s.posterCardCornerRadiusDp,
                        hideUnreleasedContent = s.hideUnreleasedContent,
                        showFullReleaseDate = s.showFullReleaseDate,
                        movieWatchedStatus = s.movieWatchedStatus,
                        heroEnrichmentEnabled = false,
                        classicFocusGradientEnabled = s.classicFocusGradientEnabled,
                    )
                    s.copy(followLayoutHomeState = homeState.copy(modernHomePresentation = modernPresentation))
                }
            }
        } else {
            _uiState.update { s ->
                val homeState = HomeUiState(
                    catalogRows = allRows,
                    homeRows = homeRows,
                    gridItems = gridItems,
                    heroItems = emptyList(),
                    heroSectionEnabled = false,
                    isLoading = anyLoading,
                    homeLayout = s.homeLayout,
                    homeImdbRatingsVisibility = HomeImdbRatingsVisibility.HIDE_ALL,
                    posterLabelsEnabled = s.posterLabelsEnabled,
                    modernLandscapePostersEnabled = s.modernLandscapePostersEnabled,
                    modernHeroFullScreenBackdropEnabled = s.modernHeroFullScreenBackdropEnabled,
                    alwaysShowLandscapeClearlogo = s.alwaysShowLandscapeClearlogo,
                    heroDescriptionAutoScrollEnabled = s.heroDescriptionAutoScrollEnabled,
                    catalogAddonNameEnabled = s.catalogAddonNameEnabled,
                    catalogTypeSuffixEnabled = s.catalogTypeSuffixEnabled,
                    focusedPosterBackdropExpandEnabled = s.focusedPosterBackdropExpandEnabled,
                    focusedPosterBackdropExpandDelaySeconds = s.focusedPosterBackdropExpandDelaySeconds,
                    posterCardWidthDp = s.posterCardWidthDp,
                    posterCardHeightDp = s.posterCardHeightDp,
                    posterCardCornerRadiusDp = s.posterCardCornerRadiusDp,
                    hideUnreleasedContent = s.hideUnreleasedContent,
                    showFullReleaseDate = s.showFullReleaseDate,
                    movieWatchedStatus = s.movieWatchedStatus,
                    heroEnrichmentEnabled = false,
                    classicFocusGradientEnabled = s.classicFocusGradientEnabled,
                )
                s.copy(followLayoutHomeState = homeState)
            }
        }
    }

    private fun roundRobinMerge(lists: List<List<MetaPreview>>): List<MetaPreview> {
        val result = mutableListOf<MetaPreview>()
        val seen = mutableSetOf<String>()
        val maxSize = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxSize) {
            for (list in lists) {
                val item = list.getOrNull(i) ?: continue
                if (seen.add(item.id)) {
                    result.add(item)
                }
            }
        }
        return result
    }

    private fun loadAddonCatalogForTab(tabIndex: Int, source: AddonCatalogCollectionSource) {
        viewModelScope.launch {
            val addons = addonRepository.getInstalledAddons().first().enabledAddons()
            val addon = addons.find { it.id == source.addonId }

            if (addon == null) {
                _uiState.update { state ->
                    val tabs = state.tabs.toMutableList()
                    if (tabIndex < tabs.size) {
                        tabs[tabIndex] = tabs[tabIndex].copy(
                            isLoading = false,
                            error = appContext.getString(R.string.addon_error_not_found)
                        )
                    }
                    state.copy(tabs = tabs)
                }
                return@launch
            }

            var catalog = addon.catalogs.findCollectionCatalog(source.type, source.catalogId)
                ?: addon.catalogs.findCollectionCatalog(source.type, source.catalogId.substringBefore(","))
            // If the catalog wasn't found in the declared addon, search all installed addons.
            var effectiveAddon: com.nuvio.tv.domain.model.Addon = addon
            if (catalog == null) {
                for (a in addons) {
                    val match = a.catalogs.findCollectionCatalog(source.type, source.catalogId)
                    if (match != null) {
                        effectiveAddon = a
                        catalog = match
                        break
                    }
                }
            }
            val tab = _uiState.value.tabs.getOrNull(tabIndex)
            val catalogName = catalog?.name
                ?: tab?.label?.takeIf { it.isNotBlank() }
                ?: source.catalogId

            val supportsSkip = catalog?.supportsExtra("skip") ?: false
            val skipStep = catalog?.skipStep() ?: 100
            val extraArgs = buildCatalogExtraArgs(source)

            catalogRepository.getCatalog(
                addonBaseUrl = effectiveAddon.baseUrl,
                addonId = effectiveAddon.id,
                addonName = effectiveAddon.displayName,
                catalogId = source.catalogId,
                catalogName = catalogName,
                type = catalog?.apiType ?: source.type,
                skip = 0,
                skipStep = skipStep,
                extraArgs = extraArgs,
                supportsSkip = supportsSkip,
                posterScreen = com.nuvio.tv.core.poster.CustomPosterScreen.COLLECTIONS
            ).collect { result ->
                when (result) {
                    is NetworkResult.Success -> {
                        _uiState.update { state ->
                            val tabs = state.tabs.toMutableList()
                            if (tabIndex < tabs.size) {
                                tabs[tabIndex] = tabs[tabIndex].copy(
                                    catalogRow = result.data.filteredForRelease(state.hideUnreleasedContent),
                                    isLoading = false
                                )
                            }
                            state.copy(tabs = tabs)
                        }
                        rebuildAllTab()
                        rebuildFollowLayoutState()
                    }
                    is NetworkResult.Error -> {
                        _uiState.update { state ->
                            val tabs = state.tabs.toMutableList()
                            if (tabIndex < tabs.size) {
                                tabs[tabIndex] = tabs[tabIndex].copy(isLoading = false, error = result.message)
                            }
                            state.copy(tabs = tabs)
                        }
                        rebuildAllTab()
                        rebuildFollowLayoutState()
                    }
                    NetworkResult.Loading -> {}
                }
            }
        }
    }

    fun loadMoreItems(tabIndex: Int) {
        val state = _uiState.value
        val tab = state.tabs.getOrNull(tabIndex) ?: return

        // All tab: load more from all source tabs that still have more
        if (tab.isAllTab && hasAllTab) {
            val tabOffset = 1
            state.tabs.drop(tabOffset).forEachIndexed { index, sourceTab ->
                val sourceRow = sourceTab.catalogRow ?: return@forEachIndexed
                if (sourceRow.hasMore && !sourceRow.isLoading) {
                    loadMoreItems(index + tabOffset)
                }
            }
            return
        }

        val row = tab.catalogRow ?: return
        if (!row.hasMore || row.isLoading) return

        // Mark the tab's catalogRow as loading
        _uiState.update { s ->
            val tabs = s.tabs.toMutableList()
            if (tabIndex < tabs.size) {
                tabs[tabIndex] = tabs[tabIndex].copy(
                    catalogRow = row.copy(isLoading = true)
                )
            }
            s.copy(tabs = tabs)
        }
        rebuildAllTab()
        rebuildFollowLayoutState()

        viewModelScope.launch {
            val nextSkip = row.nextCatalogSkip()

            catalogRepository.getCatalog(
                addonBaseUrl = row.addonBaseUrl,
                addonId = row.addonId,
                addonName = row.addonName,
                catalogId = row.catalogId,
                catalogName = row.catalogName,
                type = row.apiType,
                skip = nextSkip,
                skipStep = row.skipStep,
                extraArgs = row.extraArgs,
                supportsSkip = row.supportsSkip,
                posterScreen = com.nuvio.tv.core.poster.CustomPosterScreen.COLLECTIONS
            ).collect { result ->
                when (result) {
                    is NetworkResult.Success -> {
                        _uiState.update { s ->
                            val currentTab = s.tabs.getOrNull(tabIndex)
                            val currentRow = currentTab?.catalogRow ?: return@update s
                            val incomingFiltered = if (s.hideUnreleasedContent) {
                                val today = java.time.LocalDate.now()
                                result.data.items.filterNot { it.isUnreleased(today) }
                            } else {
                                result.data.items
                            }
                            val mergedRow = currentRow.mergeCatalogPage(result.data, incomingFiltered)

                            val tabs = s.tabs.toMutableList()
                            tabs[tabIndex] = tabs[tabIndex].copy(
                                catalogRow = mergedRow.copy(isLoading = false)
                            )
                            s.copy(tabs = tabs)
                        }
                        rebuildAllTab()
                        rebuildFollowLayoutState()
                    }
                    is NetworkResult.Error -> {
                        _uiState.update { s ->
                            val currentRow = s.tabs.getOrNull(tabIndex)?.catalogRow ?: return@update s
                            val tabs = s.tabs.toMutableList()
                            tabs[tabIndex] = tabs[tabIndex].copy(
                                catalogRow = currentRow.copy(isLoading = false)
                            )
                            s.copy(tabs = tabs)
                        }
                    }
                    NetworkResult.Loading -> {}
                }
            }
        }
    }

    fun loadMoreForCatalog(catalogId: String, addonId: String, type: String) {
        val state = _uiState.value
        val tabIndex = state.tabs.indexOfFirst { tab ->
            val row = tab.catalogRow ?: return@indexOfFirst false
            row.catalogId == catalogId && row.addonId == addonId && row.apiType == type
        }
        if (tabIndex >= 0) loadMoreItems(tabIndex)
    }

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTabIndex = index) }
    }

    fun saveTabFocusState(
        tabIndex: Int,
        verticalScrollIndex: Int,
        verticalScrollOffset: Int,
        focusedItemKey: String?
    ) {
        val nextState = FolderDetailGridFocusState(
            verticalScrollIndex = verticalScrollIndex,
            verticalScrollOffset = verticalScrollOffset,
            focusedItemKey = focusedItemKey,
            hasSavedFocus = true
        )
        _tabFocusStates.update { states ->
            if (states[tabIndex] == nextState) states else states + (tabIndex to nextState)
        }
    }

    fun saveRowsFocusState(
        verticalScrollIndex: Int,
        verticalScrollOffset: Int,
        focusedRowKey: String?,
        focusedItemKeyByRow: Map<String, String>,
        catalogRowScrollStates: Map<String, Int>,
        catalogRowScrollAnchors: Map<String, String>,
        focusedRowIndex: Int = 0,
        focusedItemIndex: Int = 0
    ) {
        val nextState = com.nuvio.tv.ui.screens.home.HomeScreenFocusState(
            verticalScrollIndex = verticalScrollIndex,
            verticalScrollOffset = verticalScrollOffset,
            focusedRowKey = focusedRowKey,
            focusedItemKeyByRow = focusedItemKeyByRow,
            catalogRowScrollStates = catalogRowScrollStates,
            catalogRowScrollAnchors = catalogRowScrollAnchors,
            focusedRowIndex = focusedRowIndex,
            focusedItemIndex = focusedItemIndex,
            hasSavedFocus = true
        )
        if (_rowsFocusState.value != nextState) {
            _rowsFocusState.value = nextState
        }
    }

    fun saveFollowLayoutFocusState(
        verticalScrollIndex: Int,
        verticalScrollOffset: Int,
        focusedRowKey: String?,
        focusedItemKeyByRow: Map<String, String>,
        catalogRowScrollStates: Map<String, Int>,
        catalogRowScrollAnchors: Map<String, String>,
        focusedRowIndex: Int = 0,
        focusedItemIndex: Int = 0
    ) {
        val nextState = com.nuvio.tv.ui.screens.home.HomeScreenFocusState(
            verticalScrollIndex = verticalScrollIndex,
            verticalScrollOffset = verticalScrollOffset,
            focusedRowKey = focusedRowKey,
            focusedItemKeyByRow = focusedItemKeyByRow,
            catalogRowScrollStates = catalogRowScrollStates,
            catalogRowScrollAnchors = catalogRowScrollAnchors,
            focusedRowIndex = focusedRowIndex,
            focusedItemIndex = focusedItemIndex,
            hasSavedFocus = true
        )
        if (_followLayoutFocusState.value != nextState) {
            _followLayoutFocusState.value = nextState
        }
    }

    fun saveFollowLayoutGridFocusState(
        verticalScrollIndex: Int,
        verticalScrollOffset: Int,
        focusedItemKey: String?
    ) {
        val nextState = com.nuvio.tv.ui.screens.home.HomeScreenFocusState(
            verticalScrollIndex = verticalScrollIndex,
            verticalScrollOffset = verticalScrollOffset,
            focusedItemKey = focusedItemKey,
            hasSavedFocus = true
        )
        if (_followLayoutFocusState.value != nextState) {
            _followLayoutFocusState.value = nextState
        }
    }

    private fun buildAddonTabLabels(source: AddonCatalogCollectionSource, catalogName: String?): Pair<String, String> {
        val typeLabel = when (source.type.lowercase()) {
            "movie" -> appContext.getString(R.string.type_movies)
            "series" -> appContext.getString(R.string.type_series_plural)
            else -> source.type.replaceFirstChar { it.uppercase() }
        }
        val baseName = if (!catalogName.isNullOrBlank()) {
            catalogName.replaceFirstChar { it.uppercase() }
        } else {
            typeLabel
        }
        val effectiveGenre = source.genre?.takeIf { it.isNotBlank() && !it.equals("None", ignoreCase = true) }
        val name = effectiveGenre?.let { "$baseName · $it" } ?: baseName
        return name to typeLabel
    }

    private fun buildCatalogExtraArgs(source: AddonCatalogCollectionSource): Map<String, String> {
        val genre = source.genre?.takeIf { it.isNotBlank() && !it.equals("None", ignoreCase = true) } ?: return emptyMap()
        return mapOf("genre" to genre)
    }

    fun scrollToTop() {
        _scrollToTopTrigger.value++
    }
}

/** Drops unreleased items from a freshly-loaded row when the user toggle is on. */
private fun CatalogRow.filteredForRelease(hideUnreleased: Boolean): CatalogRow {
    if (!hideUnreleased) return this
    val today = java.time.LocalDate.now()
    val filtered = items.filterNot { it.isUnreleased(today) }
    return if (filtered.size == items.size) this else copy(items = filtered)
}
