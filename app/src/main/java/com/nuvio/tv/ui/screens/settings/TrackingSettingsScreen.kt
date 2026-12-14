@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

@Composable
fun TrackingSettingsScreen(
    onBackPress: () -> Unit
) {
    val initialFocusRequester = remember { FocusRequester() }

    BackHandler { onBackPress() }

    LaunchedEffect(Unit) {
        delay(160L)
        runCatching { initialFocusRequester.requestFocus() }
    }

    SettingsStandaloneScaffold(
        title = stringResource(R.string.settings_tracking_title),
        subtitle = stringResource(R.string.settings_tracking_description),
        classicContainer = false
    ) {
        TrackingSettingsContent(initialFocusRequester = initialFocusRequester)
    }
}

@Composable
fun TrackingSettingsContent(
    traktViewModel: TraktViewModel = hiltViewModel(),
    mdbListViewModel: MdbListTrackerViewModel = hiltViewModel(),
    aniListViewModel: AniListSettingsViewModel = hiltViewModel(),
    trackingViewModel: TrackingSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val traktState by traktViewModel.uiState.collectAsStateWithLifecycle()
    val mdbListState by mdbListViewModel.uiState.collectAsStateWithLifecycle()
    val mdbListLibraryLists by mdbListViewModel.libraryLists.collectAsStateWithLifecycle()
    val trackingState by trackingViewModel.uiState.collectAsStateWithLifecycle()
    val aniListState by aniListViewModel.uiState.collectAsStateWithLifecycle()
    val ownTraktFocusRequester = remember { FocusRequester() }
    val traktFocusRequester = initialFocusRequester ?: ownTraktFocusRequester
    val mdbListFocusRequester = remember { FocusRequester() }
    val aniListFocusRequester = remember { FocusRequester() }
    val ratingsFocusRequester = remember { FocusRequester() }

    var activeProvider by remember { mutableStateOf<TrackingProviderId?>(null) }
    var dismissOnConnected by remember { mutableStateOf<TrackingProviderId?>(null) }
    var disconnectProvider by remember { mutableStateOf<TrackingProviderId?>(null) }
    var restoreFocusTarget by remember { mutableStateOf<TrackingFocusTarget?>(null) }
    var showRatingSourceDialog by remember { mutableStateOf(false) }
    var showMdbListLibraryListsDialog by remember { mutableStateOf(false) }

    // The connect page listens only while its QR dialog is open, so leaving the screen stops it.
    StopAniListConnectOnLeave(onLeave = aniListViewModel::closeConnect)

    val hasOverlay = activeProvider != null ||
        disconnectProvider != null ||
        aniListState.connect != null ||
        showRatingSourceDialog ||
        showMdbListLibraryListsDialog

    LaunchedEffect(
        activeProvider,
        dismissOnConnected,
        traktState.mode,
        mdbListState.isConnected
    ) {
        val connected = when (dismissOnConnected) {
            TrackingProviderId.TRAKT -> traktState.mode == TraktConnectionMode.CONNECTED
            TrackingProviderId.MDBLIST -> mdbListState.isConnected
            // AniList has no account dialog on this screen yet, so it is never the active provider.
            TrackingProviderId.ANILIST -> false
            else -> false
        }
        if (activeProvider == dismissOnConnected && connected) {
            activeProvider = null
            dismissOnConnected = null
        }
    }

    LaunchedEffect(hasOverlay, restoreFocusTarget) {
        val target = restoreFocusTarget ?: return@LaunchedEffect
        if (hasOverlay) return@LaunchedEffect
        delay(120L)
        runCatching {
            when (target) {
                TrackingFocusTarget.TRAKT -> traktFocusRequester.requestFocus()
                TrackingFocusTarget.MDBLIST -> mdbListFocusRequester.requestFocus()
                TrackingFocusTarget.ANILIST -> aniListFocusRequester.requestFocus()
                TrackingFocusTarget.RATINGS -> ratingsFocusRequester.requestFocus()
            }
        }
        restoreFocusTarget = null
    }

    val openProvider: (TrackingProviderId) -> Unit = openProvider@{ provider ->
        restoreFocusTarget = when (provider) {
            TrackingProviderId.TRAKT -> TrackingFocusTarget.TRAKT
            TrackingProviderId.MDBLIST -> TrackingFocusTarget.MDBLIST
            TrackingProviderId.ANILIST -> {
                restoreFocusTarget = TrackingFocusTarget.ANILIST
                activeProvider = null
                when (aniListEntryAction(aniListState.authState)) {
                    AniListEntryAction.CONFIRM_DISCONNECT -> disconnectProvider = provider
                    AniListEntryAction.START_CONNECT -> {
                        disconnectProvider = null
                        aniListViewModel.startConnect()
                    }
                }
                return@openProvider
            }
            else -> return@openProvider
        }
        activeProvider = provider
        disconnectProvider = null
        when (provider) {
            TrackingProviderId.TRAKT -> {
                if (traktState.mode == TraktConnectionMode.CONNECTED) {
                    dismissOnConnected = null
                } else {
                    dismissOnConnected = provider
                    if (traktState.mode == TraktConnectionMode.DISCONNECTED && !traktState.isLoading) {
                        traktViewModel.onConnectClick()
                    }
                }
            }
            TrackingProviderId.MDBLIST -> {
                if (mdbListState.isConnected) {
                    dismissOnConnected = null
                    mdbListViewModel.onAccountOpened()
                } else {
                    dismissOnConnected = provider
                    mdbListViewModel.onConnect()
                }
            }
            else -> Unit
        }
    }

    TrackingSettingsOverview(
        traktState = traktState,
        mdbListState = mdbListState,
        trackingState = trackingState,
        traktFocusRequester = traktFocusRequester,
        mdbListFocusRequester = mdbListFocusRequester,
        onTraktClick = { openProvider(TrackingProviderId.TRAKT) },
        onMdbListClick = { openProvider(TrackingProviderId.MDBLIST) },
        aniListState = aniListState,
        aniListFocusRequester = aniListFocusRequester,
        onAniListClick = { openProvider(TrackingProviderId.ANILIST) },
        onAniListUseForAnimeChanged = aniListViewModel::setUseForAnime,
        mdbListLibraryLists = mdbListLibraryLists,
        onMdbListLibraryListsClick = {
            mdbListViewModel.onLibraryListsOpened()
            showMdbListLibraryListsDialog = true
        },
        ratingsFocusRequester = ratingsFocusRequester,
        onRatingsClick = {
            restoreFocusTarget = TrackingFocusTarget.RATINGS
            showRatingSourceDialog = true
        }
    )

    when (activeProvider) {
        TrackingProviderId.TRAKT -> {
            TraktAccountDialog(
                state = traktState,
                onStartConnection = traktViewModel::onConnectClick,
                onRetryPolling = traktViewModel::onRetryPolling,
                onSync = traktViewModel::onSyncNow,
                onDisconnect = {
                    activeProvider = null
                    dismissOnConnected = null
                    disconnectProvider = TrackingProviderId.TRAKT
                },
                onDismiss = {
                    if (traktState.mode != TraktConnectionMode.CONNECTED) {
                        traktViewModel.onCancelDeviceFlow()
                    }
                    activeProvider = null
                    dismissOnConnected = null
                }
            )
        }
        TrackingProviderId.MDBLIST -> {
            MdbListAccountDialog(
                state = mdbListState,
                onStartConnection = mdbListViewModel::onConnect,
                onRetryPolling = mdbListViewModel::onRetryPolling,
                onSync = mdbListViewModel::onSyncNow,
                onDisconnect = {
                    activeProvider = null
                    dismissOnConnected = null
                    disconnectProvider = TrackingProviderId.MDBLIST
                },
                onDismiss = {
                    if (!mdbListState.isConnected) mdbListViewModel.onCancel()
                    activeProvider = null
                    dismissOnConnected = null
                }
            )
        }
        else -> Unit
    }

    disconnectProvider?.let { provider ->
        NuvioDialog(
            onDismiss = {
                disconnectProvider = null
                activeProvider = provider.takeIf { it != TrackingProviderId.ANILIST }
            },
            title = stringResource(
                when (provider) {
                    TrackingProviderId.TRAKT -> R.string.trakt_disconnect_title
                    TrackingProviderId.MDBLIST -> R.string.mdblist_disconnect_title
                    else -> R.string.anilist_disconnect_title
                }
            ),
            subtitle = stringResource(
                when (provider) {
                    TrackingProviderId.TRAKT -> R.string.trakt_disconnect_subtitle
                    TrackingProviderId.MDBLIST -> R.string.mdblist_disconnect_subtitle
                    else -> R.string.anilist_disconnect_subtitle
                }
            ),
            width = 520.dp,
            suppressFirstKeyUp = false
        ) {
            SettingsDialogActionRow {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = {
                        disconnectProvider = null
                        activeProvider = provider.takeIf { it != TrackingProviderId.ANILIST }
                    }
                )
                SettingsDialogActionButton(
                    text = stringResource(R.string.trakt_disconnect),
                    onClick = {
                        disconnectProvider = null
                        when (provider) {
                            TrackingProviderId.TRAKT -> traktViewModel.onDisconnectClick()
                            TrackingProviderId.MDBLIST -> mdbListViewModel.onDisconnect()
                            else -> aniListViewModel.disconnect()
                        }
                    },
                    primary = true
                )
            }
        }
    }

    aniListState.connect?.let { connect ->
        AniListConnectDialog(
            state = connect,
            onDismiss = aniListViewModel::closeConnect
        )
    }


    if (showRatingSourceDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.tracking_ratings_title),
            subtitle = stringResource(R.string.tracking_ratings_dialog_subtitle),
            options = listOf(
                SettingsPickerOption<TrackingProviderId?>(
                    null,
                    ratingSourceLabel(null),
                    description = stringResource(R.string.tracking_ratings_off_description)
                )
            ) + trackingState.availableRatingSources.map { source ->
                SettingsPickerOption<TrackingProviderId?>(
                    source,
                    ratingSourceLabel(source),
                    description = ratingSourceDescription(source)
                )
            },
            selectedValue = trackingState.ratingSource,
            onOptionSelected = { source ->
                trackingViewModel.selectRatingSource(source)
                showRatingSourceDialog = false
            },
            onDismiss = { showRatingSourceDialog = false },
            width = 660.dp,
            maxHeight = 420.dp
        )
    }

    if (showMdbListLibraryListsDialog) {
        MdbListLibraryListsDialog(
            state = mdbListLibraryLists,
            onToggle = mdbListViewModel::onToggleLibraryList,
            onDismiss = { showMdbListLibraryListsDialog = false }
        )
    }

}

