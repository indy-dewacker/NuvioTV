package com.nuvio.tv.ui.screens.home

import android.util.Log
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.core.util.toDetailReleaseStatus
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.findCollectionCatalog
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class CoreLayoutPrefs(
    val layout: HomeLayout,
    val heroCatalogKeys: List<String>,
    val heroSectionEnabled: Boolean,
    val posterLabelsEnabled: Boolean,
    val modernPosterLabelsEnabled: Boolean,
    val catalogAddonNameEnabled: Boolean,
    val catalogTypeSuffixEnabled: Boolean,
    val classicFocusGradientEnabled: Boolean,
    val hideUnreleasedContent: Boolean,
    val showFullReleaseDate: Boolean
)

private data class FocusedBackdropPrefs(
    val expandEnabled: Boolean,
    val expandDelaySeconds: Int
)

private data class LayoutUiPrefs(
    val layout: HomeLayout,
    val heroCatalogKeys: List<String>,
    val heroSectionEnabled: Boolean,
    val posterLabelsEnabled: Boolean,
    val modernPosterLabelsEnabled: Boolean,
    val catalogAddonNameEnabled: Boolean,
    val catalogTypeSuffixEnabled: Boolean,
    val classicFocusGradientEnabled: Boolean,
    val hideUnreleasedContent: Boolean,
    val showFullReleaseDate: Boolean,
    val modernLandscapePostersEnabled: Boolean,
    val alwaysShowLandscapeClearlogo: Boolean = false,
    val heroDescriptionAutoScrollEnabled: Boolean = false,
    val modernHeroFullScreenBackdropEnabled: Boolean,
    val focusedBackdropExpandEnabled: Boolean,
    val focusedBackdropExpandDelaySeconds: Int,
    val posterCardWidthDp: Int,
    val posterCardHeightDp: Int,
    val posterCardCornerRadiusDp: Int
)

private data class ModernLayoutPrefs(
    val landscapePosters: Boolean,
    val fullScreenBackdrop: Boolean,
    val alwaysShowLandscapeClearlogo: Boolean
)

