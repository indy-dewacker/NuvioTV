package com.nuvio.tv.ui.screens.profile

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileSettingsCopier
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.ui.theme.NuvioTheme
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Profiles have no PIN (#76): selecting one opens it, and the options dialog has no PIN action. */
@RunWith(AndroidJUnit4::class)
class ProfileSelectionNoPinTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val profileDataStore = ProfileDataStore(
        context,
        Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    )
    private val factory = ProfileDataStoreFactory(context)
    private val profileManager = ProfileManager(profileDataStore, factory, emptySet(), context)
    private val primaryProfileName = runBlocking {
        profileDataStore.profilesList.first().first { it.id == 1 }.name
    }

    private fun viewModel() = ProfileSelectionViewModel(
        profileManager = profileManager,
        profileSettingsCopier = ProfileSettingsCopier(profileManager, factory),
        themeDataStore = ThemeDataStore(factory, profileManager)
    )

    // The PIN strings were deleted with the PIN UI (#81), so the old English texts are literals here.
    private fun assertNoPinText() {
        listOf(
            "Set PIN",
            "Change PIN",
            "Remove PIN",
            "Enter 4-digit PIN",
            "Unlock",
            "Enter your PIN to access $primaryProfileName.",
            "Use your remote or keyboard to enter 4 digits."
        ).forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun selectingAProfileOpensItWithNoPinPrompt() {
        var opened = false
        val viewModel = viewModel()
        composeRule.setContent {
            NuvioTheme {
                ProfileSelectionScreen(
                    onProfileSelected = { opened = true },
                    viewModel = viewModel
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(primaryProfileName)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(primaryProfileName).onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { opened }

        assertNoPinText()
    }

    @Test
    fun profileOptionsDialogListsNoPinAction() {
        val viewModel = viewModel()
        composeRule.setContent {
            NuvioTheme {
                ProfileSelectionScreen(
                    onProfileSelected = {},
                    screenMode = ProfileSelectionMode.Management,
                    viewModel = viewModel
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(primaryProfileName)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(primaryProfileName).onFirst().performClick()

        // The options dialog is open: its edit action is shown.
        composeRule.onNodeWithText(context.getString(R.string.profile_edit_label)).assertExists()
        assertNoPinText()
    }
}
