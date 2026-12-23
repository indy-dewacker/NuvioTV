@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlinx.coroutines.FlowPreview::class
)

package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.withFrameNanos
import android.os.SystemClock
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.metrics.performance.PerformanceMetricsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import coil3.request.CachePolicy
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import kotlin.math.abs
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nuvio.tv.R
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.core.util.DetailReleaseStatus
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.ContinueWatchingOptionsDialog
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.ui.util.LocalRecompositionHighlighterEnabled
import com.nuvio.tv.ui.util.StableList
import com.nuvio.tv.ui.util.StableRef
import com.nuvio.tv.ui.util.asStable
import com.nuvio.tv.ui.util.formatHeroRuntime
import com.nuvio.tv.ui.util.recompositionHighlighter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Height of the wide card as a fraction of its width, matching the 2.5:1 shape of the mobile card.
private const val WIDE_CARD_HEIGHT_RATIO = 0.4f

private class ItemIdentitySnapshot(
    var byRow: Map<String, StableList<String>> = emptyMap()
)

internal fun findRelocatedItemIndex(
    previousIdentities: List<String>?,
    currentIdentities: List<String>,
    storedIndex: Int?
): Int? {
    if (storedIndex == null) return null
    val previousIdentity = previousIdentities?.getOrNull(storedIndex) ?: return null
    return currentIdentities.indexOf(previousIdentity).takeIf { it >= 0 }
}

