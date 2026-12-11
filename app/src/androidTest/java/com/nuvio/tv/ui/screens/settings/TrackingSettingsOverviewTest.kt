package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.data.simkl.SimklConnectionMode
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackingSettingsOverviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun providerRowsAreOrderedAndShowDisconnectedStatus() {
        setOverview()

        composeRule.onNodeWithTag(TrackingSettingsTestTags.TRAKT_PROVIDER).assertIsDisplayed()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.SIMKL_PROVIDER).assertIsDisplayed()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.MDBLIST_PROVIDER).assertIsDisplayed()
        composeRule.onAllNodesWithText(
            context.getString(R.string.tracking_status_disconnected)
        ).assertCountEquals(3)

        val traktTop = composeRule
            .onNodeWithTag(TrackingSettingsTestTags.TRAKT_PROVIDER)
            .fetchSemanticsNode()
            .boundsInRoot
            .top
        val simklTop = composeRule
            .onNodeWithTag(TrackingSettingsTestTags.SIMKL_PROVIDER)
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        val mdblistTop = composeRule.onNodeWithTag(TrackingSettingsTestTags.MDBLIST_PROVIDER)
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(traktTop < simklTop)
        assertTrue(simklTop < mdblistTop)
    }

    @Test
    fun connectedProviderRowsShowUsernamesAndStatus() {
        setOverview(
            traktState = TraktUiState(
                mode = TraktConnectionMode.CONNECTED,
                username = "trakt-user"
            ),
            simklState = SimklSettingsUiState(
                mode = SimklConnectionMode.CONNECTED,
                username = "simkl-user"
            ),
            trackingState = TrackingSettingsUiState(
                connectedProviderIds = setOf(
                    TrackingProviderId.TRAKT,
                    TrackingProviderId.SIMKL
                ),
                isReady = true
            )
        )

        composeRule.onAllNodesWithText(
            context.getString(R.string.tracking_status_connected)
        ).assertCountEquals(2)
        composeRule.onNodeWithText(
            context.getString(R.string.trakt_connected_as, "trakt-user")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.simkl_connected_as, "simkl-user")
        ).assertIsDisplayed()
    }

    @Test
    fun connectedMdbListDisplaysUsernameAndSelectedWatchSource() {
        setOverview(
            mdbListState = MdbListTrackerUiState(isConnected = true, username = "mdb-viewer"),
            trackingState = TrackingSettingsUiState(
                watchProgressSource = WatchProgressSource.MDBLIST,
                connectedProviderIds = setOf(TrackingProviderId.MDBLIST), isReady = true
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.mdblist_connected_as, "mdb-viewer")).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.tracking_status_connected)).assertCountEquals(1)
        composeRule.onNodeWithTag(TrackingSettingsTestTags.OVERVIEW_LIST).performScrollToIndex(1)
        composeRule.onNodeWithTag(TrackingSettingsTestTags.WATCH_PROGRESS_SOURCE).assertIsEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.LIBRARY_SOURCE).assertIsEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.CONTINUE_WATCHING).assertDoesNotExist()
    }

    @Test
    fun disconnectedTraktHidesItsProviderFeatures() {
        setOverview()

        composeRule.onNodeWithTag(TrackingSettingsTestTags.CONTINUE_WATCHING).assertDoesNotExist()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.COMMENTS).assertDoesNotExist()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.MORE_LIKE_THIS).assertDoesNotExist()
    }

    @Test
    fun connectedTraktRequiresTraktProgressOnlyForContinueWatchingWindow() {
        setOverview(
            traktState = TraktUiState(mode = TraktConnectionMode.CONNECTED),
            trackingState = TrackingSettingsUiState(
                watchProgressSource = WatchProgressSource.NUVIO_SYNC,
                connectedProviderIds = setOf(TrackingProviderId.TRAKT),
                isReady = true
            )
        )
        scrollToTraktFeatures()

        composeRule.onNodeWithTag(TrackingSettingsTestTags.CONTINUE_WATCHING)
            .assertIsNotEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.COMMENTS)
            .assertIsEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.MORE_LIKE_THIS)
            .assertIsEnabled()
    }

    @Test
    fun TraktProgressEnablesEveryConnectedTraktFeature() {
        setOverview(
            traktState = TraktUiState(mode = TraktConnectionMode.CONNECTED),
            trackingState = TrackingSettingsUiState(
                watchProgressSource = WatchProgressSource.TRAKT,
                librarySourceMode = LibrarySourceMode.TRAKT,
                connectedProviderIds = setOf(TrackingProviderId.TRAKT),
                isReady = true
            )
        )
        scrollToTraktFeatures()

        composeRule.onNodeWithTag(TrackingSettingsTestTags.CONTINUE_WATCHING)
            .assertIsEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.COMMENTS)
            .assertIsEnabled()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.MORE_LIKE_THIS)
            .assertIsEnabled()
    }

    @Test
    fun remoteFocusMovesFromTraktThroughSimklToMdbList() {
        lateinit var traktFocusRequester: FocusRequester
        composeRule.setContent {
            NuvioTheme {
                traktFocusRequester = remember { FocusRequester() }
                TrackingSettingsOverview(
                    traktState = TraktUiState(),
                    simklState = SimklSettingsUiState(),
                    mdbListState = MdbListTrackerUiState(),
                    trackingState = TrackingSettingsUiState(isReady = true),
                    traktFocusRequester = traktFocusRequester,
                    simklFocusRequester = remember { FocusRequester() },
                    mdbListFocusRequester = remember { FocusRequester() },
                    libraryFocusRequester = remember { FocusRequester() },
                    watchProgressFocusRequester = remember { FocusRequester() },
                    continueWatchingFocusRequester = remember { FocusRequester() },
                    moreLikeThisFocusRequester = remember { FocusRequester() },
                    onTraktClick = {},
                    onSimklClick = {},
                    onMdbListClick = {},
                    onLibrarySourceClick = {},
                    onWatchProgressClick = {},
                    onContinueWatchingWindowClick = {},
                    onCommentsChanged = {},
                    onMoreLikeThisClick = {},
                    onAnimeIdClick = {},
                    onWatchedThresholdChange = {},
                    onRewatchModeClick = {}
                )
            }
        }
        composeRule.runOnIdle {
            traktFocusRequester.requestFocus()
        }

        composeRule.onNodeWithTag(TrackingSettingsTestTags.TRAKT_PROVIDER)
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag(TrackingSettingsTestTags.SIMKL_PROVIDER)
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag(TrackingSettingsTestTags.MDBLIST_PROVIDER).assertIsFocused()
    }

    @Test
    fun disconnectedDeviceAuthorizationShowsRetryAction() {
        composeRule.setContent {
            NuvioTheme {
                TraktAccountDialog(
                    state = TraktUiState(),
                    onStartConnection = {},
                    onRetryPolling = {},
                    onSync = {},
                    onDisconnect = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.action_retry)).assertExists()
    }

    @Test
    fun awaitingDeviceAuthorizationShowsCodeAndCancelAction() {
        composeRule.setContent {
            NuvioTheme {
                TraktAccountDialog(
                    state = TraktUiState(
                        mode = TraktConnectionMode.AWAITING_APPROVAL,
                        deviceUserCode = "ABCD1234",
                        verificationUrl = "https://trakt.tv/activate",
                        deviceCodeExpiresAtMillis = System.currentTimeMillis() + 60_000L
                    ),
                    onStartConnection = {},
                    onRetryPolling = {},
                    onSync = {},
                    onDisconnect = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("ABCD1234").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.action_cancel)).assertExists()
    }

    @Test
    fun disconnectedAniListShowsConnectAndOpensTheQrFlow() {
        var clicks = 0
        setOverview(onAniListClick = { clicks++ })

        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.anilist_connect_action)).assertIsDisplayed()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME).assertDoesNotExist()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).performClick()
        assertEquals(1, clicks)
        assertEquals(AniListEntryAction.START_CONNECT, aniListEntryAction(AniListAuthState.Disconnected))
    }

    @Test
    fun connectedAniListShowsAccountExpiryPendingAndToggle() {
        var toggled: Boolean? = null
        setOverview(
            aniListState = AniListSettingsUiState(
                authState = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L),
                pendingCount = 3
            ),
            onAniListUseForAnimeChanged = { toggled = it }
        )

        val subtitle = listOf(
            context.getString(R.string.anilist_connected_as, "Mira"),
            context.getString(R.string.anilist_expires, formatAniListExpiryDate(1_798_761_600_000L)),
            context.resources.getQuantityString(R.plurals.anilist_pending_changes, 3, 3)
        ).joinToString("\n")
        composeRule.onNodeWithText(subtitle).assertIsDisplayed()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.OVERVIEW_LIST).performScrollToNode(
            hasTestTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME)
        )
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME)
            .assertIsDisplayed()
            .performClick()
        assertEquals(false, toggled)
    }

    @Test
    fun connectedAniListRowOpensTheDisconnectConfirmation() {
        var clicks = 0
        val connected = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
        setOverview(aniListState = AniListSettingsUiState(authState = connected), onAniListClick = { clicks++ })

        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).performClick()
        assertEquals(1, clicks)
        assertEquals(AniListEntryAction.CONFIRM_DISCONNECT, aniListEntryAction(connected))
    }

    @Test
    fun aniListNeedingReconnectionShowsReconnectWithoutUnknownDate() {
        var clicks = 0
        val state = AniListAuthState.NeedsReconnection(7L, "Mira", null)
        setOverview(aniListState = AniListSettingsUiState(authState = state), onAniListClick = { clicks++ })

        composeRule.onNodeWithText(context.getString(R.string.anilist_reconnect)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.anilist_connected_as, "Mira")).assertIsDisplayed()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).performClick()
        assertEquals(1, clicks)
        assertEquals(AniListEntryAction.START_CONNECT, aniListEntryAction(state))
    }

    @Test
    fun remoteFocusReachesTheAniListRowAndToggle() {
        setOverview(
            aniListState = AniListSettingsUiState(
                authState = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
            )
        )

        composeRule.onNodeWithTag(TrackingSettingsTestTags.MDBLIST_PROVIDER).requestFocus()
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).assertIsFocused()
        composeRule.onNodeWithTag(TrackingSettingsTestTags.OVERVIEW_LIST).performScrollToNode(
            hasTestTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME)
        )
        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_USE_FOR_ANIME).requestFocus().assertIsFocused()
    }

    @Test
    fun aniListConnectDialogShowsTheUrlAndCancelCloses() {
        var dismissed = 0
        composeRule.setContent {
            NuvioTheme {
                AniListConnectDialog(
                    state = AniListConnectUiState(serverUrl = "http://192.168.1.20:8091/"),
                    onDismiss = { dismissed++ }
                )
            }
        }

        composeRule.onNodeWithText("http://192.168.1.20:8091/").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.action_cancel)).requestFocus()
            .assertIsFocused().performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun leavingTheScreenStopsTheConnectPage() {
        var stops = 0
        var showing by mutableStateOf(true)
        composeRule.setContent {
            if (showing) StopAniListConnectOnLeave(onLeave = { stops++ })
        }
        composeRule.runOnIdle { assertEquals(0, stops) }

        composeRule.runOnIdle { showing = false }

        composeRule.runOnIdle { assertEquals(1, stops) }
    }

    private fun setOverview(
        traktState: TraktUiState = TraktUiState(),
        simklState: SimklSettingsUiState = SimklSettingsUiState(),
        mdbListState: MdbListTrackerUiState = MdbListTrackerUiState(),
        trackingState: TrackingSettingsUiState = TrackingSettingsUiState(isReady = true),
        aniListState: AniListSettingsUiState = AniListSettingsUiState(),
        onAniListClick: () -> Unit = {},
        onAniListUseForAnimeChanged: (Boolean) -> Unit = {}
    ) {
        composeRule.setContent {
            NuvioTheme {
                TrackingSettingsOverview(
                    traktState = traktState,
                    simklState = simklState,
                    mdbListState = mdbListState,
                    trackingState = trackingState,
                    traktFocusRequester = remember { FocusRequester() },
                    simklFocusRequester = remember { FocusRequester() },
                    mdbListFocusRequester = remember { FocusRequester() },
                    libraryFocusRequester = remember { FocusRequester() },
                    watchProgressFocusRequester = remember { FocusRequester() },
                    continueWatchingFocusRequester = remember { FocusRequester() },
                    moreLikeThisFocusRequester = remember { FocusRequester() },
                    onTraktClick = {},
                    onSimklClick = {},
                    onMdbListClick = {},
                    onLibrarySourceClick = {},
                    onWatchProgressClick = {},
                    onContinueWatchingWindowClick = {},
                    onCommentsChanged = {},
                    onMoreLikeThisClick = {},
                    onAnimeIdClick = {},
                    onWatchedThresholdChange = {},
                    onRewatchModeClick = {},
                    aniListState = aniListState,
                    onAniListClick = onAniListClick,
                    onAniListUseForAnimeChanged = onAniListUseForAnimeChanged
                )
            }
        }
    }

    private fun scrollToTraktFeatures() {
        composeRule.onNodeWithTag(TrackingSettingsTestTags.OVERVIEW_LIST)
            .performScrollToIndex(2)
    }
}
