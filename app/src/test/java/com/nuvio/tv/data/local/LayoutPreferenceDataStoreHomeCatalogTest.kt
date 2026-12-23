package com.nuvio.tv.data.local

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutPreferenceDataStoreHomeCatalogTest {
    // One set of DataStores outlives the store instances, as the files on disk outlive an app restart.
    // Concurrent: the store's eager flows ask for a DataStore from their own IO scope.
    private val stores = ConcurrentHashMap<Pair<Int, String>, TestPreferencesStore>()
    private val factory = mockk<ProfileDataStoreFactory> {
        every { get(any(), any()) } answers {
            stores.computeIfAbsent(firstArg<Int>() to secondArg<String>()) { TestPreferencesStore() }
        }
    }
    private val profiles = mockk<ProfileManager> {
        every { activeProfileId } returns MutableStateFlow(1)
        every { this@mockk.profiles } returns MutableStateFlow(emptyList<UserProfile>())
    }

    private fun store() = LayoutPreferenceDataStore(factory, profiles)

    @Test
    fun `reordered and hidden home catalogs survive a restart`() = runTest {
        val movies = catalogRowLegacyKey("aio-metadata", "movie", "top")
        val series = catalogRowLegacyKey("aio-metadata", "series", "latest")
        val collection = "collection_col-1"
        val before = store()
        before.setHomeCatalogOrderKeys(listOf(series, collection, movies))
        before.setDisabledHomeCatalogKeys(listOf(movies))

        val after = store()

        assertEquals(listOf(series, collection, movies), after.homeCatalogOrderKeys.first())
        assertEquals(listOf(movies), after.disabledHomeCatalogKeys.first())
    }

    @Test
    fun `showing a hidden catalog again survives a restart`() = runTest {
        val movies = catalogRowLegacyKey("aio-metadata", "movie", "top")
        store().setDisabledHomeCatalogKeys(listOf(movies))
        store().setDisabledHomeCatalogKeys(emptyList())

        assertEquals(emptyList<String>(), store().disabledHomeCatalogKeys.first())
    }

    @Test
    fun `home catalog keys keep their stored format`() {
        assertEquals("aio-metadata_series_series-list", catalogRowLegacyKey("aio-metadata", "Series", "series-list"))
        assertEquals(
            "https://example.com/manifest.json_series_series-list_Series",
            homeLegacyDisabledCatalogKey("https://example.com/manifest.json", "Series", "series-list", "Series")
        )
    }
}