@Composable
fun ModernHomeContent(
    uiState: HomeUiState,
    modernPresentation: ModernHomePresentationState = ModernHomePresentationState(),
    focusState: HomeScreenFocusState,
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit = {},
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit = {},
    showContinueWatchingManualPlayOption: Boolean = false,
    onLoadMoreCatalog: (String, String, String) -> Unit,
    onRemoveContinueWatching: (String, Int?, Int?, Boolean) -> Unit,
    onMarkContinueWatchingWatched: (ContinueWatchingItem) -> Unit = {},
    isCatalogItemWatched: (MetaPreview) -> Boolean = { false },
    onCatalogItemLongPress: (MetaPreview, String) -> Unit = { _, _ -> },
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    onItemFocus: (MetaPreview) -> Unit = {},
    detailStatusFor: (String) -> DetailReleaseStatus?,
    onPreloadAdjacentItem: (MetaPreview) -> Unit = {},
    heroMetaExtras: State<Map<String, HeroMetaExtras>> = NoHeroMetaExtras,
    onHeroFocus: (ModernPayload) -> Unit = {},
    onSaveFocusState: (Int, Int, String?, Map<String, String>, Map<String, Int>, Map<String, String>, Int, Int) -> Unit,
    onFocusedRowKeyChanged: (String?) -> Unit = {},
    scrollToTopTrigger: Int = 0,
    onRequestLazyCatalogLoad: (String) -> Unit = {},
    onRowItemFocusedCallback: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    blockLeftOnFirstExpandedItem: Boolean = false
) {
    val onRowItemFocusedPassedDown = rememberUpdatedState(onRowItemFocusedCallback)
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val sidebarExpanded = LocalSidebarExpanded.current
    val isSidebarExpanded = remember(sidebarExpanded) { derivedStateOf { sidebarExpanded } }
    val lifecycleOwner = LocalLifecycleOwner.current
    val useLandscapePosters = uiState.modernLandscapePostersEnabled
    val alwaysShowLandscapeClearlogo = uiState.alwaysShowLandscapeClearlogo
    val fullScreenBackdrop = uiState.modernHeroFullScreenBackdropEnabled
    val effectiveExpandEnabled = uiState.focusedPosterBackdropExpandEnabled && !useLandscapePosters
    val shouldActivateFocusedPosterFlow = effectiveExpandEnabled
    val presentation = modernPresentation
    val carouselRows = presentation.rows

    val hasCollections = remember(uiState.homeRows) {
        uiState.homeRows.any { it is HomeRow.CollectionRow }
    }
    val hasCatalogs = uiState.catalogRows.isNotEmpty()
    if (hasCollections && !hasCatalogs && uiState.installedAddonsCount > 0 && uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        return
    }

    if (carouselRows.list.isEmpty()) {
        if (uiState.heroSectionEnabled && uiState.heroItems.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxSize()) {
                com.nuvio.tv.ui.components.HeroCarousel(
                    items = uiState.heroItems.asStable(),
                    descriptionAutoScrollEnabled = uiState.heroDescriptionAutoScrollEnabled,
                    onItemClick = { item ->
                        onNavigateToDetail(item.id, item.apiType, "")
                    },
                    onItemFocus = { item -> onItemFocus(item) },
                    detailStatusFor = detailStatusFor
                )
            }
        }
        return
    }

    val carouselLookups = presentation.lookups
    val rowIndexByKey = carouselLookups.rowIndexByKey
    val rowByKey = carouselLookups.rowByKey
    val rowKeyByGlobalRowIndex = carouselLookups.rowKeyByGlobalRowIndex
    val activeRowKeys = carouselLookups.activeRowKeys
    val activeCatalogItemIds = carouselLookups.activeCatalogItemIds

    val verticalRowListState = rememberLazyListState(
        initialFirstVisibleItemIndex = focusState.verticalScrollIndex,
        initialFirstVisibleItemScrollOffset = focusState.verticalScrollOffset
    )
    val isVerticalRowsScrollingState = remember(verticalRowListState) {
        derivedStateOf { verticalRowListState.isScrollInProgress }
    }

    val rowListStates = remember { HashMap<String, LazyListState>() }
    val loadMoreRequestedTotals = remember { HashMap<String, Int>() }

    val focusedItemByRow = remember { HashMap<String, Int>() }
    val itemIdentitySnapshot = remember { ItemIdentitySnapshot() }
    val stableFocusedItemByRow = remember { StableRef<MutableMap<String, Int>>(focusedItemByRow) }
    val stableRowListStates = remember { StableRef<MutableMap<String, LazyListState>>(rowListStates) }
    val stableLoadMoreRequestedTotals = remember { StableRef<MutableMap<String, Int>>(loadMoreRequestedTotals) }
    val targetFocusStore = remember { TargetFocusStore() }
    if (focusState.hasSavedFocus && focusedItemByRow.isEmpty()) {
        // Every row is saved, so restore every row, not only the one that held focus.
        val rowsByKey = carouselRows.list.associateBy { it.key }
        focusState.focusedItemKeyByRow.forEach { (rowKey, savedItemKey) ->
            if (savedItemKey.isBlank()) return@forEach
            val row = rowsByKey[rowKey] ?: return@forEach
            val itemIndex = row.items.list.indexOfFirst { it.key == savedItemKey }
            if (itemIndex >= 0) focusedItemByRow[rowKey] = itemIndex
        }
    }

    val focusHolder = remember {
        object {
            var activeRowKey: String? = null
            var activeItemIndex: Int = 0
        }
    }
    val activeRowKey = remember { mutableStateOf<String?>(null) }
    val activeItemIndex = remember { mutableIntStateOf(0) }
    var initialAutoSelectedKey by remember { mutableStateOf<String?>(null) }
    val pendingRowFocusKey = remember { mutableStateOf<String?>(null) }
    val pendingRowFocusIndex = remember { mutableStateOf<Int?>(null) }
    val pendingRowFocusNonce = remember { mutableIntStateOf(0) }
    val restoredFromSavedState = remember { mutableStateOf(false) }
    val optionsItem = remember { mutableStateOf<ContinueWatchingItem?>(null) }
    val removedCard = remember { mutableStateOf<RemovedCard?>(null) }
    val lastFocusedContinueWatchingIndex = remember { mutableIntStateOf(-1) }
    val lastHeroNavigationAtMs = remember { mutableLongStateOf(0L) }
    val heroFocusSettleDelayMs = remember { mutableLongStateOf(MODERN_HERO_FOCUS_DEBOUNCE_MS) }
    val isFastScrolling = remember { mutableStateOf(false) }
    val isRapidHorizontalNav = remember { mutableStateOf(false) }
    val focusedCatalogSelection = remember { mutableStateOf<FocusedCatalogSelection?>(null) }
    val expandedCatalogFocusKey = remember { mutableStateOf<String?>(null) }
    val expansionInteractionNonce = remember { mutableIntStateOf(0) }

    // Improved Back navigation: when focused item is not the first in a row,
    // scroll the row to the start and focus the first item instead of opening the sidebar.
    // Disabled when the sidebar owns focus (expanded) so Back can exit the app.
    val backScrollScope = rememberCoroutineScope()
    val contentHasFocus = remember { mutableStateOf(false) }
    val shouldInterceptBack = remember {
        derivedStateOf {
            if (!contentHasFocus.value) return@derivedStateOf false
            activeRowKey.value != null && activeItemIndex.intValue > 0
        }
    }
    // The slots of the active card and of a focus request still waiting for its card.
    val currentTargetSlots = remember {
        {
            val activeKey = activeRowKey.value
            val activeSlot = if (activeKey != null) {
                TargetFocusStore.slotKey(activeKey, activeItemIndex.intValue)
            } else null
            val pendingKey = pendingRowFocusKey.value
            val pendingSlot = if (pendingKey != null) {
                TargetFocusStore.slotKey(pendingKey, pendingRowFocusIndex.value ?: 0)
            } else null
            activeSlot to pendingSlot
        }
    }
    LaunchedEffect(targetFocusStore) {
        snapshotFlow(currentTargetSlots).collect { (activeSlot, pendingSlot) ->
            targetFocusStore.updateTargets(activeSlot, pendingSlot)
        }
    }
    IsolatedReadScope {
        BackHandler(enabled = shouldInterceptBack.value) {
            val rowKey = activeRowKey.value ?: return@BackHandler
            val listState = rowListStates[rowKey]
            focusedItemByRow[rowKey] = 0
            focusHolder.activeItemIndex = 0
            activeItemIndex.intValue = 0
            pendingRowFocusKey.value = rowKey
            pendingRowFocusIndex.value = 0
            pendingRowFocusNonce.intValue++
            backScrollScope.launch {
                listState?.scrollToItem(0, 0)
            }
        }
    }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            verticalRowListState.scrollToItem(0, 0)
        }
    }

    val currentView = LocalView.current
    val metricsHolder = PerformanceMetricsState.getHolderForHierarchy(currentView)
    LaunchedEffect(verticalRowListState) {
        snapshotFlow { verticalRowListState.isScrollInProgress }
            .collect { scrolling ->
                metricsHolder.state?.putState("HomeScrolling", scrolling.toString())
            }
    }
    // Both effects restart when the settled selection or scroll state changes. Hosting them in their
    // own scope keeps those changes from recomposing the whole home content on every focus move.
    IsolatedReadScope {
        LaunchedEffect(
            focusedCatalogSelection.value?.focusKey,
            expansionInteractionNonce.intValue,
            shouldActivateFocusedPosterFlow,
            uiState.focusedPosterBackdropExpandDelaySeconds,
            verticalRowListState.isScrollInProgress,
            // Re-run when the sidebar takes/returns focus so a pending expand cannot
            // complete while the user is on the Home button (#2815).
            isSidebarExpanded.value
        ) {
            // Always clear first so sidebar open / selection change collapses immediately.
            expandedCatalogFocusKey.value = null
            if (!shouldActivateFocusedPosterFlow) return@LaunchedEffect
            if (isSidebarExpanded.value) return@LaunchedEffect
            if (verticalRowListState.isScrollInProgress) return@LaunchedEffect
            val selection = focusedCatalogSelection.value ?: return@LaunchedEffect
            if (selection.payload !is ModernPayload.Catalog) return@LaunchedEffect
            val expansionDelayMs = (uiState.focusedPosterBackdropExpandDelaySeconds.coerceAtLeast(0) * 1000L).coerceAtLeast(150L)
            delay(expansionDelayMs)
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
            if (shouldActivateFocusedPosterFlow &&
                !isSidebarExpanded.value &&
                !verticalRowListState.isScrollInProgress &&
                focusedCatalogSelection.value?.focusKey == selection.focusKey
            ) {
                expandedCatalogFocusKey.value = selection.focusKey
            }
        }

    }

    val currentItemIdentitiesByRow = carouselLookups.itemIdentitiesByRow.map
    if (itemIdentitySnapshot.byRow !== currentItemIdentitiesByRow) {
        // Runs when the rows change, not when focus does: reading focusedItemByRow observably here
        // would subscribe this whole composable to every focus move.
        Snapshot.withoutReadObservation {
            var relocatedAny = false
            currentItemIdentitiesByRow.forEach { (rowKey, currentIdentities) ->
                val storedIndex = focusedItemByRow[rowKey]
                val relocatedIndex = findRelocatedItemIndex(
                    previousIdentities = itemIdentitySnapshot.byRow[rowKey]?.list,
                    currentIdentities = currentIdentities.list,
                    storedIndex = storedIndex
                )
                if (relocatedIndex != null && relocatedIndex != storedIndex) {
                    focusedItemByRow[rowKey] = relocatedIndex
                    // The hero reads its own index, synced by an effect keyed on the row size, so it
                    // would land a frame late and show whatever took the old index meanwhile.
                    if (rowKey == activeRowKey.value) {
                        focusHolder.activeItemIndex = relocatedIndex
                        activeItemIndex.intValue = relocatedIndex
                        // A focused card that only moves is not scrolled into view, so a card moving
                        // to the front would stay partly behind the edge the row was scrolled past.
                        rowListStates[rowKey]?.let { listState ->
                            if (relocatedIndex < listState.firstVisibleItemIndex ||
                                (relocatedIndex == listState.firstVisibleItemIndex &&
                                    listState.firstVisibleItemScrollOffset > 0)
                            ) {
                                listState.requestScrollToItem(relocatedIndex)
                            }
                        }
                    }
                    // Focus restored on return can still be waiting for its card, as when playback
                    // returns to Home before Continue Watching moves the watched card to the front.
                    if (pendingRowFocusKey.value == rowKey && pendingRowFocusIndex.value == storedIndex) {
                        pendingRowFocusIndex.value = relocatedIndex
                        pendingRowFocusNonce.intValue++
                    }
                    relocatedAny = true
                }
            }
            // The cards are composed at their new places in this frame, but the store's flow only
            // catches up after it. Until then the store still marks the old place, and the card that
            // moved into it would take focus from the card that moved away.
            if (relocatedAny) {
                val (activeSlot, pendingSlot) = currentTargetSlots()
                targetFocusStore.updateTargets(activeSlot, pendingSlot)
            }
        }
        itemIdentitySnapshot.byRow = currentItemIdentitiesByRow
    }

    LaunchedEffect(carouselRows, focusState.hasSavedFocus) {
        rowListStates.keys.retainAll(activeRowKeys)
        loadMoreRequestedTotals.keys.retainAll(activeRowKeys)
        val staleSelection = focusedCatalogSelection.value?.let { selection ->
            when (val payload = selection.payload) {
                is ModernPayload.Catalog -> !payload.itemId.startsWith("__placeholder_") && payload.itemId !in activeCatalogItemIds.set
                is ModernPayload.CollectionFolder -> carouselRows.list.none { row ->
                    row.items.list.any { item ->
                        (item.payload as? ModernPayload.CollectionFolder)?.focusKey == selection.focusKey
                    }
                }
                is ModernPayload.ContinueWatching -> true
            }
        } ?: false
        if (staleSelection) {
            focusedCatalogSelection.value = null
            expandedCatalogFocusKey.value = null
        }
        val currentSelection = focusedCatalogSelection.value
        val currentCatalogPayload = currentSelection?.payload as? ModernPayload.Catalog
        if (currentSelection != null && currentCatalogPayload != null && currentCatalogPayload.itemId.startsWith("__placeholder_")) {
            val activeKey = focusHolder.activeRowKey
            val activeIdx = focusHolder.activeItemIndex
            val activeRow = activeKey?.let { rowByKey.map[it] }
            val realItem = activeRow?.items?.list?.getOrNull(activeIdx)
            val realPayload = realItem?.payload as? ModernPayload.Catalog
            if (realPayload != null && !realPayload.itemId.startsWith("__placeholder_")) {
                focusedCatalogSelection.value = FocusedCatalogSelection(
                    focusKey = realPayload.focusKey,
                    payload = realPayload
                )
                expandedCatalogFocusKey.value = null
            }
        }

        carouselRows.list.forEach { row ->
            if (row.items.list.isNotEmpty() && row.key !in focusedItemByRow) {
                focusedItemByRow[row.key] = 0
            }
        }

        if (!restoredFromSavedState.value && focusState.hasSavedFocus) {
            val savedRowKey = focusState.focusedRowKey ?: when {
                focusState.focusedRowIndex == -1 && uiState.continueWatchingEnabled && uiState.continueWatchingItems.isNotEmpty() -> "continue_watching"
                focusState.focusedRowIndex >= 0 -> rowKeyByGlobalRowIndex.map[focusState.focusedRowIndex]
                else -> null
            }

            val resolvedRow = savedRowKey?.let { rowByKey.map[it] } ?: carouselRows.list.firstOrNull()
            if (resolvedRow != null) {
                val savedItemKey = focusState.focusedItemKeyByRow[resolvedRow.key]
                val resolvedIndex = if (savedItemKey != null) {
                    resolvedRow.items.list.indexOfFirst { it.key == savedItemKey }.coerceAtLeast(0)
                } else {
                    focusState.focusedItemIndex
                        .coerceAtLeast(0)
                        .coerceAtMost((resolvedRow.items.list.size - 1).coerceAtLeast(0))
                }

                focusHolder.activeRowKey = resolvedRow.key
                focusHolder.activeItemIndex = resolvedIndex
                activeRowKey.value = resolvedRow.key
                activeItemIndex.intValue = resolvedIndex
                focusedItemByRow[resolvedRow.key] = resolvedIndex
                pendingRowFocusKey.value = resolvedRow.key
                pendingRowFocusIndex.value = resolvedIndex
                pendingRowFocusNonce.intValue++
                restoredFromSavedState.value = true
                return@LaunchedEffect
            }
        }

        val hadActiveRow = focusHolder.activeRowKey != null
        val existingActive = focusHolder.activeRowKey?.let { rowByKey[it] }
        val firstRow = carouselRows.list.firstOrNull()

        val resolvedActive = when {
            existingActive != null -> existingActive
            hadActiveRow -> null // Wait for data to reappear
            else -> firstRow     // Initial state
        }

        if (resolvedActive != null) {
            val resolvedIndex = focusedItemByRow[resolvedActive.key]
                ?.coerceIn(0, (resolvedActive.items.size - 1).coerceAtLeast(0))
                ?: 0
            focusHolder.activeRowKey = resolvedActive.key
            focusHolder.activeItemIndex = resolvedIndex
            activeRowKey.value = resolvedActive.key
            activeItemIndex.intValue = resolvedIndex
            focusedItemByRow[resolvedActive.key] = resolvedIndex

            if (!focusState.hasSavedFocus && !hadActiveRow) {
                initialAutoSelectedKey = resolvedActive.key
                pendingRowFocusKey.value = resolvedActive.key
                pendingRowFocusIndex.value = resolvedIndex
                pendingRowFocusNonce.intValue++
            }
        }

        if (!restoredFromSavedState.value && carouselRows.list.isNotEmpty()) {
            restoredFromSavedState.value = true
        }
    }

    LaunchedEffect(focusState.verticalScrollIndex, focusState.verticalScrollOffset) {
        val targetIndex = focusState.verticalScrollIndex
        val targetOffset = focusState.verticalScrollOffset
        if (verticalRowListState.firstVisibleItemIndex == targetIndex &&
            verticalRowListState.firstVisibleItemScrollOffset == targetOffset
        ) {
            return@LaunchedEffect
        }
        if (targetIndex > 0 || targetOffset > 0) {
            verticalRowListState.scrollToItem(targetIndex, targetOffset)
        }
    }

    // These derive from each other inside the derivations instead of through remember keys, so
    // nothing here reads them during composition of this whole function. The focused row and item
    // change on every D-pad press, and reading them here used to recompose all of the home content.
    val activeRowState = remember(carouselRows, rowByKey) {
        derivedStateOf {
            val activeKey = activeRowKey.value
            if (activeKey == null) null
            else rowByKey[activeKey]
        }
    }
    val clampedActiveItemIndexState = remember(activeRowState) {
        derivedStateOf {
            activeRowState.value?.let { row ->
                activeItemIndex.intValue.coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
            } ?: 0
        }
    }
    val activeHeroItemKeyState = remember(activeRowState, clampedActiveItemIndexState) {
        derivedStateOf {
            val row = activeRowState.value ?: return@derivedStateOf null
            row.items.getOrNull(clampedActiveItemIndexState.value)?.key ?: row.items.firstOrNull()?.key
        }
    }

    // Detect rapid horizontal navigation (holding DPAD left/right).
    // Activates only when two successive item changes occur within the SAME row within 300ms
    // (evaluated in onRowItemFocused using the previous navigation timestamp before overwriting it).
    val rapidNavSettleTrigger = remember { mutableIntStateOf(0) }
    val onRapidHorizontalNavChangeLambda = remember {
        { rapid: Boolean ->
            if (rapid) {
                isRapidHorizontalNav.value = true
                rapidNavSettleTrigger.intValue += 1
            } else if (isRapidHorizontalNav.value) {
                isRapidHorizontalNav.value = false
            }
        }
    }
    // Written from the scope below the same way rememberUpdatedState would be, for the dispose save.
    val latestActiveRowHolder = remember { mutableStateOf<HeroCarouselRow?>(null) }

    IsolatedReadScope {
        val activeRow = activeRowState.value

        LaunchedEffect(activeRow?.key, activeRow?.items?.size) {
            val row = activeRow ?: return@LaunchedEffect
            val savedIdx = focusedItemByRow[row.key] ?: 0
            val clampedIndex = savedIdx.coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
            if (focusHolder.activeItemIndex != clampedIndex) {
                focusHolder.activeItemIndex = clampedIndex
                activeItemIndex.intValue = clampedIndex
            }
            focusedItemByRow[row.key] = clampedIndex
        }

        if (isRapidHorizontalNav.value) {
            LaunchedEffect(rapidNavSettleTrigger.intValue) {
                delay(heroFocusSettleDelayMs.longValue)
                isRapidHorizontalNav.value = false
            }
        }

        latestActiveRowHolder.value = activeRow
    }

    val latestCarouselRows by rememberUpdatedState(carouselRows)
    val latestVerticalRowListState by rememberUpdatedState(verticalRowListState)
    val latestRowIndexByKey = rememberUpdatedState(rowIndexByKey)
    val latestSavedScrollAnchors by rememberUpdatedState(focusState.catalogRowScrollAnchors)
    DisposableEffect(Unit) {
        onDispose {
            val row = latestActiveRowHolder.value
            val focusedRowKey = row?.key
            // Only save focus state if home screen actually had focus (focusedRowKey is not null)
            // This prevents saving invalid state like row -1 when sidebar was open
            if (focusedRowKey == null) {
                // Home screen didn't have focus, don't overwrite the saved state
                return@onDispose
            }
            
            val focusedRowIndex = focusedRowKey?.let { latestRowIndexByKey.value.map[it] } ?: -1
            val focusedItemIndex = activeItemIndex.intValue
            
            val focusedItemKeyByRow = latestCarouselRows
                .associate { rowState ->
                    val focusedIdx = focusedItemByRow[rowState.key] ?: 0
                    val itemKey = rowState.items.list.getOrNull(focusedIdx)?.key ?: ""
                    rowState.key to itemKey
                }

            val catalogRowScrollStates = latestCarouselRows
                .associate { rowState ->
                    val scrollIndex = rowListStates[rowState.key]?.firstVisibleItemIndex
                        ?: (focusedItemByRow[rowState.key] ?: 0)
                    rowState.key to scrollIndex
                }

            // A row not composed since the return has no state: keep the anchor it came back with.
            val liveRowKeys = latestCarouselRows.map { it.key }.toSet()
            val catalogRowScrollAnchors = latestSavedScrollAnchors.filterKeys { it in liveRowKeys } + latestCarouselRows
                .mapNotNull { rowState ->
                    val state = rowListStates[rowState.key] ?: return@mapNotNull null
                    // The card last measured there: an off-screen row is not re-measured when items land in front.
                    val anchorKey = (state.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == state.firstVisibleItemIndex }?.key as? String)
                        ?.takeIf { key -> rowState.items.list.any { it.key == key } }
                        ?: rowState.items.list.getOrNull(state.firstVisibleItemIndex)?.key
                        ?: return@mapNotNull null
                    rowState.key to anchorKey
                }
                .toMap()

            onSaveFocusState(
                latestVerticalRowListState.firstVisibleItemIndex,
                latestVerticalRowListState.firstVisibleItemScrollOffset,
                focusedRowKey,
                focusedItemKeyByRow,
                catalogRowScrollStates,
                catalogRowScrollAnchors,
                focusedRowIndex,
                focusedItemIndex
            )
        }
    }

    val portraitBaseWidth = uiState.posterCardWidthDp.dp
    val portraitBaseHeight = uiState.posterCardHeightDp.dp
    val portraitModernPosterScale = 1.08f
    val landscapeModernPosterScale = 1.34f
    val portraitCatalogCardWidth = portraitBaseWidth * 0.84f * portraitModernPosterScale
    val portraitCatalogCardHeight = portraitBaseHeight * 0.84f * portraitModernPosterScale
    val landscapeCatalogCardWidth = portraitBaseWidth * 1.24f * landscapeModernPosterScale
    val landscapeCatalogCardHeight = landscapeCatalogCardWidth / 1.77f
    // Poster style reuses the portrait catalog dimensions so its artwork matches the catalogs below it.
    val continueWatchingStyle = uiState.continueWatchingCardStyle
    val continueWatchingScale = 1.34f
    val continueWatchingCardWidth = when (continueWatchingStyle) {
        ContinueWatchingCardStyle.POSTER -> portraitCatalogCardWidth
        // Wide still scales with the poster width setting so it matches the rest of the row.
        ContinueWatchingCardStyle.WIDE -> portraitBaseWidth * 2.1f
        ContinueWatchingCardStyle.CARD -> portraitBaseWidth * 1.24f * continueWatchingScale
    }
    val continueWatchingCardHeight = when (continueWatchingStyle) {
        ContinueWatchingCardStyle.POSTER -> portraitCatalogCardHeight
        ContinueWatchingCardStyle.WIDE -> continueWatchingCardWidth * WIDE_CARD_HEIGHT_RATIO
        ContinueWatchingCardStyle.CARD -> continueWatchingCardWidth / 1.77f
    }

    val localConfiguration = LocalConfiguration.current
    val screenWidth = localConfiguration.screenWidthDp.dp
    val screenHeight = localConfiguration.screenHeightDp.dp

    val rootBackgroundColor = NuvioTheme.colors.Background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(rootBackgroundColor)
            }
    ) {
            val posterCardCornerRadius = remember(uiState.posterCardCornerRadiusDp) { uiState.posterCardCornerRadiusDp.dp }
            val rowHorizontalPadding = 52.dp

            val activeCarouselItemState = remember(carouselRows, rowByKey) {
                derivedStateOf {
                    val activeKey = activeRowKey.value
                    val row = if (activeKey == null) null
                    else rowByKey[activeKey]
                    
                    val index = activeItemIndex.intValue
                    val clampedIdx = row?.let {
                        index.coerceIn(0, (it.items.size - 1).coerceAtLeast(0))
                    } ?: 0
                    row?.items?.getOrNull(clampedIdx)
                }
            }

            val latestOnHeroFocus = rememberUpdatedState(onHeroFocus)
            LaunchedEffect(activeCarouselItemState) {
                snapshotFlow { activeCarouselItemState.value?.payload }
                    .collect { payload -> payload?.let { latestOnHeroFocus.value(it) } }
            }

            val liveHeroSceneState = remember(
                activeCarouselItemState,
                fullScreenBackdrop,
                heroMetaExtras,
                detailStatusFor
            ) {
                derivedStateOf {
                    val activeCarouselItem = activeCarouselItemState.value
                    val payload = activeCarouselItem?.payload
                    val extras = payload?.let { heroMetaExtras.value[it.heroExtrasKey] }
                    val resolvedHero = activeCarouselItem
                        ?.heroPreviewWithStatus(detailStatusFor(activeCarouselItem.payload.heroExtrasKey))
                        ?.withExtras(extras)

                    val activeRowKeyVal = activeRowKey.value
                    val activeRow = activeRowKeyVal?.let { rowByKey[it] }
                    val activeRowFallbackBackdrop = activeRow?.items?.list?.firstNotNullOfOrNull { item ->
                        item.heroPreview.backdrop?.takeIf { it.isNotBlank() }
                    }

                    val heroBackdrop = firstNonBlank(
                        resolvedHero?.backdrop,
                        resolvedHero?.imageUrl,
                        resolvedHero?.poster,
                        activeRowFallbackBackdrop
                    )

                    val coverOnly = payload is ModernPayload.CollectionFolder && resolvedHero?.backdrop.isNullOrBlank()
                    ModernHeroSceneState(
                        heroBackdrop = heroBackdrop,
                        heroBackdropIsCover = coverOnly,
                        // The row has not resolved an active item yet: hold the previous stable scene.
                        preview = resolvedHero,
                        enrichmentActive = activeCarouselItem == null,
                        fullScreenBackdrop = fullScreenBackdrop,
                        previewFinal = payload is ModernPayload.CollectionFolder
                    )
                }
            }

            val stableHeroRef = remember { arrayOfNulls<ModernHeroSceneState>(1) }
            val latestLiveHeroSceneState = rememberUpdatedState(liveHeroSceneState)

            val heroSceneStateLambda = remember {
                {
                    val currentLive = latestLiveHeroSceneState.value.value
                    val isScrolling = latestVerticalRowListState.isScrollInProgress
                    val isRapidNav = isRapidHorizontalNav.value
                    stableHeroRef[0] = nextStableHeroSceneState(
                        currentLive = currentLive,
                        stable = stableHeroRef[0],
                        isScrolling = isScrolling,
                        isRapidNav = isRapidNav
                    )
                    resolveHeroSceneState(
                        currentLive = currentLive,
                        stable = stableHeroRef[0],
                        isScrolling = isScrolling,
                        isRapidNav = isRapidNav
                    )
                }
            }

            val isFullScreenState = remember {
                derivedStateOf { latestLiveHeroSceneState.value.value.fullScreenBackdrop }
            }
            val isFullScreenLambda = remember {
                { isFullScreenState.value }
            }

            val localDensity = LocalDensity.current
            val rowsViewportHeightFraction = if (useLandscapePosters) 0.49f else 0.52f
            val rowsViewportHeight = remember(screenHeight, rowsViewportHeightFraction) { screenHeight * rowsViewportHeightFraction }
            val rowTitleLineHeight = MaterialTheme.typography.headlineMedium.lineHeight
            val rowTitleHeight = remember(rowTitleLineHeight, localDensity) {
                with(localDensity) {
                    runCatching { rowTitleLineHeight.toDp() }
                        .getOrDefault(NuvioTheme.spacing.xl)
                }
            }
            val heroBackdropHeight = remember(screenHeight, rowsViewportHeight, rowTitleHeight) { (screenHeight - rowsViewportHeight + rowTitleHeight + 14.dp).coerceAtMost(screenHeight) }
            val verticalRowBringIntoViewSpec = remember(localDensity, defaultBringIntoViewSpec) {
                val topInsetPx = with(localDensity) { MODERN_ROW_HEADER_FOCUS_INSET.toPx() }
                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                object : BringIntoViewSpec {
                    override val scrollAnimationSpec: AnimationSpec<Float> = defaultBringIntoViewSpec.scrollAnimationSpec
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                        val currentLeadingEdge = offset
                        if (abs(currentLeadingEdge - topInsetPx) < 1f) return 0f
                        val distance = currentLeadingEdge - topInsetPx
                        if (distance < 0f && !verticalRowListState.canScrollBackward) return 0f
                        return distance
                    }
                }
            }
            val contentFocusRequester = LocalContentFocusRequester.current
            val heroMediaWidthPx = remember(screenWidth, localDensity, fullScreenBackdrop) {
                with(localDensity) {
                    if (fullScreenBackdrop) screenWidth.roundToPx()
                    else (screenWidth * MODERN_HERO_MEDIA_WIDTH_FRACTION).roundToPx()
                }.coerceAtLeast(1)
            }
            val heroMediaHeightPx = remember(heroBackdropHeight, screenHeight, localDensity, fullScreenBackdrop) {
                with(localDensity) {
                    if (fullScreenBackdrop) screenHeight.roundToPx()
                    else heroBackdropHeight.roundToPx()
                }.coerceAtLeast(1)
            }

            val heroMediaModifier = remember(heroBackdropHeight, screenHeight, fullScreenBackdrop) {
                if (fullScreenBackdrop) {
                    Modifier.align(Alignment.TopStart).fillMaxWidth().height(screenHeight)
                } else {
                    Modifier.align(Alignment.TopEnd).offset(x = NuvioTheme.spacing.huge).fillMaxWidth(MODERN_HERO_MEDIA_WIDTH_FRACTION).height(heroBackdropHeight)
                }
            }

            ModernHeroSection(
                heroSceneState = heroSceneStateLambda,
                isFullScreen = isFullScreenLambda,
                heroMediaWidthPx = heroMediaWidthPx,
                heroMediaHeightPx = heroMediaHeightPx,
                modifier = heroMediaModifier
            )

            val heroMetadataModifier = remember(rowHorizontalPadding, rowsViewportHeight) {
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = rowHorizontalPadding, end = NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.none + rowsViewportHeight + NuvioTheme.spacing.lg)
                    .fillMaxWidth(MODERN_HERO_TEXT_WIDTH_FRACTION)
            }

            HeroTitleBlock(
                previewProvider = {
                    val state = heroSceneStateLambda()
                    if (isRapidHorizontalNav.value || state.enrichmentActive) null
                    else state.preview
                },
                portraitMode = !useLandscapePosters,
                descriptionAutoScrollEnabled = uiState.heroDescriptionAutoScrollEnabled,
                modifier = heroMetadataModifier
            )

            val latestOnFocusedRowKeyChanged by rememberUpdatedState(onFocusedRowKeyChanged)
            val onActiveRowKeyChangeLambda = remember {
                { key: String? ->
                    focusHolder.activeRowKey = key
                    activeRowKey.value = key
                    // saveFocusState only runs on dispose, which a system Home press never
                    // triggers, so report the focused row as it changes instead.
                    latestOnFocusedRowKeyChanged(key)
                }
            }
            val onActiveItemIndexChangeLambda = remember { { index: Int -> focusHolder.activeItemIndex = index; activeItemIndex.intValue = index } }
            val onLastHeroNavigationAtMsChangeLambda = remember { { ms: Long -> lastHeroNavigationAtMs.longValue = ms } }
            val onHeroFocusSettleDelayChangeLambda = remember { { delay: Long -> heroFocusSettleDelayMs.longValue = delay } }
            val onLastFocusedContinueWatchingIndexChangeLambda = remember { { index: Int -> lastFocusedContinueWatchingIndex.intValue = index } }
            val onFocusedCatalogSelectionChangeLambda = remember { { selection: FocusedCatalogSelection? -> focusedCatalogSelection.value = selection } }
            val onExpansionInteractionNonceChangeLambda = remember { { nonce: Int -> expansionInteractionNonce.intValue = nonce } }
            val onFastScrollingChangedLambda = remember { { scrolling: Boolean -> isFastScrolling.value = scrolling } }
            val onExpandedCatalogFocusKeyChangeLambda = remember { { key: String? -> expandedCatalogFocusKey.value = key } }
            val onBackdropInteractionLambda = remember { { expansionInteractionNonce.intValue++; Unit } }
            val onContinueWatchingOptionsLambda = remember { { item: ContinueWatchingItem -> optionsItem.value = item } }
            val onPendingRowFocusClearedLambda = remember {
                {
                    pendingRowFocusKey.value = null
                    pendingRowFocusIndex.value = null
                }
            }
            val onRowItemFocusedInternalLambda = remember(onRowItemFocusedPassedDown) {
                { rowKey: String, index: Int, isCw: Boolean ->
                    onRowItemFocusedPassedDown.value.invoke(rowKey, index, isCw)
                }
            }

            val stableOnRequestLazyCatalogLoad = remember(onRequestLazyCatalogLoad) {
                { catalogKey: String -> onRequestLazyCatalogLoad(catalogKey) }
            }
            val stableOnItemFocus = remember(onItemFocus) { { item: MetaPreview -> onItemFocus(item) } }
            val stableOnPreloadAdjacentItem = remember(onPreloadAdjacentItem) { { item: MetaPreview -> onPreloadAdjacentItem(item) } }

            ModernHomeRowsList(
                carouselRows = carouselRows,
                verticalRowListState = verticalRowListState,
                focusedItemByRow = stableFocusedItemByRow,
                rowListStates = stableRowListStates,
                loadMoreRequestedTotals = stableLoadMoreRequestedTotals,
                focusState = focusState,
                activeRowKey = activeRowKey,
                activeItemIndex = activeItemIndex,
                isFastScrolling = isFastScrolling,
                onFastScrollingChanged = onFastScrollingChangedLambda,
                contentFocusRequester = contentFocusRequester,
                rowsViewportHeight = rowsViewportHeight,
                catalogBottomPadding = NuvioTheme.spacing.none,
                verticalRowBringIntoViewSpec = verticalRowBringIntoViewSpec,
                onRowItemFocusedInternal = onRowItemFocusedInternalLambda,
                onNavigateToDetail = onNavigateToDetail,
                onNavigateToFolderDetail = onNavigateToFolderDetail,
                onLoadMoreCatalog = onLoadMoreCatalog,
                onContinueWatchingClick = onContinueWatchingClick,
                onContinueWatchingOptions = onContinueWatchingOptionsLambda,
                onRequestLazyCatalogLoad = stableOnRequestLazyCatalogLoad,
                onBackdropInteraction = onBackdropInteractionLambda,
                onItemFocus = stableOnItemFocus,
                onPreloadAdjacentItem = stableOnPreloadAdjacentItem,
                onExpandedCatalogFocusKeyChange = onExpandedCatalogFocusKeyChangeLambda,
                isCatalogItemWatched = isCatalogItemWatched,
                onCatalogItemLongPress = onCatalogItemLongPress,
                targetFocusStore = targetFocusStore,
                onRapidHorizontalNavChange = onRapidHorizontalNavChangeLambda,
                useLandscapePosters = useLandscapePosters,
                alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                showLabels = uiState.posterLabelsEnabled,
                posterCardCornerRadius = posterCardCornerRadius,
                effectiveExpandEnabled = effectiveExpandEnabled,
                expandedCatalogFocusKey = expandedCatalogFocusKey,
                portraitCatalogCardWidth = portraitCatalogCardWidth,
                portraitCatalogCardHeight = portraitCatalogCardHeight,
                landscapeCatalogCardWidth = landscapeCatalogCardWidth,
                landscapeCatalogCardHeight = landscapeCatalogCardHeight,
                continueWatchingCardWidth = continueWatchingCardWidth,
                continueWatchingCardHeight = continueWatchingCardHeight,
                blurUnwatchedEpisodes = uiState.blurUnwatchedEpisodes,
                useEpisodeThumbnails = uiState.useEpisodeThumbnailsInCw,
                continueWatchingCardStyle = continueWatchingStyle,
                continueWatchingCornerRadius = uiState.posterCardCornerRadiusDp.dp,
                pendingRowFocusKey = pendingRowFocusKey,
                pendingRowFocusIndex = pendingRowFocusIndex,
                pendingRowFocusNonce = pendingRowFocusNonce,
                onPendingRowFocusCleared = onPendingRowFocusClearedLambda,
                onActiveRowKeyChange = onActiveRowKeyChangeLambda,
                onActiveItemIndexChange = onActiveItemIndexChangeLambda,
                lastHeroNavigationAtMs = lastHeroNavigationAtMs,
                onLastHeroNavigationAtMsChange = onLastHeroNavigationAtMsChangeLambda,
                onHeroFocusSettleDelayChange = onHeroFocusSettleDelayChangeLambda,
                lastFocusedContinueWatchingIndex = lastFocusedContinueWatchingIndex,
                onLastFocusedContinueWatchingIndexChange = onLastFocusedContinueWatchingIndexChangeLambda,
                focusedCatalogSelection = focusedCatalogSelection,
                onFocusedCatalogSelectionChange = onFocusedCatalogSelectionChangeLambda,
                onExpansionInteractionNonceChange = onExpansionInteractionNonceChangeLambda,
                blockLeftOnFirstExpandedItem = blockLeftOnFirstExpandedItem,
                isVerticalRowsScrollingState = isVerticalRowsScrollingState,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .onFocusChanged { contentHasFocus.value = it.hasFocus }
            )
    }

    // Undo returns the card to its row; put the focus back on it.
    LaunchedEffect(carouselRows, removedCard.value) {
        val removed = removedCard.value ?: return@LaunchedEffect
        if (SystemClock.uptimeMillis() - removed.atMs > REMOVED_CARD_FOCUS_WINDOW_MS) {
            removedCard.value = null
            return@LaunchedEffect
        }
        val currentIndex = carouselRows.list.firstOrNull { it.key == removed.rowKey }
            ?.indexOfContinueWatching(removed.contentId) ?: -1
        if (currentIndex < 0) {
            removedCard.value = removed.copy(gone = true)
        } else if (removed.gone) {
            repeat(2) { withFrameNanos { } }
            pendingRowFocusKey.value = removed.rowKey
            pendingRowFocusIndex.value = currentIndex
            pendingRowFocusNonce.intValue++
            removedCard.value = null
        }
    }

    val selectedOptionsItem = optionsItem.value
    if (selectedOptionsItem != null) {
        ContinueWatchingOptionsDialog(
            item = selectedOptionsItem,
            onDismiss = { optionsItem.value = null },
            onRemove = {
                val contentId = selectedOptionsItem.contentId()
                val row = carouselRows.list.firstOrNull { it.indexOfContinueWatching(contentId) >= 0 }
                val index = row?.indexOfContinueWatching(contentId) ?: -1
                val neighbor = if (row != null && index < row.items.list.lastIndex) index + 1 else index - 1
                optionsItem.value = null
                backScrollScope.launch {
                    // A card takes the focus with it when it leaves, and the system then hands it to
                    // the row below. Step to the next card first.
                    if (row != null && neighbor >= 0) {
                        pendingRowFocusKey.value = row.key
                        pendingRowFocusIndex.value = neighbor
                        pendingRowFocusNonce.intValue++
                        repeat(3) { withFrameNanos { } }
                    }
                    if (row != null) removedCard.value = RemovedCard(contentId, row.key)
                    onRemoveContinueWatching(
                        contentId,
                        selectedOptionsItem.season(),
                        selectedOptionsItem.episode(),
                        selectedOptionsItem is ContinueWatchingItem.NextUp
                    )
                }
            },
            onDetails = {
                onNavigateToDetail(selectedOptionsItem.contentId(), selectedOptionsItem.contentType(), "")
                optionsItem.value = null
            },
            onStartFromBeginning = {
                onContinueWatchingStartFromBeginning(selectedOptionsItem)
                optionsItem.value = null
            },
            showPlayManually = showContinueWatchingManualPlayOption,
            onPlayManually = {
                onContinueWatchingPlayManually(selectedOptionsItem)
                optionsItem.value = null
            },
            onMarkWatched = {
                val targetIndex = if (uiState.continueWatchingItems.size <= 1) null
                else lastFocusedContinueWatchingIndex.intValue.coerceAtMost(uiState.continueWatchingItems.lastIndex)
                pendingRowFocusKey.value = if (targetIndex != null) "continue_watching" else null
                pendingRowFocusIndex.value = targetIndex
                pendingRowFocusNonce.intValue++
                onMarkContinueWatchingWatched(selectedOptionsItem)
                optionsItem.value = null
            }
        )
    }
}

