package com.nuvio.tv.ui.screens.home

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.ui.components.BookmarkStatusPicker
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The long-press menu's bookmark button and the status picker it opens, driven on a TV screen (#208). */
@RunWith(AndroidJUnit4::class)
class HomeBookmarkTvTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val picks = mutableListOf<CardListStatus>()
    private var removals = 0
    private var dismisses = 0
    private var bookmarkClicks = 0
    private var detailClicks = 0
    private var watchedToggles = 0

    private fun showPicker(status: CardListStatus?, removalLosesData: Boolean = false) {
        composeRule.setContent {
            NuvioTheme {
                BookmarkStatusPicker(
                    title = "One Piece",
                    state = BookmarkState(status, removalLosesData),
                    onPick = { picks += it },
                    onRemove = { removals++ },
                    onDismiss = { dismisses++ }
                )
            }
        }
    }

    private fun showMenu(
        state: BookmarkState?,
        offered: Flow<Boolean> = flowOf(state != null),
        isWatched: Boolean = false
    ) {
        composeRule.setContent {
            NuvioTheme {
                HomePosterMenuDialog(
                    title = "One Piece",
                    bookmarkState = state,
                    bookmarkOffered = rememberBookmarkOffered { offered },
                    isWatched = isWatched,
                    isWatchedPending = false,
                    onDismiss = { dismisses++ },
                    onDetails = { detailClicks++ },
                    onBookmark = { bookmarkClicks++ },
                    onToggleWatched = { watchedToggles++ }
                )
            }
        }
    }

    /** Two cards with the real menu to picker hand-off; the second one is opened. */
    private fun showCardsAndOpenMenu() {
        composeRule.setContent {
            NuvioTheme {
                var menuOpen by remember { mutableStateOf(false) }
                var pickerOpen by remember { mutableStateOf(false) }
                Column {
                    Button(onClick = {}) { Text("First card") }
                    Button(onClick = { menuOpen = true }) { Text("Second card") }
                }
                if (menuOpen || pickerOpen) {
                    HomePosterDialogs(
                        title = "One Piece",
                        bookmarkState = BookmarkState(CardListStatus.WATCHING, false),
                        bookmarkOffered = true,
                        menuOpen = menuOpen,
                        isWatched = false,
                        isWatchedPending = false,
                        onMenuDismiss = { menuOpen = false },
                        onDetails = {},
                        onBookmark = {
                            pickerOpen = true
                            menuOpen = false
                        },
                        onToggleWatched = {},
                        onPick = { picks += it },
                        onRemove = {},
                        onPickerDismiss = { pickerOpen = false }
                    )
                }
            }
        }
        select("Second card")
        select("Change AniList status")
        awaitFocus("Watching")
    }

    private fun sendKey(action: Int, code: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeySync(KeyEvent(action, code))
        composeRule.waitForIdle()
    }

    private fun node(text: String) = composeRule.onNodeWithText(text)

    /**
     * The dialog places its focus once its window has it, so wait for that instead of asserting
     * at once, and before pressing anything.
     */
    private fun awaitFocus(text: String) {
        composeRule.waitUntil(FOCUS_TIMEOUT_MS) {
            composeRule.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().size == 1
        }
    }

    /** Moves the focus to the button and presses OK, as a remote does. */
    private fun select(text: String) {
        // A dialog's window gets focus after Compose is idle, and only then places its own focus.
        Thread.sleep(WINDOW_SETTLE_MS)
        composeRule.waitForIdle()
        node(text).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
    }

    @Test
    fun watchingTitleMarksAndFocusesWatchingAndOffersNoRewatching() {
        showPicker(CardListStatus.WATCHING)

        awaitFocus("Watching")
        node("Watching").assertIsSelected()
        listOf("Planning", "Completed", "Paused", "Dropped").forEach { node(it).assertIsNotSelected() }
        node("Remove from AniList").assertIsDisplayed()
        node("Rewatching").assertDoesNotExist()
    }

    @Test
    fun completedTitleOffersRewatchingAndFocusesCompleted() {
        showPicker(CardListStatus.COMPLETED)

        awaitFocus("Completed")
        node("Completed").assertIsSelected()
        node("Rewatching").assertIsDisplayed()
        node("Remove from AniList").assertIsDisplayed()
    }

    @Test
    fun rewatchingTitleListsAndMarksRewatching() {
        showPicker(CardListStatus.REWATCHING)

        awaitFocus("Rewatching")
        node("Rewatching").assertIsSelected()
    }

    @Test
    fun unlistedTitleMarksNothingAndHasNoRemove() {
        showPicker(null)

        awaitFocus("Watching")
        node("Watching").assertIsNotSelected()
        listOf("Planning", "Completed", "Paused", "Dropped").forEach { node(it).assertIsNotSelected() }
        node("Remove from AniList").assertDoesNotExist()
        node("Rewatching").assertDoesNotExist()
    }

    @Test
    fun pickingAStatusWritesItOnceAndCloses() {
        showPicker(CardListStatus.WATCHING)

        awaitFocus("Watching")
        select("Paused")

        composeRule.runOnIdle {
            assertEquals(listOf(CardListStatus.PAUSED), picks)
            assertEquals(1, dismisses)
        }
    }

    @Test
    fun pickingTheCurrentStatusClosesWithoutWriting() {
        showPicker(CardListStatus.WATCHING)

        awaitFocus("Watching")
        select("Watching")

        composeRule.runOnIdle {
            assertEquals(emptyList<CardListStatus>(), picks)
            assertEquals(1, dismisses)
        }
    }

    @Test
    fun removingAnEntryWithoutDataAsksNothing() {
        showPicker(CardListStatus.PLANNING, removalLosesData = false)

        awaitFocus("Planning")
        select("Remove from AniList")

        composeRule.runOnIdle {
            assertEquals(1, removals)
            assertEquals(1, dismisses)
        }
        node("Remove from AniList?").assertDoesNotExist()
    }

    @Test
    fun removingAnEntryWithDataAsksWithCancelFocusedAndCancelChangesNothing() {
        showPicker(CardListStatus.WATCHING, removalLosesData = true)

        awaitFocus("Watching")
        select("Remove from AniList")

        node("Remove from AniList?").assertIsDisplayed()
        awaitFocus("Cancel")
        composeRule.runOnIdle { assertEquals(0, removals) }

        select("Cancel")

        awaitFocus("Remove from AniList")
        composeRule.runOnIdle {
            assertEquals(0, removals)
            assertEquals(0, dismisses)
        }
    }

    @Test
    fun confirmingTheRemovalRemovesTheEntry() {
        showPicker(CardListStatus.WATCHING, removalLosesData = true)

        awaitFocus("Watching")
        select("Remove from AniList")
        awaitFocus("Cancel")
        select("Remove from AniList")

        composeRule.runOnIdle {
            assertEquals(1, removals)
            assertEquals(1, dismisses)
        }
    }

    @Test
    fun backClosesThePickerWithoutAChange() {
        showPicker(CardListStatus.WATCHING)
        awaitFocus("Watching")

        sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)

        composeRule.runOnIdle {
            assertEquals(1, dismisses)
            assertEquals(emptyList<CardListStatus>(), picks)
            assertEquals(0, removals)
        }
    }

    @Test
    fun releaseOfTheOpeningPressPicksNothing() {
        showPicker(null)
        awaitFocus("Watching")

        sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.runOnIdle {
            assertEquals(emptyList<CardListStatus>(), picks)
            assertEquals(0, dismisses)
        }

        sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.runOnIdle { assertEquals(listOf(CardListStatus.WATCHING), picks) }
    }

    @Test
    fun menuOffersToAddAnUnlistedTitle() {
        showMenu(BookmarkState(null, false))

        select("Add to AniList")

        composeRule.runOnIdle { assertEquals(1, bookmarkClicks) }
    }

    @Test
    fun menuOffersToChangeAWatchingTitle() {
        showMenu(BookmarkState(CardListStatus.WATCHING, true))

        node("Change AniList status").assertIsDisplayed()
        node("Add to AniList").assertDoesNotExist()
        node("Mark as watched").assertDoesNotExist()
    }

    @Test
    fun menuHasNoWatchedButtonWhileTheBookmarkLoads() {
        showMenu(state = null, offered = flowOf(true))

        node("Go to details").assertIsDisplayed()
        node("Mark as watched").assertDoesNotExist()
    }

    @Test
    fun menuHasNoWatchedButtonUntilItIsKnownWhetherTheTitleHasABookmark() {
        val offered = MutableSharedFlow<Boolean>(replay = 1)
        showMenu(state = null, offered = offered)

        node("Go to details").assertIsDisplayed()
        node("Mark as watched").assertDoesNotExist()

        offered.tryEmit(false)
        composeRule.waitUntil(FOCUS_TIMEOUT_MS) {
            composeRule.onAllNodes(hasText("Mark as watched")).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    fun menuWithoutBookmarkMarksAsWatched() {
        showMenu(null)

        select("Mark as watched")

        composeRule.runOnIdle { assertEquals(1, watchedToggles) }
    }

    @Test
    fun menuWithoutBookmarkMarksAWatchedTitleAsUnwatched() {
        showMenu(null, isWatched = true)

        node("Mark as watched").assertDoesNotExist()
        select("Mark as unwatched")

        composeRule.runOnIdle { assertEquals(1, watchedToggles) }
    }

    @Test
    fun menuWithoutBookmarkStillHasWorkingButtons() {
        showMenu(null)

        node("Add to AniList").assertDoesNotExist()
        node("Change AniList status").assertDoesNotExist()
        node("Mark as watched").assertIsDisplayed()
        select("Go to details")

        composeRule.runOnIdle { assertEquals(1, detailClicks) }
    }

    @Test
    fun focusReturnsToTheOpenedCardAfterAPick() {
        showCardsAndOpenMenu()

        select("Paused")

        awaitFocus("Second card")
        composeRule.runOnIdle { assertEquals(listOf(CardListStatus.PAUSED), picks) }
    }

    @Test
    fun focusReturnsToTheOpenedCardAfterBack() {
        showCardsAndOpenMenu()

        sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)

        node("Paused").assertDoesNotExist()
        awaitFocus("Second card")
    }

    private companion object {
        const val FOCUS_TIMEOUT_MS = 5_000L
        const val WINDOW_SETTLE_MS = 500L
    }
}