@Composable
internal fun TrackingSettingsOverview(
    traktState: TraktUiState,
    mdbListState: MdbListTrackerUiState,
    trackingState: TrackingSettingsUiState,
    traktFocusRequester: FocusRequester,
    mdbListFocusRequester: FocusRequester,
    onTraktClick: () -> Unit,
    onMdbListClick: () -> Unit,
    mdbListLibraryLists: MdbListLibraryListsUiState = MdbListLibraryListsUiState(),
    onMdbListLibraryListsClick: () -> Unit = {},
    ratingsFocusRequester: FocusRequester? = null,
    onRatingsClick: () -> Unit = {},
    aniListState: AniListSettingsUiState = AniListSettingsUiState(),
    aniListFocusRequester: FocusRequester? = null,
    onAniListClick: () -> Unit = {},
    onAniListUseForAnimeChanged: (Boolean) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val traktPresentation = traktConnectionPresentation(traktState)
    val mdbListPresentation = mdbListConnectionPresentation(mdbListState)
    val aniListPresentation = aniListConnectionPresentation(aniListState)
    val traktConnected = traktState.mode == TraktConnectionMode.CONNECTED

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_tracking_title),
            subtitle = stringResource(R.string.settings_tracking_description)
        )
        Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(TrackingSettingsTestTags.OVERVIEW_LIST),
                contentPadding = PaddingValues(bottom = NuvioTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "tracking_accounts") {
                    SettingsGroupCard(
                        title = stringResource(R.string.tracking_accounts_title),
                        subtitle = stringResource(R.string.tracking_accounts_subtitle)
                    ) {
                        SettingsActionRow(
                            title = stringResource(R.string.trakt_name),
                            subtitle = traktPresentation.subtitle,
                            value = traktPresentation.value,
                            valueColor = traktPresentation.color,
                            leadingRawIconRes = R.raw.trakt_tv_favicon,
                            leadingArtworkSize = 40.dp,
                            onClick = onTraktClick,
                            modifier = Modifier
                                .focusRequester(traktFocusRequester)
                                .testTag(TrackingSettingsTestTags.TRAKT_PROVIDER)
                        )
                        SettingsActionRow(
                            title = stringResource(R.string.mdblist_name),
                            subtitle = mdbListPresentation.subtitle,
                            value = mdbListPresentation.value,
                            valueColor = mdbListPresentation.color,
                            leadingRawIconRes = R.raw.mdblist_logo,
                            leadingArtworkSize = 40.dp,
                            onClick = onMdbListClick,
                            modifier = Modifier
                                .focusRequester(mdbListFocusRequester)
                                .testTag(TrackingSettingsTestTags.MDBLIST_PROVIDER)
                        )
                        SettingsActionRow(
                            title = stringResource(R.string.anilist_name),
                            subtitle = aniListPresentation.subtitle,
                            value = aniListPresentation.value,
                            valueColor = aniListPresentation.color,
                            onClick = onAniListClick,
                            modifier = Modifier
                                .then(aniListFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                                .testTag(TrackingSettingsTestTags.ANILIST_PROVIDER)
                        )
                    }
                }
                item(key = "tracking_sources") {
                    SettingsGroupCard(
                        title = stringResource(R.string.tracking_sources_title),
                        subtitle = stringResource(R.string.tracking_sources_subtitle)
                    ) {
                        if (trackingState.availableRatingSources.isNotEmpty()) {
                            SettingsActionRow(
                                title = stringResource(R.string.tracking_ratings_title),
                                subtitle = stringResource(R.string.tracking_ratings_subtitle),
                                value = ratingSourceLabel(trackingState.ratingSource),
                                onClick = onRatingsClick,
                                modifier = Modifier
                                    .then(ratingsFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                                    .testTag(TrackingSettingsTestTags.RATINGS)
                            )
                        }
                    }
                }
                if (showsAniListToggle(aniListState)) {
                    item(key = "tracking_anilist_features") {
                        SettingsGroupCard(
                            title = stringResource(R.string.anilist_features_title),
                            subtitle = stringResource(R.string.anilist_features_subtitle)
                        ) {
                            SettingsToggleRow(
                                title = stringResource(R.string.anilist_use_for_anime_title),
                                subtitle = stringResource(R.string.anilist_use_for_anime_subtitle),
                                checked = aniListState.useForAnime,
                                onToggle = { onAniListUseForAnimeChanged(!aniListState.useForAnime) },
                                modifier = Modifier.testTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME)
                            )
                        }
                    }
                }
                if (mdbListState.isConnected) {
                    item(key = "tracking_mdblist_features") {
                        SettingsGroupCard(
                            title = stringResource(R.string.tracking_mdblist_features_title),
                            subtitle = stringResource(R.string.tracking_mdblist_features_subtitle)
                        ) {
                            SettingsActionRow(
                                title = stringResource(R.string.mdblist_library_lists),
                                subtitle = stringResource(R.string.mdblist_library_lists_description),
                                value = mdbListLibraryLists.lists.takeIf { it.isNotEmpty() }?.let { lists ->
                                    stringResource(R.string.mdblist_library_lists_summary, lists.count { it.visible }, lists.size)
                                },
                                onClick = onMdbListLibraryListsClick,
                                modifier = Modifier.testTag(TrackingSettingsTestTags.MDBLIST_LIBRARY_LISTS)
                            )
                        }
                    }
                }
            }
            SettingsVerticalScrollIndicators(state = listState)
        }
    }
}

