package com.nuvio.tv.ui.screens.addon

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.repository.TrackingAddonConsentController
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.ui.theme.NuvioTheme
import com.squareup.moshi.Moshi
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Essential setup asks for tracking consent when the phone proposes an addon the TV cannot fetch (#177). */
@RunWith(AndroidJUnit4::class)
class EssentialAddonSetupConsentTvTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolatedFilesDir = File(targetContext.cacheDir, "essential_consent_${UUID.randomUUID()}")

    // The settings the view model writes go here, never into the installed app's own data.
    private val isolatedContext = object : ContextWrapper(targetContext) {
        override fun getFilesDir(): File = isolatedFilesDir
        override fun getApplicationContext(): Context = this
    }

    private val addonUrl = "https://unreachable.example"
    private val appliedOrders = CopyOnWriteArrayList<List<String>>()
    private lateinit var viewModel: AddonManagerViewModel

    private val repository = object : AddonRepository {
        override fun getInstalledAddons(): Flow<List<Addon>> = flowOf(emptyList())
        override fun currentInstalledAddons(): List<Addon> = emptyList()
        override suspend fun fetchAddon(baseUrl: String): NetworkResult<Addon> = NetworkResult.Error("unreachable")
        override suspend fun addAddon(url: String) = Unit
        override suspend fun removeAddon(url: String) = Unit
        override suspend fun setAddonOrder(urls: List<String>) {
            appliedOrders += urls
        }
        override suspend fun setAddonEnabled(url: String, enabled: Boolean) = Unit
    }

    @Before
    fun showScreenAndConfirmPhoneProposal() {
        isolatedFilesDir.mkdirs()
        val factory = ProfileDataStoreFactory(isolatedContext)
        // Only read here, so it can use the app's own profile list.
        val profiles = ProfileDataStore(targetContext, Moshi.Builder().build())
        val profileManager = ProfileManager(profiles, factory, emptySet(), isolatedContext)
        viewModel = AddonManagerViewModel(
            addonRepository = repository,
            layoutPreferenceDataStore = LayoutPreferenceDataStore(factory, profileManager),
            experienceModeDataStore = ExperienceModeDataStore(factory, profileManager),
            collectionsDataStore = CollectionsDataStore(isolatedContext, factory, profileManager),
            addonRefreshSignal = AddonRefreshSignal(),
            profileManager = profileManager,
            trackingAddonConsentController = TrackingAddonConsentController(repository),
            context = isolatedContext
        )
        composeRule.setContent {
            NuvioTheme { EssentialAddonSetupScreen(onSkip = {}, viewModel = viewModel) }
        }

        press(button(R.string.essential_addon_show_qr))
        composeRule.waitUntil(TIMEOUT_MS) { viewModel.uiState.value.serverUrl != null }
        proposeFromPhone()
        waitFor(button(R.string.addon_confirm_confirm))
        press(button(R.string.addon_confirm_confirm))
    }

    @After
    fun deleteIsolatedFiles() {
        isolatedFilesDir.deleteRecursively()
    }

    @Test
    fun grantingConsentAppliesTheChange() {
        waitFor(consentTitle)
        assertEquals(emptyList<List<String>>(), appliedOrders.toList())

        press(inDialog(R.string.addon_tracking_consent_checkbox))
        press(inDialog(R.string.addon_tracking_consent_install))

        composeRule.waitUntil(TIMEOUT_MS) { appliedOrders.isNotEmpty() }
        assertEquals(listOf(listOf(addonUrl)), appliedOrders.toList())
        waitForGone(consentTitle)
        waitForGone(button(R.string.addon_confirm_confirm))
    }

    @Test
    fun decliningConsentLeavesTheChangeUnapplied() {
        waitFor(consentTitle)

        press(inDialog(R.string.addon_tracking_consent_cancel))

        waitForGone(consentTitle)
        waitFor(button(R.string.addon_confirm_confirm))
        assertEquals(emptyList<List<String>>(), appliedOrders.toList())
    }

    /** What the phone page sends when the user saves an addon its own check did not flag. */
    private fun proposeFromPhone() {
        val connection = URL("${viewModel.uiState.value.serverUrl}/api/addons").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = TIMEOUT_MS.toInt()
        connection.readTimeout = TIMEOUT_MS.toInt()
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write("""{"urls":["$addonUrl"]}""".toByteArray()) }
        assertEquals(200, connection.responseCode)
        connection.disconnect()
    }

    private val consentTitle = hasText(string(R.string.addon_tracking_consent_title)) and hasAnyAncestor(isDialog())

    private fun string(id: Int) = targetContext.getString(id)

    private fun button(id: Int) = hasText(string(id)) and hasClickAction()

    private fun inDialog(id: Int) = button(id) and hasAnyAncestor(isDialog())

    private fun press(matcher: SemanticsMatcher) {
        composeRule.onNode(matcher).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun waitFor(matcher: SemanticsMatcher) = composeRule.waitUntil(TIMEOUT_MS) {
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForGone(matcher: SemanticsMatcher) = composeRule.waitUntil(TIMEOUT_MS) {
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