/** Longer than the Undo notice, short enough that a new episode does not pull focus later. */
private const val REMOVED_CARD_FOCUS_WINDOW_MS = 10_000L

private data class RemovedCard(
    val contentId: String,
    val rowKey: String,
    val gone: Boolean = false,
    val atMs: Long = SystemClock.uptimeMillis()
)

private fun HeroCarouselRow.indexOfContinueWatching(contentId: String): Int = items.list.indexOfFirst {
    (it.payload as? ModernPayload.ContinueWatching)?.item?.contentId() == contentId
}

@Composable
private fun ModernHeroSection(
    heroSceneState: () -> ModernHeroSceneState,
    isFullScreen: () -> Boolean,
    heroMediaWidthPx: Int,
    heroMediaHeightPx: Int,
    modifier: Modifier
) {
    val highlighterEnabled = LocalRecompositionHighlighterEnabled.current
    val bgColor = NuvioTheme.colors.Background
    ModernHeroScene(
        state = heroSceneState,
        isFullScreen = isFullScreen,
        bgColor = bgColor,
        modifier = modifier.then(if (highlighterEnabled) Modifier.recompositionHighlighter() else Modifier),
        requestWidthPx = heroMediaWidthPx,
        requestHeightPx = heroMediaHeightPx
    )
}

/**
 * Runs [content] in its own recompose scope. Snapshot state read inside it recomposes only this
 * block when it changes, instead of the composable that calls it. ModernHomeContent is large, and
 * several of its effects key on focus state that changes on every D-pad press.
 */
@Composable
private fun IsolatedReadScope(content: @Composable () -> Unit) {
    content()
}
