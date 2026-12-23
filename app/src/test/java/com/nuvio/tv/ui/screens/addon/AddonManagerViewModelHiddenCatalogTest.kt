package com.nuvio.tv.ui.screens.addon

import android.content.Context
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.AddonWebConfigMode
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.repository.AddonRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Posts what the phone page sends to the real config server, then confirms on the TV. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddonManagerViewModelHiddenCatalogTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val disabledKeys = MutableStateFlow<List<String>>(emptyList())

    @Before
    fun setUp() {
        mockkObject(DeviceIpAddress, QrCodeGenerator)
        every { DeviceIpAddress.get(any()) } returns "127.0.0.1"
        every { QrCodeGenerator.generate(any(), any(), any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkObject(DeviceIpAddress, QrCodeGenerator)
    }

    @Test
    fun `an empty list shows the last hidden catalog`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG))

        postFromPhone(vm, """{"urls":["$ADDON_URL"],"disabledCatalogKeys":[],"disabledCollectionKeys":[]}""")

        assertEquals(listOf("Popular • Anime"), vm.uiState.value.pendingChange?.enabledCatalogNames)
        confirm(vm)
        assertEquals(emptyList<String>(), disabledKeys.value)
    }

    @Test
    fun `an empty list shows the hidden catalog when a hidden collection is enabled too`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG, COLLECTION))

        postFromPhone(vm, """{"urls":["$ADDON_URL"],"disabledCatalogKeys":[],"disabledCollectionKeys":[]}""")
        confirm(vm)

        assertEquals(emptyList<String>(), disabledKeys.value)
    }

    @Test
    fun `enabling the last hidden catalog keeps a hidden collection hidden`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG, COLLECTION))

        postFromPhone(
            vm,
            """{"urls":["$ADDON_URL"],"disabledCatalogKeys":["$COLLECTION"],"disabledCollectionKeys":["$COLLECTION"]}"""
        )
        confirm(vm)

        assertEquals(listOf(COLLECTION), disabledKeys.value)
    }

    @Test
    fun `a change without the list keeps the hidden catalogs`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG))

        postFromPhone(vm, """{"urls":["$ADDON_URL"]}""")

        assertEquals(emptyList<String>(), vm.uiState.value.pendingChange?.enabledCatalogNames)
        confirm(vm)
        assertEquals(listOf(HIDDEN_CATALOG), disabledKeys.value)
    }

    @Test
    fun `a change without the list keeps the hidden catalogs of a switched-off addon`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG), addonEnabled = false)

        postFromPhone(vm, """{"urls":["$ADDON_URL"],"disabledCollectionKeys":["$COLLECTION"]}""")
        confirm(vm)

        assertEquals(listOf(HIDDEN_CATALOG, COLLECTION), disabledKeys.value)
    }

    @Test
    fun `the phone page's list keeps the hidden catalogs of a switched-off addon`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG), addonEnabled = false)

        postFromPhone(vm, """{"urls":["$ADDON_URL"],"disabledCatalogKeys":[],"disabledCollectionKeys":[]}""")
        confirm(vm)

        assertEquals(listOf(HIDDEN_CATALOG), disabledKeys.value)
    }

    @Test
    fun `the addons-only mode keeps the hidden catalogs of a switched-off addon`() = runTest {
        val vm = createViewModel(hidden = listOf(HIDDEN_CATALOG), addonEnabled = false)

        postFromPhone(vm, """{"urls":["$ADDON_URL"]}""", AddonWebConfigMode.ADDONS_ONLY)
        confirm(vm)

        assertEquals(listOf(HIDDEN_CATALOG), disabledKeys.value)
    }

    private fun TestScope.createViewModel(
        hidden: List<String>,
        addonEnabled: Boolean = true
    ): AddonManagerViewModel {
        disabledKeys.value = hidden
        val addon = Addon(
            id = "anime",
            name = "Anime",
            version = "1.0.0",
            description = null,
            logo = null,
            baseUrl = ADDON_URL,
            catalogs = listOf("popular" to "Popular", "new" to "New").map { (id, name) ->
                CatalogDescriptor(type = ContentType.SERIES, id = id, name = name)
            },
            types = listOf(ContentType.SERIES),
            resources = emptyList(),
            enabled = addonEnabled
        )
        val vm = AddonManagerViewModel(
            addonRepository = mockk<AddonRepository>(relaxed = true) {
                every { getInstalledAddons() } returns flowOf(listOf(addon))
            },
            layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true) {
                every { homeCatalogOrderKeys } returns flowOf(emptyList())
                every { disabledHomeCatalogKeys } returns disabledKeys
                every { followAddonsOrder } returns flowOf(false)
                coEvery { setDisabledHomeCatalogKeys(any()) } answers { disabledKeys.value = firstArg() }
            },
            experienceModeDataStore = mockk<ExperienceModeDataStore>(relaxed = true) {
                every { mode } returns flowOf(ExperienceMode.ADVANCED)
            },
            collectionsDataStore = mockk<CollectionsDataStore>(relaxed = true) {
                every { collections } returns flowOf(listOf(Collection(id = "saved", title = "Saved")))
            },
            addonRefreshSignal = AddonRefreshSignal(),
            profileManager = mockk<ProfileManager>(relaxed = true) {
                every { activeProfile } returns null
                every { activeProfileId } returns MutableStateFlow(1)
            },
            trackingAddonConsentController = mockk(relaxed = true),
            context = mockk<Context>(relaxed = true)
        )
        runCurrent()
        return vm
    }

    private fun postFromPhone(
        vm: AddonManagerViewModel,
        body: String,
        mode: AddonWebConfigMode = AddonWebConfigMode.FULL
    ) {
        vm.startQrMode(mode)
        val connection = URL("${vm.uiState.value.serverUrl}/api/addons").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.outputStream.use { it.write(body.toByteArray()) }
        assertEquals(200, connection.responseCode)
        connection.disconnect()
    }

    /** Runs to the end of the confirmation, which also stops the server. */
    private fun TestScope.confirm(vm: AddonManagerViewModel) {
        vm.confirmPendingChange()
        advanceUntilIdle()
    }

    private companion object {
        const val ADDON_URL = "https://anime.example"
        const val HIDDEN_CATALOG = "anime_series_popular"
        const val COLLECTION = "collection_saved"
    }
}
