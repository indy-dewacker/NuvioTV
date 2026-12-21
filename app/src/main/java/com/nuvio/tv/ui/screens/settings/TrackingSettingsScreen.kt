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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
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
    aniListViewModel: AniListSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null,
    onAnimeSkipClick: (() -> Unit)? = null,
    animeSkipFocusRequester: FocusRequester? = null
) {
    val aniListState by aniListViewModel.uiState.collectAsStateWithLifecycle()
    val ownAniListFocusRequester = remember { FocusRequester() }
    val aniListFocusRequester = initialFocusRequester ?: ownAniListFocusRequester

    var showDisconnect by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }

    // The connect page listens only while its QR dialog is open, so leaving the screen stops it.
    StopAniListConnectOnLeave(onLeave = aniListViewModel::closeConnect)

    val hasOverlay = showDisconnect || aniListState.connect != null

    LaunchedEffect(hasOverlay, restoreFocus) {
        if (!restoreFocus || hasOverlay) return@LaunchedEffect
        delay(120L)
        runCatching { aniListFocusRequester.requestFocus() }
        restoreFocus = false
    }

    TrackingSettingsOverview(
        aniListState = aniListState,
        aniListFocusRequester = aniListFocusRequester,
        onAnimeSkipClick = onAnimeSkipClick,
        animeSkipFocusRequester = animeSkipFocusRequester,
        onAniListClick = {
            restoreFocus = true
            when (aniListEntryAction(aniListState.authState)) {
                AniListEntryAction.CONFIRM_DISCONNECT -> showDisconnect = true
                AniListEntryAction.START_CONNECT -> {
                    showDisconnect = false
                    aniListViewModel.startConnect()
                }
            }
        }
    )

    if (showDisconnect) {
        NuvioDialog(
            onDismiss = { showDisconnect = false },
            title = stringResource(R.string.anilist_disconnect_title),
            subtitle = stringResource(R.string.anilist_disconnect_subtitle),
            width = 520.dp,
            suppressFirstKeyUp = false
        ) {
            SettingsDialogActionRow {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showDisconnect = false }
                )
                SettingsDialogActionButton(
                    text = stringResource(R.string.debrid_disconnect),
                    onClick = {
                        showDisconnect = false
                        aniListViewModel.disconnect()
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
}

@Composable
internal fun TrackingSettingsOverview(
    aniListState: AniListSettingsUiState = AniListSettingsUiState(),
    aniListFocusRequester: FocusRequester? = null,
    onAniListClick: () -> Unit = {},
    onAnimeSkipClick: (() -> Unit)? = null,
    animeSkipFocusRequester: FocusRequester? = null
) {
    val listState = rememberLazyListState()
    val aniListPresentation = aniListConnectionPresentation(aniListState)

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
                if (onAnimeSkipClick != null) {
                    item(key = "tracking_integrations") {
                        SettingsGroupCard(title = stringResource(R.string.settings_integrations_section)) {
                            SettingsActionRow(
                                title = stringResource(R.string.animeskip_title),
                                subtitle = stringResource(R.string.settings_animeskip_subtitle),
                                leadingIcon = Icons.Default.FastForward,
                                onClick = onAnimeSkipClick,
                                modifier = animeSkipFocusRequester
                                    ?.let { Modifier.focusRequester(it) } ?: Modifier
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

internal object TrackingSettingsTestTags {
    const val OVERVIEW_LIST = "tracking_overview_list"
    const val ANILIST_PROVIDER = "tracking_provider_anilist"
}
