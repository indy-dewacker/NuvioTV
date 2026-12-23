package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.screens.detail.AniListUnmarkConfirmationDialog
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.focusScale

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import android.util.Log
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.core.util.DetailReleaseStatus
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.ui.components.BookmarkStatusPicker
import com.nuvio.tv.ui.components.bookmarkMenuLabel
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalOnCardMenuOpened
import com.nuvio.tv.ui.components.LocalStartupLoadingState
import com.nuvio.tv.ui.components.LocalStartupSplashEnabled
import com.nuvio.tv.ui.components.shouldShowHomeStartupLoader
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.components.PosterCardStyle
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

private data class HomePosterMenuTarget(
    val item: MetaPreview,
    val addonBaseUrl: String
)

private const val HOME_STABLE_GATE_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit = { item ->
        onNavigateToDetail(
            when (item) {
                is ContinueWatchingItem.InProgress -> item.progress.contentId
                is ContinueWatchingItem.NextUp -> item.info.contentId
            },
            when (item) {
                is ContinueWatchingItem.InProgress -> item.progress.contentType
                is ContinueWatchingItem.NextUp -> item.info.contentType
            },
            ""
        )
    },
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit = onContinueWatchingClick,
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit = onContinueWatchingClick,
    onNavigateToCatalogSeeAll: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    onNavigateToAddonManager: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Home was the only major screen without a lifecycle observer, so nothing ever told it to
    // look at its catalogs again.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.beginShuffleHomeVisit()
                viewModel.refreshHomeCatalogsIfStale()
                viewModel.refreshContinueWatchingIfReleased()
                viewModel.refreshLibraryPremieresIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val modernPresentation by viewModel.modernHomePresentation.collectAsStateWithLifecycle()
    val initialCwResolved by viewModel.initialCwResolved.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()
    val effectiveAutoplayEnabled by viewModel.effectiveAutoplayEnabled.collectAsStateWithLifecycle(
        initialValue = false
    )
    val hasCatalogContent = uiState.catalogRows.any { it.items.isNotEmpty() }
    val hasCollectionContent = uiState.homeRows.any { it is HomeRow.CollectionRow }
    val hasHeroContent = uiState.heroItems.isNotEmpty()
    val modernPresentationReady =
        uiState.homeLayout != HomeLayout.MODERN ||
            modernPresentation.rows.list.isNotEmpty() ||
            (uiState.heroSectionEnabled && hasHeroContent && !hasCatalogContent && !hasCollectionContent)
    var showHomeContentWithAnimation by rememberSaveable { mutableStateOf(false) }
    var hasShownInitialHomeContent by rememberSaveable { mutableStateOf(false) }
    // Once we've shown stable home content, never go back to loading gate.
    var homeStableGateReleased by rememberSaveable { mutableStateOf(false) }
    // Track that catalog loading has started at least once (isLoading went true→false).
    var catalogLoadingStarted by rememberSaveable { mutableStateOf(false) }
    var posterMenuTarget by remember { mutableStateOf<HomePosterMenuTarget?>(null) }
    var bookmarkPickerTarget by remember { mutableStateOf<HomePosterMenuTarget?>(null) }

    LaunchedEffect(uiState.homeLayout) {
        if (uiState.homeLayout != HomeLayout.MODERN) {
            HeroBackdropState.update(null)
        }
    }

    // Notify ViewModel of locale changes after activity recreation
    LaunchedEffect(Unit) {
        viewModel.notifyLocaleChanged()
    }

    val movieWatchedStatus = uiState.movieWatchedStatus
    // Use a stable lambda whose identity NEVER changes. The lambda captures
    // movieWatchedStatus via rememberUpdatedState so it always reads the latest
    // value without forcing downstream recomposition from lambda identity change.
    val latestMovieWatchedStatus = androidx.compose.runtime.rememberUpdatedState(movieWatchedStatus)
    val isCatalogItemWatched: (MetaPreview) -> Boolean = remember {
        { item: MetaPreview -> latestMovieWatchedStatus.value[homeItemStatusKey(item.id, item.apiType)] == true }
    }
    val onCatalogItemLongPress: (MetaPreview, String) -> Unit = remember {
        { item, addonBaseUrl ->
            posterMenuTarget = HomePosterMenuTarget(item, addonBaseUrl)
            viewModel.onCardMenuUsed()
        }
    }

    val onNavigateToDetailStable = remember(onNavigateToDetail, viewModel) {
        { itemId: String, itemType: String, addonBaseUrl: String ->
            onNavigateToDetail(itemId, itemType, addonBaseUrl)
        }
    }
    val latestContinueWatchingClickAction = androidx.compose.runtime.rememberUpdatedState(uiState.continueWatchingClickAction)
    val onContinueWatchingClickStable = remember(onContinueWatchingClick, onNavigateToDetail) {
        { item: ContinueWatchingItem ->
            if (latestContinueWatchingClickAction.value.opensDetails(item)) {
                when (item) {
                    is ContinueWatchingItem.InProgress -> onNavigateToDetail(item.progress.contentId, item.progress.contentType, "")
                    is ContinueWatchingItem.NextUp -> onNavigateToDetail(item.info.contentId, item.info.contentType, "")
                }
            } else {
                onContinueWatchingClick(item)
            }
        }
    }
    val onContinueWatchingStartFromBeginningStable = remember(onContinueWatchingStartFromBeginning) { onContinueWatchingStartFromBeginning }
    val onContinueWatchingPlayManuallyStable = remember(onContinueWatchingPlayManually) { onContinueWatchingPlayManually }
    val onNavigateToCatalogSeeAllStable = remember(onNavigateToCatalogSeeAll) { onNavigateToCatalogSeeAll }
    val onNavigateToFolderDetailStable = remember(onNavigateToFolderDetail) { onNavigateToFolderDetail }
    val onRemoveContinueWatchingStable = remember(viewModel) {
        { contentId: String, season: Int?, episode: Int?, isNextUp: Boolean ->
            viewModel.onEvent(HomeEvent.OnRemoveContinueWatching(contentId, season, episode, isNextUp))
        }
    }

    LaunchedEffect(
        uiState.isLoading,
        hasCatalogContent,
        hasCollectionContent,
        hasHeroContent,
        initialCwResolved,
        modernPresentationReady
    ) {
        // Track that addons are known (even if isLoading flipped too fast to catch).
        if (uiState.installedAddonsCount > 0) {
            catalogLoadingStarted = true
        }
        // Wait until catalog loading has completed with content AND the CW
        // pipeline has completed its first emission.
        if (!homeStableGateReleased &&
            catalogLoadingStarted &&
            !uiState.isLoading &&
            initialCwResolved &&
            modernPresentationReady &&
            // When addons are installed, require at least one catalog row.
            (hasCatalogContent || uiState.installedAddonsCount == 0)
        ) {
            Log.d("HomeGate", "RELEASE: catalogs=$hasCatalogContent cwResolved=$initialCwResolved cwItems=${uiState.continueWatchingItems.size} addons=${uiState.installedAddonsCount}")
            homeStableGateReleased = true
        }
    }

    LaunchedEffect(Unit) {
        // Safety timeout — if catalogs and CW haven't loaded within this
        // window, show whatever is available.  Covers edge cases like
        // clean cache (addons loading from remote sync) and users with
        // no addons at all.
        delay(HOME_STABLE_GATE_TIMEOUT_MS)
        if (!homeStableGateReleased) {
            Log.d("HomeGate", "RELEASE timeout: isLoading=${uiState.isLoading} cwResolved=$initialCwResolved catalogs=$hasCatalogContent cwItems=${uiState.continueWatchingItems.size}")
            homeStableGateReleased = true
        }
    }

    val posterCardStyle = remember(
        uiState.posterCardWidthDp,
        uiState.posterCardCornerRadiusDp
    ) {
        val computedHeightDp = (uiState.posterCardWidthDp * 1.5f).roundToInt()
        PosterCardStyle(
            width = uiState.posterCardWidthDp.dp,
            height = computedHeightDp.dp,
            cornerRadius = uiState.posterCardCornerRadiusDp.dp,
            focusedBorderWidth = PosterCardDefaults.Style.focusedBorderWidth,
            focusedScale = PosterCardDefaults.Style.focusedScale
        )
    }

    val noAddonsError = stringResource(R.string.home_empty_no_sources_title)
    val noCatalogAddonsError = stringResource(R.string.home_error_no_catalog_addons)
    val hasAnyContent = uiState.catalogRows.isNotEmpty() ||
        (uiState.continueWatchingEnabled && uiState.continueWatchingItems.isNotEmpty()) ||
        uiState.heroItems.isNotEmpty() ||
        hasCollectionContent
    val showStartupLoader = when {
        !uiState.layoutPreferencesReady -> true
        uiState.isLoading && !hasAnyContent -> true
        uiState.error == noAddonsError && uiState.catalogRows.isEmpty() -> !homeStableGateReleased
        uiState.error == noCatalogAddonsError && uiState.catalogRows.isEmpty() && !hasCollectionContent && !hasHeroContent -> !homeStableGateReleased
        uiState.error != null && uiState.catalogRows.isEmpty() -> false
        !uiState.isLoading && !hasAnyContent -> !homeStableGateReleased
        else -> !homeStableGateReleased || !modernPresentationReady || !showHomeContentWithAnimation
    }

    // Reports the home screen as fully drawn once it leaves the loading state so startup timing is measurable and post-launch work can be deferred.
    ReportDrawnWhen { !showStartupLoader }

    val startupLoadingState = LocalStartupLoadingState.current
    val showHomeLoader = shouldShowHomeStartupLoader(
        loading = showStartupLoader,
        sharedSplashEnabled = LocalStartupSplashEnabled.current,
        startupComplete = startupLoadingState?.complete != false
    )
    LaunchedEffect(showStartupLoader, startupLoadingState) {
        if (!showStartupLoader) {
            startupLoadingState?.complete = true
        }
    }

    // Starts as not due, so the hint never flashes while the preference still loads.
    val longPressHintDue by remember(viewModel) { viewModel.longPressHintDue() }
        .collectAsStateWithLifecycle(initialValue = false)
    val showLongPressHint = longPressHintDue && !showStartupLoader && showHomeContentWithAnimation && hasAnyContent

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            !uiState.layoutPreferencesReady -> {
                Unit
            }

            uiState.isLoading && !hasAnyContent -> {
                Unit
            }

            uiState.error == noAddonsError && uiState.catalogRows.isEmpty() -> {
                if (!homeStableGateReleased) {
                    Unit
                } else {
                    HomeEmptyState(
                        message = stringResource(R.string.home_no_addons),
                        actionLabel = stringResource(R.string.home_action_add_addon),
                        onAction = onNavigateToAddonManager
                    )
                }
            }

            uiState.error == noCatalogAddonsError && uiState.catalogRows.isEmpty() && !hasCollectionContent && !hasHeroContent -> {
                if (!homeStableGateReleased) {
                    Unit
                } else {
                    HomeEmptyState(
                        message = stringResource(R.string.home_no_catalog_addons),
                        actionLabel = stringResource(R.string.home_action_add_addon),
                        onAction = onNavigateToAddonManager
                    )
                }
            }

            uiState.error != null && uiState.catalogRows.isEmpty() -> {
                ErrorState(
                    message = uiState.error ?: stringResource(R.string.error_generic),
                    onRetry = { viewModel.onEvent(HomeEvent.OnRetry) },
                    requestFocus = true
                )
            }

            !uiState.isLoading && !hasAnyContent -> {
                // Don't show "no catalogs" until the stable gate has released —
                // addons may still be loading from remote after a cache clear.
                if (!homeStableGateReleased) {
                    Unit
                } else {
                    HomeEmptyState(
                        message = stringResource(R.string.home_nothing_to_show),
                        actionLabel = stringResource(R.string.action_retry),
                        onAction = { viewModel.onEvent(HomeEvent.OnRetry) }
                    )
                }
            }

            else -> {
                // On first launch, wait for stable content before revealing home.
                // Once released, never go back to loading (homeStableGateReleased is rememberSaveable).
                if (!homeStableGateReleased) {
                    Unit
                } else if (!modernPresentationReady) {
                    Unit
                } else {
                    // Flip showHomeContentWithAnimation on the next frame so
                    // AnimatedVisibility can run its enter transition.
                    LaunchedEffect(Unit) {
                        if (!showHomeContentWithAnimation) {
                            kotlinx.coroutines.yield()
                            showHomeContentWithAnimation = true
                        }
                    }
                    LaunchedEffect(showHomeContentWithAnimation) {
                        if (showHomeContentWithAnimation) {
                            hasShownInitialHomeContent = true
                        }
                    }
                    // Keep loading visible during the single-frame gap before animation starts.
                    if (!showHomeContentWithAnimation) {
                        Unit
                    }
                    AnimatedVisibility(
                        visible = showHomeContentWithAnimation,
                        enter = if (hasShownInitialHomeContent) {
                            EnterTransition.None
                        } else {
                            fadeIn(animationSpec = tween(320)) +
                                slideInVertically(
                                    initialOffsetY = { it / 24 },
                                    animationSpec = tween(320)
                                )
                        }
                    ) {
                        val onCardMenuOpened = remember(viewModel) { { viewModel.onCardMenuUsed() } }
                        CompositionLocalProvider(LocalOnCardMenuOpened provides onCardMenuOpened) {
                            when (uiState.homeLayout) {
                                HomeLayout.CLASSIC -> ClassicHomeRoute(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    posterCardStyle = posterCardStyle,
                                    onNavigateToDetail = onNavigateToDetailStable,
                                    onContinueWatchingClick = onContinueWatchingClickStable,
                                    onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginningStable,
                                    onContinueWatchingPlayManually = onContinueWatchingPlayManuallyStable,
                                    showContinueWatchingManualPlayOption = effectiveAutoplayEnabled,
                                    onNavigateToCatalogSeeAll = onNavigateToCatalogSeeAllStable,
                                    onNavigateToFolderDetail = onNavigateToFolderDetailStable,
                                    isCatalogItemWatched = isCatalogItemWatched,
                                    onCatalogItemLongPress = onCatalogItemLongPress
                                )

                                HomeLayout.GRID -> GridHomeRoute(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    posterCardStyle = posterCardStyle,
                                    onNavigateToDetail = onNavigateToDetailStable,
                                    onContinueWatchingClick = onContinueWatchingClickStable,
                                    onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginningStable,
                                    onContinueWatchingPlayManually = onContinueWatchingPlayManuallyStable,
                                    showContinueWatchingManualPlayOption = effectiveAutoplayEnabled,
                                    onNavigateToCatalogSeeAll = onNavigateToCatalogSeeAllStable,
                                    onNavigateToFolderDetail = onNavigateToFolderDetailStable,
                                    isCatalogItemWatched = isCatalogItemWatched,
                                    onCatalogItemLongPress = onCatalogItemLongPress
                                )

                                HomeLayout.MODERN -> ModernHomeRoute(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onNavigateToDetail = onNavigateToDetailStable,
                                    onContinueWatchingClick = onContinueWatchingClickStable,
                                    onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginningStable,
                                    onContinueWatchingPlayManually = onContinueWatchingPlayManuallyStable,
                                    showContinueWatchingManualPlayOption = effectiveAutoplayEnabled,
                                    onNavigateToFolderDetail = onNavigateToFolderDetailStable,
                                    isCatalogItemWatched = isCatalogItemWatched,
                                    onCatalogItemLongPress = onCatalogItemLongPress
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showHomeLoader) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator()
            }
        }

        if (showLongPressHint) {
            LongPressHint(
                onShown = viewModel::onLongPressHintShown,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = NuvioTheme.spacing.xxl)
            )
        }
    }

    val removedCard by viewModel.removedFromContinueWatching.collectAsStateWithLifecycle()
    removedCard?.let { removed ->
        RemovedFromContinueWatchingNotice(
            removed = removed,
            onUndo = viewModel::undoContinueWatchingRemoval,
            onDismiss = viewModel::dismissContinueWatchingUndo
        )
    }

    val aniListUnmark by viewModel.aniListUnmarkConfirmation.collectAsStateWithLifecycle()
    aniListUnmark?.let { request ->
        AniListUnmarkConfirmationDialog(
            request = request,
            onConfirm = viewModel::confirmAniListUnmark,
            onDismiss = viewModel::cancelAniListUnmark
        )
    }

    val selectedPoster = posterMenuTarget ?: bookmarkPickerTarget
    if (selectedPoster != null) {
        val item = selectedPoster.item
        // One collection for the menu and the picker it opens, so the picker never starts empty.
        key(item.id) {
            val bookmark by remember { viewModel.bookmarkState(item.id) }
                .collectAsStateWithLifecycle(initialValue = null)
            val bookmarkOffered = rememberBookmarkOffered { viewModel.bookmarkOffered(item.id) }
            val statusKey = homeItemStatusKey(item.id, item.apiType)
            HomePosterDialogs(
                title = item.name,
                bookmarkState = bookmark,
                bookmarkOffered = bookmarkOffered,
                menuOpen = posterMenuTarget != null,
                isWatched = movieWatchedStatus[statusKey] == true,
                isWatchedPending = statusKey in uiState.movieWatchedPending,
                onMenuDismiss = { posterMenuTarget = null },
                onDetails = {
                    onNavigateToDetail(item.id, item.apiType, selectedPoster.addonBaseUrl)
                    posterMenuTarget = null
                },
                onBookmark = {
                    bookmarkPickerTarget = selectedPoster
                    posterMenuTarget = null
                },
                onToggleWatched = {
                    if (isSeriesLikeType(item.apiType)) {
                        viewModel.togglePosterSeriesWatched(item)
                    } else {
                        viewModel.togglePosterMovieWatched(item)
                    }
                    posterMenuTarget = null
                },
                onPick = { viewModel.setBookmarkStatus(item, it) },
                onRemove = { viewModel.removeBookmark(item.id) },
                onPickerDismiss = { bookmarkPickerTarget = null }
            )
        }
    }
}

