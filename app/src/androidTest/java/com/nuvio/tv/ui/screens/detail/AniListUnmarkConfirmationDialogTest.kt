package com.nuvio.tv.ui.screens.detail

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The unmark dialog still opens and confirms after ConfirmDialog moved to ui/components (#78). */
@RunWith(AndroidJUnit4::class)
class AniListUnmarkConfirmationDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var confirms = 0
    private var dismisses = 0

    private fun showSeasonDialog() {
        composeRule.setContent {
            NuvioTheme {
                AniListUnmarkConfirmationDialog(
                    request = AniListUnmarkRequest.Season(season = 2),
                    onConfirm = { confirms++ },
                    onDismiss = { dismisses++ }
                )
            }
        }
    }

    @Test
    fun opensWithTitleMessageAndBothActions() {
        showSeasonDialog()

        composeRule.onNodeWithText("Mark season unwatched on AniList?").assertIsDisplayed()
        composeRule.onNodeWithText("Season 2 will be marked unwatched. Its progress on AniList will be lowered.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()
        composeRule.onNodeWithText("Mark unwatched").assertIsDisplayed()
    }

    @Test
    fun confirmCallsOnConfirmOnly() {
        showSeasonDialog()

        composeRule.onNodeWithText("Mark unwatched").performClick()

        composeRule.runOnIdle {
            assertEquals(1, confirms)
            assertEquals(0, dismisses)
        }
    }

    @Test
    fun cancelCallsOnDismissOnly() {
        showSeasonDialog()

        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.runOnIdle {
            assertEquals(0, confirms)
            assertEquals(1, dismisses)
        }
    }
}