@OptIn(FlowPreview::class)
internal fun HomeViewModel.observeLayoutPreferencesPipeline() {
    val coreLayoutPrefsFlow = combine(
        combine(
            layoutPreferenceDataStore.selectedLayout,
            layoutPreferenceDataStore.heroCatalogSelections,
            layoutPreferenceDataStore.heroSectionEnabled,
            combine(
                layoutPreferenceDataStore.posterLabelsEnabled,
                layoutPreferenceDataStore.modernPosterLabelsEnabled,
                ::Pair
            ),
            layoutPreferenceDataStore.catalogAddonNameEnabled
        ) { layout, heroCatalogKeys, heroSectionEnabled, (posterLabelsEnabled, modernPosterLabelsEnabled), catalogAddonNameEnabled ->
            CoreLayoutPrefs(
                layout = layout,
                heroCatalogKeys = heroCatalogKeys,
                heroSectionEnabled = heroSectionEnabled,
                posterLabelsEnabled = posterLabelsEnabled,
                modernPosterLabelsEnabled = modernPosterLabelsEnabled,
                catalogAddonNameEnabled = catalogAddonNameEnabled,
                catalogTypeSuffixEnabled = true,
                classicFocusGradientEnabled = false,
                hideUnreleasedContent = false,
                showFullReleaseDate = true
            )
        },
        layoutPreferenceDataStore.catalogTypeSuffixEnabled,
        layoutPreferenceDataStore.hideUnreleasedContent,
        layoutPreferenceDataStore.showFullReleaseDate,
        layoutPreferenceDataStore.classicFocusGradientEnabled
    ) { corePrefs, catalogTypeSuffixEnabled, hideUnreleasedContent, showFullReleaseDate, classicFocusGradientEnabled ->
        corePrefs.copy(
            catalogTypeSuffixEnabled = catalogTypeSuffixEnabled,
            classicFocusGradientEnabled = classicFocusGradientEnabled,
            hideUnreleasedContent = hideUnreleasedContent,
            showFullReleaseDate = showFullReleaseDate
        )
    }

    val focusedBackdropPrefsFlow = combine(
        layoutPreferenceDataStore.focusedPosterBackdropExpandEnabled,
        layoutPreferenceDataStore.focusedPosterBackdropExpandDelaySeconds
    ) { expandEnabled, expandDelaySeconds ->
        FocusedBackdropPrefs(
            expandEnabled = expandEnabled,
            expandDelaySeconds = expandDelaySeconds
        )
    }

    val modernLayoutPrefsFlow = combine(
        layoutPreferenceDataStore.modernLandscapePostersEnabled,
        layoutPreferenceDataStore.modernHeroFullScreenBackdropEnabled,
        layoutPreferenceDataStore.alwaysShowLandscapeClearlogo
    ) { landscapePosters, fullScreenBackdrop, alwaysShowLandscapeClearlogo ->
        ModernLayoutPrefs(
            landscapePosters = landscapePosters,
            fullScreenBackdrop = fullScreenBackdrop,
            alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo
        )
    }

    val baseLayoutUiPrefsFlow = combine(
        coreLayoutPrefsFlow,
        focusedBackdropPrefsFlow,
        layoutPreferenceDataStore.posterCardWidthDp,
        layoutPreferenceDataStore.posterCardHeightDp,
        layoutPreferenceDataStore.posterCardCornerRadiusDp
    ) { corePrefs, focusedBackdropPrefs, posterCardWidthDp, posterCardHeightDp, posterCardCornerRadiusDp ->
        LayoutUiPrefs(
            layout = corePrefs.layout,
            heroCatalogKeys = corePrefs.heroCatalogKeys,
            heroSectionEnabled = corePrefs.heroSectionEnabled,
            posterLabelsEnabled = corePrefs.posterLabelsEnabled,
            modernPosterLabelsEnabled = corePrefs.modernPosterLabelsEnabled,
            catalogAddonNameEnabled = corePrefs.catalogAddonNameEnabled,
            catalogTypeSuffixEnabled = corePrefs.catalogTypeSuffixEnabled,
            classicFocusGradientEnabled = corePrefs.classicFocusGradientEnabled,
            hideUnreleasedContent = corePrefs.hideUnreleasedContent,
            showFullReleaseDate = corePrefs.showFullReleaseDate,
            modernLandscapePostersEnabled = false,
            modernHeroFullScreenBackdropEnabled = false,
            focusedBackdropExpandEnabled = focusedBackdropPrefs.expandEnabled,
            focusedBackdropExpandDelaySeconds = focusedBackdropPrefs.expandDelaySeconds,
            posterCardWidthDp = posterCardWidthDp,
            posterCardHeightDp = posterCardHeightDp,
            posterCardCornerRadiusDp = posterCardCornerRadiusDp
        )
    }

    viewModelScope.launch {
        combine(
            baseLayoutUiPrefsFlow,
            modernLayoutPrefsFlow,
            layoutPreferenceDataStore.heroDescriptionAutoScrollEnabled
        ) { basePrefs, modernPrefs, heroDescriptionAutoScrollEnabled ->
            basePrefs.copy(
                modernLandscapePostersEnabled = modernPrefs.landscapePosters,
                modernHeroFullScreenBackdropEnabled = modernPrefs.fullScreenBackdrop,
                alwaysShowLandscapeClearlogo = modernPrefs.alwaysShowLandscapeClearlogo,
                heroDescriptionAutoScrollEnabled = heroDescriptionAutoScrollEnabled,
            )
        }
            .distinctUntilChanged()
            .debounce(300)
            .collectLatest { prefs ->
                val effectivePosterLabelsEnabled = if (prefs.layout == HomeLayout.MODERN) {
                    prefs.modernPosterLabelsEnabled
                } else {
                    prefs.posterLabelsEnabled
                }
                val previousState = _uiState.value
                val heroKeysChanged = currentHeroCatalogKeys != prefs.heroCatalogKeys
                val shouldRefreshCatalogPresentation =
                    heroKeysChanged ||
                        previousState.heroSectionEnabled != prefs.heroSectionEnabled ||
                        previousState.homeLayout != prefs.layout ||
                        previousState.hideUnreleasedContent != prefs.hideUnreleasedContent ||
                        previousState.posterCardWidthDp != prefs.posterCardWidthDp
                currentHeroCatalogKeys = prefs.heroCatalogKeys
                // Reset focus state when layout changes so the outgoing
                // layout's onDispose doesn't poison the incoming layout
                // (e.g., Modern dispose saves hasSavedFocus=true right
                // before Classic composes, preventing hero initial focus).
                if (previousState.layoutPreferencesReady && previousState.homeLayout != prefs.layout) {
                    // Suppress the outgoing layout's onDispose from saving
                    // stale focus state before the incoming layout composes.
                    suppressFocusSave = true
                    clearFocusState()
                }
                _uiState.update {
                    it.copy(
                        layoutPreferencesReady = true,
                        homeLayout = prefs.layout,
                        heroCatalogKeys = prefs.heroCatalogKeys,
                        heroSectionEnabled = prefs.heroSectionEnabled,
                        posterLabelsEnabled = effectivePosterLabelsEnabled,
                        catalogAddonNameEnabled = prefs.catalogAddonNameEnabled,
                        catalogTypeSuffixEnabled = prefs.catalogTypeSuffixEnabled,
                        classicFocusGradientEnabled = prefs.classicFocusGradientEnabled && prefs.layout == HomeLayout.CLASSIC,
                        hideUnreleasedContent = prefs.hideUnreleasedContent,
                        showFullReleaseDate = prefs.showFullReleaseDate,
                        modernLandscapePostersEnabled = prefs.modernLandscapePostersEnabled,
                        alwaysShowLandscapeClearlogo = prefs.alwaysShowLandscapeClearlogo,
                        heroDescriptionAutoScrollEnabled = prefs.heroDescriptionAutoScrollEnabled,
                        modernHeroFullScreenBackdropEnabled = prefs.modernHeroFullScreenBackdropEnabled,
                        focusedPosterBackdropExpandEnabled = prefs.focusedBackdropExpandEnabled,
                        focusedPosterBackdropExpandDelaySeconds = prefs.focusedBackdropExpandDelaySeconds,
                        posterCardWidthDp = prefs.posterCardWidthDp,
                        posterCardHeightDp = prefs.posterCardHeightDp,
                        posterCardCornerRadiusDp = prefs.posterCardCornerRadiusDp
                    )
                }
                if (shouldRefreshCatalogPresentation) {
                    // When switching to GRID layout, load all pending lazy catalogs
                    // since grid doesn't support placeholder shimmer rows.
                    if (prefs.layout == HomeLayout.GRID) {
                        loadAllPendingLazyCatalogs()
                    }
                    // When hero catalog keys change, load any hero catalogs
                    // not yet in catalogsMap (e.g., after startup race or
                    // when user changes hero selection in settings).
                    if (heroKeysChanged && prefs.heroCatalogKeys.isNotEmpty()) {
                        loadHeroCatalogsPipeline()
                    } else {
                        scheduleUpdateCatalogRows()
                    }
                }
            }
    }
}

