package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileEditorFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val profile = UserProfile(1, "Existing profile", "#1E88E5")

    private fun swatch(colorHex: String) =
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_color_swatch, colorHex))

    @Test
    fun createEditorMovesBetweenControlsAndColoursAndRestoresFocus() {
        var showEditor by mutableStateOf(false)
        composeRule.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize()) {
                    ProfileGrid(
                        profiles = listOf(profile),
                        activeProfileId = profile.id,
                        isManagementMode = false,
                        enabled = !showEditor,
                        canAddProfile = true,
                        onProfileFocused = {},
                        onProfileSelected = {},
                        onProfileLongPress = {},
                        onAddProfileClick = { showEditor = true }
                    )
                    if (showEditor) {
                        CreateProfileOverlay(
                            profiles = listOf(profile),
                            isCreating = false,
                            onDismiss = { showEditor = false },
                            onCreateProfile = { _, _, _, _ -> }
                        )
                    }
                }
            }
        }

        val add = composeRule.onNodeWithText(context.getString(R.string.profile_add_new))
        add.performSemanticsAction(SemanticsActions.RequestFocus) { it() }.performClick()
        composeRule.onNodeWithText(profile.name).assertIsNotEnabled()

        val name = composeRule.onNode(hasSetTextAction())
        val settings = composeRule.onNodeWithText(context.getString(R.string.profile_copy_settings_create_fresh))
        // The default colour is Ocean (#1E88E5), the second swatch; focus enters on it.
        name.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        swatch("#1E88E5").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        swatch("#E53935").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        name.assertIsFocused()

        settings.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        swatch("#1E88E5").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        swatch("#E53935").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        settings.assertIsFocused()

        composeRule.onNodeWithText(context.getString(R.string.profile_cancel)).performClick()
        add.assertIsFocused()
    }

    @Test
    fun editEditorMovesBetweenNameCancelAndColours() {
        composeRule.setContent {
            NuvioTheme {
                EditProfileOverlay(
                    profile = profile,
                    isSaving = false,
                    onDismiss = {},
                    onSaveProfile = {}
                )
            }
        }

        val name = composeRule.onNode(hasSetTextAction())
        val cancel = composeRule.onNodeWithText(context.getString(R.string.profile_cancel))
        name.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        swatch("#1E88E5").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        swatch("#E53935").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        name.assertIsFocused()
        cancel.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        swatch("#1E88E5").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        swatch("#E53935").assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        cancel.assertIsFocused()
    }

    @Test
    fun editEditorSavesTheChosenColour() {
        var saved: UserProfile? = null
        composeRule.setContent {
            NuvioTheme {
                EditProfileOverlay(
                    profile = profile,
                    isSaving = false,
                    onDismiss = {},
                    onSaveProfile = { saved = it }
                )
            }
        }

        swatch("#D81B60").performClick()
        composeRule.onNodeWithText(context.getString(R.string.profile_save)).performClick()

        assertEquals(profile.copy(avatarColorHex = "#D81B60"), saved)
    }

    @Test
    fun profileWithAStoredAvatarShowsItsColourCircleAndInitial() {
        val mika = UserProfile(id = 2, name = "Mika", avatarColorHex = "#E91E63", avatarId = "anime_07")
        composeRule.setContent {
            NuvioTheme {
                ProfileGrid(
                    profiles = listOf(mika),
                    activeProfileId = 1,
                    isManagementMode = false,
                    enabled = true,
                    canAddProfile = false,
                    onProfileFocused = {},
                    onProfileSelected = {},
                    onProfileLongPress = {},
                    onAddProfileClick = {}
                )
            }
        }

        // An avatar image is drawn with the profile name as its description; none is requested.
        composeRule.onNodeWithContentDescription("Mika").assertDoesNotExist()
        val initial = composeRule.onNodeWithText("M")
        initial.assertExists()
        val image = initial.captureToImage().asAndroidBitmap()
        // The top-centre pixel of the initial's box sits above the glyph, on the circle.
        assertEquals(0xFFE91E63.toInt(), image.getPixel(image.width / 2, 0))
    }
}