private data class TrackingConnectionPresentation(
    val subtitle: String,
    val value: String,
    val color: Color
)

@Composable
private fun traktConnectionPresentation(state: TraktUiState): TrackingConnectionPresentation {
    return when {
        state.isLoading && state.mode != TraktConnectionMode.CONNECTED -> TrackingConnectionPresentation(
            subtitle = stringResource(R.string.tracking_connecting_provider, stringResource(R.string.trakt_name)),
            value = stringResource(R.string.tracking_status_connecting),
            color = NuvioTheme.colors.Info
        )
        state.mode == TraktConnectionMode.CONNECTED -> TrackingConnectionPresentation(
            subtitle = stringResource(
                R.string.trakt_connected_as,
                state.username ?: stringResource(R.string.trakt_user_fallback)
            ),
            value = stringResource(R.string.tracking_status_connected),
            color = NuvioTheme.colors.Success
        )
        state.mode == TraktConnectionMode.AWAITING_APPROVAL -> TrackingConnectionPresentation(
            subtitle = stringResource(R.string.tracking_finish_connection),
            value = stringResource(R.string.tracking_status_waiting),
            color = NuvioTheme.colors.Warning
        )
        else -> TrackingConnectionPresentation(
            subtitle = stringResource(R.string.trakt_description),
            value = stringResource(R.string.tracking_status_disconnected),
            color = NuvioTheme.colors.TextSecondary
        )
    }
}