/** True until [offered] says otherwise: the watched button must not show for a moment on a title with a bookmark. */
@Composable
internal fun rememberBookmarkOffered(offered: () -> Flow<Boolean>): Boolean {
    val isOffered by remember { offered() }.collectAsStateWithLifecycle(initialValue = true)
    return isOffered
}

/** The long-press menu of a Home poster and the status picker its bookmark button hands over to. */
@Composable
internal fun HomePosterDialogs(
    title: String,
    bookmarkState: BookmarkState?,
    bookmarkOffered: Boolean,
    menuOpen: Boolean,
    isWatched: Boolean,
    isWatchedPending: Boolean,
    onMenuDismiss: () -> Unit,
    onDetails: () -> Unit,
    onBookmark: () -> Unit,
    onToggleWatched: () -> Unit,
    onPick: (CardListStatus) -> Unit,
    onRemove: () -> Unit,
    onPickerDismiss: () -> Unit
) {
    if (menuOpen) {
        HomePosterMenuDialog(
            title = title,
            bookmarkState = bookmarkState,
            bookmarkOffered = bookmarkOffered,
            isWatched = isWatched,
            isWatchedPending = isWatchedPending,
            onDismiss = onMenuDismiss,
            onDetails = onDetails,
            onBookmark = onBookmark,
            onToggleWatched = onToggleWatched
        )
    } else if (bookmarkState != null) {
        BookmarkStatusPicker(
            title = title,
            state = bookmarkState,
            onPick = onPick,
            onRemove = onRemove,
            onDismiss = onPickerDismiss
        )
    }
}