@OptIn(FlowPreview::class)
internal fun HomeViewModel.observeModernHomePresentationPipeline() {
    viewModelScope.launch {
        combine(uiState, _currentLocaleTag) { state, localeTag ->
                ModernHomePresentationInput(
                    homeRows = state.homeRows,
                    catalogRows = state.catalogRows,
                    continueWatchingItems = state.continueWatchingItems,
                    upcomingItems = state.upcomingItems,
                    useLandscapePosters = state.modernLandscapePostersEnabled,
                    showCatalogTypeSuffix = state.catalogTypeSuffixEnabled,
                    showFullReleaseDate = state.showFullReleaseDate,
                    localeTag = localeTag
                )
            }
            // Compare by row structure only (keys + item counts), not by item content.
            .distinctUntilChanged { old, new ->
                old.homeRows === new.homeRows
                    && old.continueWatchingItems == new.continueWatchingItems
                    && old.upcomingItems == new.upcomingItems
                    && old.useLandscapePosters == new.useLandscapePosters
                    && old.showCatalogTypeSuffix == new.showCatalogTypeSuffix
                    && old.showFullReleaseDate == new.showFullReleaseDate
                    && old.localeTag == new.localeTag
                    && old.catalogRows.size == new.catalogRows.size
            }
            .debounce {
                // Use a longer debounce while catalogs are still loading to
                // avoid repeated expensive presentation builds during the
                // initial burst of catalog arrivals.
                if (catalogsLoadInProgress) 300L else 80L
            }
            .collectLatest { input ->
                val shouldWarmStart = _modernHomePresentation.value.rows.list.isEmpty()
                val visibleCatalogRowCount = input.catalogRows.count { it.items.isNotEmpty() }
                val warmStartCatalogRowCount = if (input.continueWatchingItems.isNotEmpty()) 2 else 3

                if (shouldWarmStart && visibleCatalogRowCount > warmStartCatalogRowCount) {
                    val warmStartPresentation = withContext(Dispatchers.Default) {
                        buildModernHomePresentation(
                            input = input,
                            cache = modernCarouselRowBuildCache,
                            context = appContext,
                            maxCatalogRows = warmStartCatalogRowCount
                        )
                    }
                    if (_modernHomePresentation.value != warmStartPresentation) {
                        _modernHomePresentation.value = warmStartPresentation
                    }
                }

                val presentation = withContext(Dispatchers.Default) {
                    buildModernHomePresentation(
                        input = input,
                        cache = modernCarouselRowBuildCache,
                        context = appContext
                    )
                }
                if (_modernHomePresentation.value != presentation) {
                    _modernHomePresentation.value = presentation
                }
            }
    }
}

