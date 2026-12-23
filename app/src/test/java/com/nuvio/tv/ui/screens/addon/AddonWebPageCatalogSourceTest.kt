package com.nuvio.tv.ui.screens.addon

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.R
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.AddonWebConfigMode
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.collection.FolderDetailViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNoException
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Runs the phone page's own script in Node against the real config server, then confirms on the TV.
 * Skipped where Node is not installed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AddonWebPageCatalogSourceTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val addons = listOf(
        addon("org.my_addon", "My Addon", catalog("movie", "top", "Top")),
        addon(
            "org.addon",
            "Addon",
            catalog("movie", "top_rated", "Top rated"),
            catalog("my_type", "top", "Typed top"),
            catalog("movie", "a::b", "Colons")
        )
    )
    private val addonRepository = mockk<AddonRepository>(relaxed = true) {
        every { getInstalledAddons() } returns flowOf(addons)
    }
    private val context = mockk<Context>(relaxed = true) {
        every { getString(R.string.type_movie) } returns "Movie"
        every { getString(R.string.web_source_added) } returns "Added"
    }
    private val profileManager = mockk<ProfileManager>(relaxed = true) {
        every { activeProfile } returns null
        every { activeProfileId } returns MutableStateFlow(1)
        every { profiles } returns MutableStateFlow(emptyList())
    }
    private val stores = ConcurrentHashMap<String, TestPreferencesStore>()
    private val storeFactory = mockk<ProfileDataStoreFactory> {
        every { get(any(), any()) } answers { stores.getOrPut(secondArg()) { TestPreferencesStore() } }
    }
    private val layoutPreferences = LayoutPreferenceDataStore(storeFactory, profileManager)
    private val collections = CollectionsDataStore(context, storeFactory, profileManager)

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
    fun `the page state carries the ids of a catalog next to its unchanged key`() = runTest {
        val vm = startedViewModel()

        val state = try {
            JsonParser.parseString(URL("${vm.uiState.value.serverUrl}/api/state").readText()).asJsonObject
        } finally {
            vm.stopQrMode()
        }

        val catalog = state.getAsJsonArray("catalogs").map { it.asJsonObject }
            .single { it.string("catalogName") == "Top" }
        assertEquals("org.my_addon", catalog.string("addonId"))
        assertEquals("top", catalog.string("catalogId"))
        assertEquals("movie", catalog.string("type"))
        assertEquals("org.my_addon_movie_top", catalog.string("key"))
    }

    @Test
    fun `a catalog of an addon id with an underscore is added, labelled and loaded`() = runTest {
        val result = addFromPhone("Top - Movie (My Addon)")

        assertEquals(PageResult(listOf("Top - Movie (My Addon)"), listOf("Top - Movie (My Addon)")), result)
        assertEquals(listOf(source("org.my_addon", "movie", "top")), savedSources())

        val folder = folderViewModel()
        advanceUntilIdle()
        val tab = folder.uiState.value.tabs.single()
        assertEquals(null, tab.error)
        assertEquals(listOf("tt1"), tab.catalogRow?.items?.map { it.id })
    }

    @Test
    fun `a catalog id with an underscore is kept whole`() = runTest {
        val result = addFromPhone("Top rated - Movie (Addon)")

        assertEquals(PageResult(listOf("Top rated - Movie (Addon)"), listOf("Top rated - Movie (Addon)")), result)
        assertEquals(listOf(source("org.addon", "movie", "top_rated")), savedSources())
    }

    @Test
    fun `a type with an underscore is kept whole`() = runTest {
        val result = addFromPhone("Typed top - My_type (Addon)")

        assertEquals(PageResult(listOf("Typed top - My_type (Addon)"), listOf("Typed top - My_type (Addon)")), result)
        assertEquals(listOf(source("org.addon", "my_type", "top")), savedSources())
    }

    @Test
    fun `a catalog id with a double colon is kept whole`() = runTest {
        val result = addFromPhone("Colons - Movie (Addon)")

        assertEquals(PageResult(listOf("Colons - Movie (Addon)"), listOf("Colons - Movie (Addon)")), result)
        assertEquals(listOf(source("org.addon", "movie", "a::b")), savedSources())
    }

    @Test
    fun `adding a source keeps the saved catalog order and hidden catalogs`() = runTest {
        val order = listOf(
            "org.addon_movie_a::b",
            "org.my_addon_movie_top",
            "collection_saved",
            "org.addon_my_type_top",
            "org.addon_movie_top_rated"
        )
        layoutPreferences.setHomeCatalogOrderKeys(order)
        layoutPreferences.setDisabledHomeCatalogKeys(listOf("org.my_addon_movie_top"))

        addFromPhone("Top rated - Movie (Addon)")

        assertEquals(listOf(source("org.addon", "movie", "top_rated")), savedSources())
        assertEquals(order, layoutPreferences.homeCatalogOrderKeys.first())
        assertEquals(listOf("org.my_addon_movie_top"), layoutPreferences.disabledHomeCatalogKeys.first())
    }

    /** Adds the catalog to the folder on the phone page, saves, and confirms on the TV. */
    private suspend fun TestScope.addFromPhone(label: String): PageResult {
        val vm = startedViewModel()
        try {
            val output = runPage(vm.uiState.value.serverUrl.orEmpty(), label)
            vm.confirmPendingChange()
            advanceUntilIdle()
            return Gson().fromJson(output, PageResult::class.java)
        } finally {
            vm.stopQrMode()
        }
    }

    private fun runPage(serverUrl: String, label: String): String {
        val driver = File(requireNotNull(javaClass.getResource("/addon-web-page-driver.mjs")).toURI())
        val process = try {
            ProcessBuilder("node", driver.path, serverUrl, label).redirectErrorStream(true).start()
        } catch (e: IOException) {
            assumeNoException("Node is not installed", e)
            throw e
        }
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        return output
    }

    private suspend fun TestScope.startedViewModel(): AddonManagerViewModel {
        collections.setCollections(
            listOf(
                Collection(
                    id = "saved",
                    title = "Saved",
                    folders = listOf(CollectionFolder(id = "folder", title = "Folder"))
                )
            )
        )
        val vm = AddonManagerViewModel(
            addonRepository = addonRepository,
            layoutPreferenceDataStore = layoutPreferences,
            experienceModeDataStore = mockk<ExperienceModeDataStore>(relaxed = true) {
                every { mode } returns flowOf(ExperienceMode.ADVANCED)
            },
            collectionsDataStore = collections,
            addonRefreshSignal = AddonRefreshSignal(),
            profileManager = profileManager,
            trackingAddonConsentController = mockk(relaxed = true),
            context = context
        )
        advanceUntilIdle()
        vm.startQrMode(AddonWebConfigMode.FULL)
        return vm
    }

    private suspend fun savedSources() =
        collections.getCurrentCollections().single().folders.single().sources

    private fun folderViewModel() = FolderDetailViewModel(
        appContext = context,
        savedStateHandle = SavedStateHandle(mapOf("collectionId" to "saved", "folderId" to "folder")),
        collectionsDataStore = collections,
        addonRepository = addonRepository,
        catalogRepository = mockk<CatalogRepository> {
            every {
                getCatalog("https://org.my_addon", "org.my_addon", any(), "top", any(), "movie", any(), any(), any(), any())
            } returns flowOf(NetworkResult.Success(TOP_ROW))
        },
        layoutPreferenceDataStore = layoutPreferences,
        watchProgressRepository = mockk<WatchProgressRepository>(relaxed = true) {
            every { observeWatchedMovieIds() } returns flowOf(emptySet())
        },
        watchedSeriesStateHolder = mockk<WatchedSeriesStateHolder>(relaxed = true) {
            every { fullyWatchedSeriesIds } returns MutableStateFlow(emptySet())
        }
    )

    private data class PageResult(val rows: List<String>, val added: List<String>)

    private companion object {
        val TOP_ROW = CatalogRow(
            addonId = "org.my_addon",
            addonName = "My Addon",
            addonBaseUrl = "https://org.my_addon",
            catalogId = "top",
            catalogName = "Top",
            type = ContentType.MOVIE,
            items = listOf(
                MetaPreview(
                    id = "tt1",
                    type = ContentType.MOVIE,
                    name = "First",
                    poster = null,
                    posterShape = PosterShape.POSTER,
                    background = null,
                    logo = null,
                    description = null,
                    releaseInfo = null,
                    genres = emptyList()
                )
            )
        )

        fun JsonObject.string(name: String): String? = get(name)?.asString

        fun source(addonId: String, type: String, catalogId: String) =
            AddonCatalogCollectionSource(addonId = addonId, type = type, catalogId = catalogId)

        fun catalog(type: String, id: String, name: String) =
            CatalogDescriptor(type = ContentType.fromString(type), rawType = type, id = id, name = name)

        fun addon(id: String, name: String, vararg catalogs: CatalogDescriptor) = Addon(
            id = id,
            name = name,
            version = "1.0.0",
            description = null,
            logo = null,
            baseUrl = "https://$id",
            catalogs = catalogs.toList(),
            types = emptyList(),
            resources = emptyList()
        )
    }
}