/** Read when a hero shows a title, so a prefetch result recomposes only the hero. */
@Composable
private fun rememberDetailStatusFor(viewModel: HomeViewModel): (String) -> DetailReleaseStatus? {
    val statuses = viewModel.detailStatuses.collectAsStateWithLifecycle()
    return remember(statuses) { { id: String -> statuses.value[id] } }
}

@Composable
private fun ClassicHomeRoute(
    viewModel: HomeViewModel,
    uiState: HomeUiState,
    posterCardStyle: PosterCardStyle,
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit,
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit,
    showContinueWatchingManualPlayOption: Boolean,
    onNavigateToCatalogSeeAll: (String, String, String) -> Unit,
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onCatalogItemLongPress: (MetaPreview, String) -> Unit
) {
    val focusState by viewModel.focusState.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()
    ClassicHomeContent(
        detailStatusFor = rememberDetailStatusFor(viewModel),
        uiState = uiState,
        posterCardStyle = posterCardStyle,
        focusState = focusState,
        scrollToTopTrigger = scrollToTopTrigger,
        onNavigateToDetail = onNavigateToDetail,
        onContinueWatchingClick = onContinueWatchingClick,
        onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginning,
        onContinueWatchingPlayManually = onContinueWatchingPlayManually,
        showContinueWatchingManualPlayOption = showContinueWatchingManualPlayOption,
        onNavigateToCatalogSeeAll = onNavigateToCatalogSeeAll,
        onNavigateToFolderDetail = onNavigateToFolderDetail,
        onMarkContinueWatchingWatched = remember(viewModel) {
            { item -> viewModel.onEvent(HomeEvent.OnMarkContinueWatchingWatched(item)) }
        },
        onRemoveContinueWatching = { contentId, season, episode, isNextUp ->
            viewModel.onEvent(HomeEvent.OnRemoveContinueWatching(contentId, season, episode, isNextUp))
        },
        isCatalogItemWatched = isCatalogItemWatched,
        onCatalogItemLongPress = onCatalogItemLongPress,
        onItemFocus = { item ->
            viewModel.onItemFocus(item)
        },
        onSaveFocusState = { vi, vo, rk, ikm, m, ma, ri, ii ->
            viewModel.saveFocusState(vi, vo, rk, ikm, m, ma, ri, ii)
            // Authoritative: this is the row that actually held focus when Home went away.
            viewModel.setLiveFocusedRowKey(rk)
        },
        onFocusedRowKeyChanged = remember(viewModel) {
            { key: String? -> viewModel.setLiveFocusedRowKey(key) }
        },
        onRequestLazyCatalogLoad = remember(viewModel) {
            { catalogKey: String -> viewModel.requestLazyCatalogLoad(catalogKey) }
        }
    )
}