private fun HomeViewModel.prefetchDetailMeta(type: String, id: String) {
    if (!backgroundMetaPrefetchedIds.add(id)) return
    viewModelScope.launch(Dispatchers.IO) {
        val result = metaRepository.getMetaFromAllAddons(
            type = type,
            id = id
        ).first { it !is NetworkResult.Loading }
        val meta = (result as? NetworkResult.Success)?.data ?: return@launch
        _detailStatuses.update { it + (id to meta.toDetailReleaseStatus()) }
        if (meta.malScore != null || meta.genres.isNotEmpty()) {
            updateHeroExtras(id) { it.copy(malScore = meta.malScore, genres = meta.genres) }
        }
    }
}

private fun HomeViewModel.updateHeroExtras(key: String, change: (HeroMetaExtras) -> HeroMetaExtras) =
    heroMetaExtras.update { it + (key to change(it[key] ?: HeroMetaExtras())) }

/**
 * Looks up what the hero of a focused Continue Watching card or folder still misses. Catalog titles
 * go through [onItemFocusPipeline]. Debounced like it, and held back until startup has settled.
 */
internal fun HomeViewModel.onHeroFocusPipeline(payload: ModernPayload) {
    heroFocusJob?.cancel()
    heroFocusJob = viewModelScope.launch {
        do delay(HomeViewModel.EXTERNAL_META_PREFETCH_FOCUS_DEBOUNCE_MS) while (startupGracePeriodActive)
        when (payload) {
            is ModernPayload.Catalog -> Unit
            is ModernPayload.ContinueWatching -> {
                val contentId = payload.item.contentId()
                prefetchDetailMeta(payload.item.contentType(), contentId)
                val planned = aniListBookmark.plannedEpisodes(contentId).firstOrNull { it != null }
                updateHeroExtras(contentId) { it.copy(plannedEpisodes = planned) }
            }
            is ModernPayload.CollectionFolder -> {
                if (heroMetaExtras.value[payload.heroExtrasKey]?.summary != null) return@launch
                val titles = withContext(Dispatchers.IO) { folderTitles(payload) }
                folderSummary(titles) { appContext.getString(R.string.home_folder_summary_more, it) }
                    ?.let { summary -> updateHeroExtras(payload.heroExtrasKey) { it.copy(summary = summary) } }
            }
        }
    }
}

