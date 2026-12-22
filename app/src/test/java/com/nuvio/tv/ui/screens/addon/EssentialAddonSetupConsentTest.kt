package com.nuvio.tv.ui.screens.addon

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.AddonConfigServer
import com.nuvio.tv.core.server.AddonWebConfigMode
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.PendingAddonChange
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.repository.AddonRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Essential setup: a phone-proposed addon that needs consent can be granted or declined on the TV. */
@OptIn(ExperimentalCoroutinesApi::class)
class EssentialAddonSetupConsentTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val url = "https://unreachable.example"
    private val repository = mockk<AddonRepository>(relaxed = true)
    private val server = mockk<AddonConfigServer>(relaxed = true)

    @Before
    fun setUp() {
        mockkObject(DeviceIpAddress, QrCodeGenerator, AddonConfigServer.Companion)
        every { DeviceIpAddress.get(any()) } returns "10.0.0.2"
        every { QrCodeGenerator.generate(any(), any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() = unmockkObject(DeviceIpAddress, QrCodeGenerator, AddonConfigServer.Companion)

    /** The view model as the setup screen has it once the phone proposed [url], which the TV cannot fetch. */
    private fun viewModelWithProposal(): AddonManagerViewModel {
        every { repository.getInstalledAddons() } returns MutableStateFlow(emptyList<Addon>())
        coEvery { repository.fetchAddon(url) } returns NetworkResult.Error("unreachable")
        val propose = slot<(PendingAddonChange) -> Unit>()
        every {
            AddonConfigServer.startOnAvailablePort(any(), any(), any(), capture(propose), any(), any(), any())
        } returns server
        val viewModel = AddonManagerViewModel(
            addonRepository = repository,
            layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true) {
                every { homeCatalogOrderKeys } returns flowOf(emptyList())
                every { disabledHomeCatalogKeys } returns flowOf(emptyList())
                every { followAddonsOrder } returns flowOf(false)
            },
            experienceModeDataStore = mockk<ExperienceModeDataStore>(relaxed = true) {
                every { mode } returns flowOf(ExperienceMode.ESSENTIAL)
            },
            collectionsDataStore = mockk<CollectionsDataStore>(relaxed = true) {
                every { collections } returns flowOf(emptyList())
            },
            addonRefreshSignal = AddonRefreshSignal(),
            profileManager = mockk<ProfileManager>(relaxed = true) {
                every { activeProfile } returns null
                every { activeProfileId } returns MutableStateFlow(1)
            },
            trackingAddonConsentController = mockk(relaxed = true),
            context = mockk(relaxed = true)
        )
        viewModel.startQrMode(AddonWebConfigMode.ADDONS_ONLY)
        propose.captured(PendingAddonChange(id = "change", proposedUrls = listOf(url)))
        return viewModel
    }

    @Test
    fun `granting consent applies the change`() = runTest {
        val viewModel = viewModelWithProposal()

        viewModel.confirmPendingChange()
        val waiting = viewModel.uiState.first { it.pendingChange?.awaitingTrackingConsent == true }
        assertEquals(listOf(url), waiting.pendingChange?.trackingAddonNames)
        coVerify(exactly = 0) { repository.setAddonOrder(any()) }

        viewModel.confirmPendingChange(trackingConsentGiven = true)
        viewModel.uiState.first { it.pendingChange == null }

        coVerify(exactly = 1) { repository.setAddonOrder(listOf(url)) }
        verify(exactly = 1) { server.confirmChange("change") }
    }

    @Test
    fun `declining consent keeps the change unapplied and still open`() = runTest {
        val viewModel = viewModelWithProposal()

        viewModel.confirmPendingChange()
        viewModel.uiState.first { it.pendingChange?.awaitingTrackingConsent == true }
        viewModel.dismissPendingTrackingConsent()
        testScheduler.advanceUntilIdle()

        val pending = viewModel.uiState.value.pendingChange
        assertEquals("change", pending?.changeId)
        assertEquals(false, pending?.awaitingTrackingConsent)
        assertEquals(false, pending?.isApplying)
        coVerify(exactly = 0) { repository.setAddonOrder(any()) }
        verify(exactly = 0) { server.confirmChange(any()) }
    }

    // No Compose UI tests in this repo, so the screen's wiring is checked in its source.
    @Test
    fun `the setup screen shows the consent dialog and wires grant and decline`() {
        val source = File("src/main/java/com/nuvio/tv/ui/screens/addon/EssentialAddonSetupScreen.kt").readText()

        val dialog = Regex(
            """if \(pending\.awaitingTrackingConsent\) \{\s*TrackingAddonConsentDialog\((.*?)\n\s*\)\s*\}""",
            RegexOption.DOT_MATCHES_ALL
        ).find(source)?.groupValues?.get(1).orEmpty()

        assertTrue(dialog.contains("onInstall = { viewModel.confirmPendingChange(trackingConsentGiven = true) }"))
        assertTrue(dialog.contains("onDismiss = viewModel::dismissPendingTrackingConsent"))
    }
}