@Composable
private fun GridHomeRoute(
    viewModel: HomeViewModel,
    uiState: HomeUiState,
    posterCardStyle: PosterCardStyle,
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit,
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit,
    showContinueWatchingManualPlayOption: Boolean,
    onNavigateToCatalogSeeAll: (String, String, String) -> Unit,
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onCatalogItemLongPress: (MetaPreview, String) -> Unit
) {
    val gridFocusState by viewModel.gridFocusState.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()
    GridHomeContent(
        detailStatusFor = rememberDetailStatusFor(viewModel),
        onFocusedRowKeyChanged = remember(viewModel) {
            { key: String? -> viewModel.setLiveFocusedRowKey(key) }
        },
        uiState = uiState,
        posterCardStyle = posterCardStyle,
        gridFocusState = gridFocusState,
        scrollToTopTrigger = scrollToTopTrigger,
        onNavigateToDetail = onNavigateToDetail,
        onContinueWatchingClick = onContinueWatchingClick,
        onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginning,
        onContinueWatchingPlayManually = onContinueWatchingPlayManually,
        showContinueWatchingManualPlayOption = showContinueWatchingManualPlayOption,
        onNavigateToCatalogSeeAll = onNavigateToCatalogSeeAll,
        onNavigateToFolderDetail = onNavigateToFolderDetail,
        onMarkContinueWatchingWatched = remember(viewModel) {
            { item -> viewModel.onEvent(HomeEvent.OnMarkContinueWatchingWatched(item)) }
        },
        onRemoveContinueWatching = remember(viewModel) {
            { contentId, season, episode, isNextUp ->
                viewModel.onEvent(HomeEvent.OnRemoveContinueWatching(contentId, season, episode, isNextUp))
            }
        },
        isCatalogItemWatched = isCatalogItemWatched,
        onCatalogItemLongPress = onCatalogItemLongPress,
        onItemFocus = remember(viewModel) {
            { item ->
                viewModel.onItemFocus(item)
            }
        },
        onSaveGridFocusState = remember(viewModel) {
            { vi, vo, key ->
                viewModel.saveGridFocusState(vi, vo, focusedItemKey = key)
            }
        }
    )
}