/** The titles in the folder's first catalog, or none when that catalog cannot be read. */
private suspend fun HomeViewModel.folderTitles(payload: ModernPayload.CollectionFolder): List<String> {
    val source = collectionsCache.firstOrNull { it.id == payload.collectionId }
        ?.folders?.firstOrNull { it.id == payload.folderId }
        ?.catalogSources?.firstOrNull()
        ?: return emptyList()
    val (addon, catalog) = addonsCache.sortedByDescending { it.id == source.addonId }
        .firstNotNullOfOrNull { addon ->
            addon.catalogs.findCollectionCatalog(source.type, source.catalogId)?.let { addon to it }
        }
        ?: return emptyList()
    val genre = source.genre?.takeIf { it.isNotBlank() && !it.equals("None", ignoreCase = true) }
    val result = catalogRepository.getCatalog(
        addonBaseUrl = addon.baseUrl,
        addonId = addon.id,
        addonName = addon.displayName,
        catalogId = source.catalogId,
        catalogName = catalog.name,
        type = catalog.apiType,
        skip = 0,
        skipStep = catalog.skipStep(),
        extraArgs = genre?.let { mapOf("genre" to it) } ?: emptyMap(),
        supportsSkip = catalog.supportsExtra("skip")
    ).firstOrNull { it !is NetworkResult.Loading }
    val row = (result as? NetworkResult.Success)?.data ?: return emptyList()
    val today = LocalDate.now()
    return row.items
        .filterNot { uiState.value.hideUnreleasedContent && it.isUnreleased(today) }
        .map { it.name }
}

private const val FOLDER_SUMMARY_TITLES = 4

/** Names the first few of [titles]; [more] words it when the folder holds others too. */
internal fun folderSummary(titles: List<String>, more: (String) -> String): String? {
    val named = titles.filter { it.isNotBlank() }.distinct()
    if (named.isEmpty()) return null
    val shown = named.take(FOLDER_SUMMARY_TITLES).joinToString(", ")
    return if (named.size > FOLDER_SUMMARY_TITLES) more(shown) else shown
}

/**
 * Warms the addon meta (and watch progress) of the focused item so the detail screen opens fast.
 * Debounced so a fast scroll only prefetches where focus settles. Focus during the startup grace
 * period waits for it to end: a title that keeps focus reports it only once.
 */
internal fun HomeViewModel.onItemFocusPipeline(item: MetaPreview) {
    if (pendingFocusPrefetchItemId == item.id) return
    pendingFocusPrefetchItemId = item.id
    focusPrefetchJob?.cancel()
    focusPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            delay(maxOf(HomeViewModel.EXTERNAL_META_PREFETCH_FOCUS_DEBOUNCE_MS, remainingStartupGraceMs()))
            prefetchDetailMeta(item.apiType, item.id)
            watchProgressRepository.getAllEpisodeProgress(item.id.substringBefore(":")).first()
        } finally {
            if (pendingFocusPrefetchItemId == item.id) pendingFocusPrefetchItemId = null
        }
    }
}

internal fun HomeViewModel.preloadAdjacentItemPipeline(item: MetaPreview) {
    if (startupGracePeriodActive) return
    if (pendingFocusPrefetchItemId == item.id || pendingAdjacentPrefetchItemId == item.id) return
    pendingAdjacentPrefetchItemId = item.id
    adjacentItemPrefetchJob?.cancel()
    adjacentItemPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            delay(HomeViewModel.EXTERNAL_META_PREFETCH_ADJACENT_DEBOUNCE_MS)
            prefetchDetailMeta(item.apiType, item.id)
        } finally {
            if (pendingAdjacentPrefetchItemId == item.id) pendingAdjacentPrefetchItemId = null
        }
    }
}
