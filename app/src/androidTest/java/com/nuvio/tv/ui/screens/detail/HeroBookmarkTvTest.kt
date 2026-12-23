package com.nuvio.tv.ui.screens.detail

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.components.LocalListStatusLookup
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The hero bookmark that opens the AniList status picker (#209). The picker itself is a stand-in. */
@RunWith(AndroidJUnit4::class)
class HeroBookmarkTvTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private var bookmark by mutableStateOf<BookmarkState?>(null)
    private var bookmarkOffered by mutableStateOf(false)
    private var lookupStatus by mutableStateOf<CardListStatus?>(null)
    private var pickerStatus: CardListStatus? = null
    private val picks = mutableListOf<CardListStatus>()
    private var removals = 0
    private val shuffle get() = instrumentation.targetContext.getString(R.string.random_episode_title)

    private val videos = (1..12).map {
        Video("mal:52991:$it", "Episode $it", "2023-09-29", null, season = 1, episode = it, overview = null)
    }
    private val meta = Meta(
        id = "mal:52991", type = ContentType.SERIES, name = "Frieren: Beyond Journey's End", poster = null,
        posterShape = PosterShape.POSTER, background = null, logo = null,
        description = "An elf mage sets out again after the hero's party has gone their separate ways.",
        releaseInfo = "2023", genres = listOf("Adventure", "Fantasy"), runtime = null,
        director = emptyList(), cast = emptyList(), videos = videos, country = null,
        awards = null, language = null, links = emptyList()
    )

    @Test
    fun withoutABookmarkRightFromPlayReachesTheWatchedButton() {
        show(null)

        compose.onAllNodesWithContentDescription("Add to AniList").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Change AniList status").assertCountEquals(0)
        capture("detail-hero-no-bookmark")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription("Mark as watched").assertIsFocused()
    }

    @Test
    fun rightFromTheBookmarkGoesStraightToTheNextAction() {
        show(BookmarkState(CardListStatus.PAUSED, removalLosesData = true))

        compose.onAllNodesWithContentDescription("Mark as watched").assertCountEquals(0)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription("Change AniList status").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription(shuffle).assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNodeWithContentDescription("Change AniList status").assertIsFocused()
    }

    @Test
    fun theWatchedButtonStaysHiddenWhileTheBookmarkLoads() {
        show(null, offered = true)

        compose.onAllNodesWithContentDescription("Mark as watched").assertCountEquals(0)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription(shuffle).assertIsFocused()
    }

    @Test
    fun anUnlistedTitleOffersToAddIt() {
        show(BookmarkState(null, removalLosesData = false))

        compose.onNodeWithContentDescription("Add to AniList").assertIsDisplayed()
        capture("detail-hero-unlisted")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription("Add to AniList").assertIsFocused()
        compose.onNodeWithText("Add to AniList").assertIsDisplayed()
    }

    @Test
    fun aListedTitleShowsItsStatus() {
        show(BookmarkState(CardListStatus.PAUSED, removalLosesData = true), CardListStatus.PAUSED)

        compose.onNodeWithContentDescription("Change AniList status").assertIsDisplayed()
        compose.onNodeWithText("Paused · 0/12 watched", substring = false).assertIsDisplayed()
        capture("detail-hero-listed")
    }

    @Test
    fun aPickShowsTheNewStatusAndReturnsFocusToTheBookmark() {
        show(BookmarkState(null, removalLosesData = false))
        openPicker()

        choose("Pick paused")

        compose.onNodeWithContentDescription("Change AniList status").assertIsFocused()
        compose.onNodeWithText("Change AniList status · Paused").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(CardListStatus.PAUSED), picks) }
    }

    @Test
    fun aRemovalGoesBackToAddAndKeepsFocusOnTheBookmark() {
        show(BookmarkState(CardListStatus.PAUSED, removalLosesData = true), CardListStatus.PAUSED)
        openPicker()

        choose("Pick remove")

        compose.onNodeWithContentDescription("Add to AniList").assertIsFocused()
        compose.runOnIdle { assertEquals(1, removals) }
    }

    @Test
    fun backClosesThePickerAndReturnsFocusToTheBookmark() {
        // Badge setting off: the hero lookup knows nothing, the bookmark still does.
        show(BookmarkState(CardListStatus.PLANNING, removalLosesData = false), lookup = null)
        openPicker()
        compose.runOnIdle { assertEquals(CardListStatus.PLANNING, pickerStatus) }

        press(KeyEvent.KEYCODE_BACK)

        compose.onNodeWithText("Pick paused").assertDoesNotExist()
        compose.onNodeWithContentDescription("Change AniList status").assertIsFocused()
        compose.runOnIdle { assertEquals(0, removals + picks.size) }
    }

    @Test
    fun disconnectingRemovesTheBookmarkAndMovesFocusToPlay() {
        show(BookmarkState(CardListStatus.PAUSED, removalLosesData = true))
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithContentDescription("Change AniList status").assertIsFocused()

        compose.runOnIdle {
            bookmark = null
            bookmarkOffered = false
        }

        compose.onAllNodesWithContentDescription("Change AniList status").assertCountEquals(0)
        compose.onNodeWithText("Play").assertIsFocused()
    }

    // TV buttons ignore touch, so performClick does nothing on them.
    private fun choose(label: String) {
        compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
    }

    private fun openPicker() {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText("Pick paused").assertIsDisplayed()
    }

    private fun show(initial: BookmarkState?, lookup: CardListStatus? = null, offered: Boolean = initial != null) {
        bookmark = initial
        bookmarkOffered = offered
        lookupStatus = lookup
        val play = FocusRequester()
        compose.setContent {
            NuvioTheme {
                val statuses = remember {
                    mutableStateOf<ListStatusLookup>(object : ListStatusLookup {
                        override fun statusOf(itemId: String) = lookupStatus
                    })
                }
                CompositionLocalProvider(LocalListStatusLookup provides statuses) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { Hero(play) }
                }
            }
        }
        compose.runOnIdle { play.requestFocus() }
        compose.onNodeWithText("Play").assertIsFocused()
    }

    @Composable
    private fun Hero(play: FocusRequester) {
        HeroContentSection(
            meta, null, NextToWatch(null, false, null, null, null, "Play"), onPlayClick = {},
            playButtonFocusRequester = play, episodeCount = 12,
            bookmark = bookmark,
            bookmarkOffered = bookmarkOffered,
            showRandomEpisodeButton = true,
            onBookmarkStatusPicked = {
                picks += it
                bookmark = BookmarkState(it, removalLosesData = false)
            },
            onBookmarkRemoved = {
                removals++
                bookmark = BookmarkState(null, removalLosesData = false)
            },
            statusPicker = { title, state, onPick, onRemove, onDismiss ->
                pickerStatus = state.status
                NuvioDialog(onDismiss = onDismiss, title = title) {
                    SettingsDialogActionButton(text = "Pick paused", onClick = { onPick(CardListStatus.PAUSED) })
                    SettingsDialogActionButton(text = "Pick remove", onClick = onRemove)
                }
            },
            isMovieWatched = false, isMovieWatchedPending = false, onToggleMovieWatched = {}
        )
    }

    private fun press(keyCode: Int) {
        compose.waitForIdle()
        instrumentation.sendKeyDownUpSync(keyCode)
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val directory = instrumentation.targetContext.getExternalFilesDir(null)!!
        File(directory, "$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
