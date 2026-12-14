package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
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
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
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
    fun theAccountsListHasAniListAndNoOtherProvider() {
        setOverview()

        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.anilist_connect_action)).assertCountEquals(1)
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
    fun remoteFocusMovesFromTheAniListRowToTheToggle() {
        setOverview(
            aniListState = AniListSettingsUiState(
                authState = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
            )
        )

        composeRule.onNodeWithTag(TrackingSettingsTestTags.ANILIST_PROVIDER).requestFocus()
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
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
        aniListState: AniListSettingsUiState = AniListSettingsUiState(),
        onAniListClick: () -> Unit = {},
        onAniListUseForAnimeChanged: (Boolean) -> Unit = {}
    ) {
        composeRule.setContent {
            NuvioTheme {
                TrackingSettingsOverview(
                    aniListState = aniListState,
                    onAniListClick = onAniListClick,
                    onAniListUseForAnimeChanged = onAniListUseForAnimeChanged
                )
            }
        }
    }
}