@Composable
private fun mdbListConnectionPresentation(state: MdbListTrackerUiState): TrackingConnectionPresentation = when {
    state.isLoading && !state.isConnected -> TrackingConnectionPresentation(
        stringResource(R.string.tracking_connecting_provider, stringResource(R.string.mdblist_name)),
        stringResource(R.string.tracking_status_connecting), NuvioTheme.colors.Info
    )
    state.isConnected -> TrackingConnectionPresentation(
        stringResource(R.string.mdblist_connected_as, state.username ?: stringResource(R.string.mdblist_account_fallback)),
        stringResource(R.string.tracking_status_connected), NuvioTheme.colors.Success
    )
    state.session != null -> TrackingConnectionPresentation(
        state.errorMessage ?: stringResource(R.string.tracking_finish_connection),
        stringResource(R.string.tracking_status_waiting), NuvioTheme.colors.Warning
    )
    else -> TrackingConnectionPresentation(
        state.errorMessage ?: stringResource(R.string.mdblist_tracking_description),
        stringResource(R.string.tracking_status_disconnected), NuvioTheme.colors.TextSecondary
    )
}

@Composable
private fun aniListConnectionPresentation(state: AniListSettingsUiState): TrackingConnectionPresentation {
    val resources = LocalContext.current.resources
    val presentation = aniListEntryPresentation(
        state = state,
        texts = AniListEntryTexts(
            description = stringResource(R.string.anilist_description),
            connectedAs = { userName -> resources.getString(R.string.anilist_connected_as, userName) },
            expires = { date -> resources.getString(R.string.anilist_expires, date) },
            pendingChanges = { count -> resources.getQuantityString(R.plurals.anilist_pending_changes, count, count) }
        )
    )
    val subtitle = presentation.subtitleLines.joinToString("\n")
    return when (presentation.status) {
        AniListEntryStatus.CONNECT -> TrackingConnectionPresentation(
            subtitle = subtitle,
            value = stringResource(R.string.anilist_connect_action),
            color = NuvioTheme.colors.TextSecondary
        )
        AniListEntryStatus.CONNECTED -> TrackingConnectionPresentation(
            subtitle = subtitle,
            value = stringResource(R.string.tracking_status_connected),
            color = NuvioTheme.colors.Success
        )
        AniListEntryStatus.RECONNECT -> TrackingConnectionPresentation(
            subtitle = subtitle,
            value = stringResource(R.string.anilist_reconnect),
            color = NuvioTheme.colors.Warning
        )
    }
}