@Composable
private fun ModernHomeRoute(
    viewModel: HomeViewModel,
    uiState: HomeUiState,
    onNavigateToDetail: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingStartFromBeginning: (ContinueWatchingItem) -> Unit,
    onContinueWatchingPlayManually: (ContinueWatchingItem) -> Unit,
    showContinueWatchingManualPlayOption: Boolean,
    onNavigateToFolderDetail: (String, String) -> Unit = { _, _ -> },
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onCatalogItemLongPress: (MetaPreview, String) -> Unit
) {
    val focusState by viewModel.focusState.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()
    val modernPresentation by viewModel.modernHomePresentation.collectAsStateWithLifecycle()
    val loadMoreCatalog = remember(viewModel) {
        { catalogId: String, addonId: String, type: String ->
            viewModel.onEvent(HomeEvent.OnLoadMoreCatalog(catalogId, addonId, type))
        }
    }
    val removeContinueWatching = remember(viewModel) {
        { contentId: String, season: Int?, episode: Int?, isNextUp: Boolean ->
            viewModel.onEvent(HomeEvent.OnRemoveContinueWatching(contentId, season, episode, isNextUp))
        }
    }
    val saveModernFocusState = remember(viewModel) {
        { vi: Int, vo: Int, rk: String?, ikm: Map<String, String>, m: Map<String, Int>, ma: Map<String, String>, ri: Int, ii: Int ->
            viewModel.saveFocusState(vi, vo, rk, ikm, m, ma, ri, ii)
            // Authoritative: this is the row that actually held focus when Home went away.
            viewModel.setLiveFocusedRowKey(rk)
        }
    }
    val preloadAdjacentItem = remember(viewModel) {
        { item: MetaPreview ->
            viewModel.preloadAdjacentItem(item)
        }
    }
    ModernHomeContent(
        detailStatusFor = rememberDetailStatusFor(viewModel),
        uiState = uiState,
        modernPresentation = modernPresentation,
        focusState = focusState,
        scrollToTopTrigger = scrollToTopTrigger,
        onNavigateToDetail = onNavigateToDetail,
        onContinueWatchingClick = onContinueWatchingClick,
        onContinueWatchingStartFromBeginning = onContinueWatchingStartFromBeginning,
        onContinueWatchingPlayManually = onContinueWatchingPlayManually,
        showContinueWatchingManualPlayOption = showContinueWatchingManualPlayOption,
        onLoadMoreCatalog = loadMoreCatalog,
        onMarkContinueWatchingWatched = remember(viewModel) {
            { item -> viewModel.onEvent(HomeEvent.OnMarkContinueWatchingWatched(item)) }
        },
        onRemoveContinueWatching = removeContinueWatching,
        isCatalogItemWatched = isCatalogItemWatched,
        onCatalogItemLongPress = onCatalogItemLongPress,
        onNavigateToFolderDetail = onNavigateToFolderDetail,
        onItemFocus = remember(viewModel) {
            { item -> viewModel.onItemFocus(item) }
        },
        onPreloadAdjacentItem = preloadAdjacentItem,
        heroMetaExtras = viewModel.heroMetaExtras.collectAsStateWithLifecycle(),
        onHeroFocus = remember(viewModel) { { payload: ModernPayload -> viewModel.onHeroFocus(payload) } },
        onSaveFocusState = saveModernFocusState,
        onFocusedRowKeyChanged = remember(viewModel) {
            { key: String? -> viewModel.setLiveFocusedRowKey(key) }
        },
        onRequestLazyCatalogLoad = remember(viewModel) {
            { catalogKey: String -> viewModel.requestLazyCatalogLoad(catalogKey) }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun HomePosterMenuDialog(
    title: String,
    bookmarkState: BookmarkState?,
    bookmarkOffered: Boolean,
    isWatched: Boolean,
    isWatchedPending: Boolean,
    onDismiss: () -> Unit,
    onDetails: () -> Unit,
    onBookmark: () -> Unit,
    onToggleWatched: () -> Unit
) {
    val primaryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        primaryFocusRequester.requestFocus()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = title
    ) {
        Button(
            onClick = onDetails,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(primaryFocusRequester),
            scale = ButtonDefaults.scale(focusedScale = focusScale()),
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary
            )
        ) {
            Text(stringResource(R.string.cw_action_go_to_details))
        }

        bookmarkMenuLabel(bookmarkState)?.let { label ->
            Button(
                onClick = onBookmark,
                modifier = Modifier.fillMaxWidth(),
                scale = ButtonDefaults.scale(focusedScale = focusScale()),
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Text(stringResource(label))
            }
        }

        // The bookmark is the only whole-title control of a title that has one (ADR-20261222-1729).
        if (!bookmarkOffered) {
            Button(
                onClick = onToggleWatched,
                enabled = !isWatchedPending,
                modifier = Modifier.fillMaxWidth(),
                scale = ButtonDefaults.scale(focusedScale = focusScale()),
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Text(
                    if (isWatched) {
                        stringResource(R.string.hero_mark_unwatched)
                    } else {
                        stringResource(R.string.hero_mark_watched)
                    }
                )
            }
        }
    }
}