@Composable
private fun ratingSourceLabel(source: TrackingProviderId?): String = when (source) {
    TrackingProviderId.TRAKT -> stringResource(R.string.trakt_name)
    TrackingProviderId.SIMKL -> stringResource(R.string.simkl_name)
    TrackingProviderId.MDBLIST -> stringResource(R.string.mdblist_name)
    TrackingProviderId.ANILIST -> stringResource(R.string.anilist_name)
    null -> stringResource(R.string.trakt_setting_off)
}

@Composable
private fun ratingSourceDescription(source: TrackingProviderId): String? = when (source) {
    TrackingProviderId.SIMKL -> stringResource(R.string.tracking_ratings_simkl_description)
    TrackingProviderId.MDBLIST -> stringResource(R.string.tracking_ratings_mdblist_description)
    TrackingProviderId.TRAKT -> stringResource(R.string.tracking_ratings_trakt_description)
    // AniList offers no ratings source.
    TrackingProviderId.ANILIST -> null
}

private enum class TrackingFocusTarget {
    TRAKT,
    MDBLIST,
    ANILIST,
    RATINGS
}

internal object TrackingSettingsTestTags {
    const val OVERVIEW_LIST = "tracking_overview_list"
    const val TRAKT_PROVIDER = "tracking_provider_trakt"
    const val MDBLIST_PROVIDER = "tracking_provider_mdblist"
    const val ANILIST_PROVIDER = "tracking_provider_anilist"
    const val ANILIST_USE_FOR_ANIME = "tracking_anilist_use_for_anime"
    const val MDBLIST_LIBRARY_LISTS = "tracking_mdblist_library_lists"
    const val RATINGS = "tracking_source_ratings"
}
