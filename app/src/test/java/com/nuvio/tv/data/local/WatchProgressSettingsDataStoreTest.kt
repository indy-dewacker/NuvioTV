package com.nuvio.tv.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchProgressSettingsDataStoreTest {
    private class MemoryPreferences : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val activeProfile = MutableStateFlow(1)
    private val stores = java.util.concurrent.ConcurrentHashMap<Pair<Int, String>, MemoryPreferences>()
    private val factory = mockk<ProfileDataStoreFactory> {
        every { get(any(), any()) } answers {
            stores.computeIfAbsent(firstArg<Int>() to secondArg<String>()) { MemoryPreferences() }
        }
    }
    private val profiles = mockk<ProfileManager> {
        every { activeProfileId } returns this@WatchProgressSettingsDataStoreTest.activeProfile
    }

    private fun store() = WatchProgressSettingsDataStore(factory, profiles)

    @Test
    fun `defaults on a profile with no stored values`() = runTest {
        val store = store()
        assertEquals(60, store.continueWatchingDaysCap.first())
        assertEquals(emptySet<String>(), store.dismissedNextUpKeys.first())
        assertEquals(true, store.showUnairedNextUp.first())
        assertEquals(true, store.nextUpFromFurthestEpisode.first())
    }

    @Test
    fun `a legacy trakt_settings file with non-default values is never read`() = runTest {
        stores.computeIfAbsent(1 to "trakt_settings") { MemoryPreferences() }.updateData { prefs ->
            prefs.toMutablePreferences().apply {
                this[androidx.datastore.preferences.core.intPreferencesKey("continue_watching_days_cap")] = 120
                this[androidx.datastore.preferences.core.stringSetPreferencesKey("dismissed_next_up_keys")] = setOf("tt9")
                this[androidx.datastore.preferences.core.booleanPreferencesKey("show_unaired_next_up")] = false
                this[androidx.datastore.preferences.core.booleanPreferencesKey("next_up_from_furthest_episode")] = false
            }
        }
        val store = store()
        assertEquals(60, store.continueWatchingDaysCap.first())
        assertEquals(emptySet<String>(), store.dismissedNextUpKeys.first())
        assertEquals(true, store.showUnairedNextUp.first())
        assertEquals(true, store.nextUpFromFurthestEpisode.first())
    }

    @Test
    fun `days cap writes are read back, clamped, and isolated per profile`() = runTest {
        val store = store()
        store.setContinueWatchingDaysCap(90)
        assertEquals(90, store.continueWatchingDaysCap.first())
        store.setContinueWatchingDaysCap(0)
        assertEquals(0, store.continueWatchingDaysCap.first())
        store.setContinueWatchingDaysCap(3)
        assertEquals(7, store.continueWatchingDaysCap.first())
        store.setContinueWatchingDaysCap(9999)
        assertEquals(365, store.continueWatchingDaysCap.first())
        activeProfile.value = 2
        assertEquals(60, store.continueWatchingDaysCap.first())
        activeProfile.value = 1
        assertEquals(365, store.continueWatchingDaysCap.first())
    }

    @Test
    fun `dismissed keys persist across store recreation, normalize, remove and clear`() = runTest {
        store().addDismissedNextUpKey("tt1|1|2")
        store().addDismissedNextUpKey("mal:5")
        store().addDismissedNextUpKey("  ")
        assertEquals(setOf("tt1", "mal:5"), store().dismissedNextUpKeys.first())

        store().removeDismissedNextUpKeysForContent("tt1")
        assertEquals(setOf("mal:5"), store().dismissedNextUpKeys.first())

        store().clearDismissedNextUpKeys()
        assertEquals(emptySet<String>(), store().dismissedNextUpKeys.first())
    }

    @Test
    fun `dismissed keys are isolated per profile`() = runTest {
        val store = store()
        store.addDismissedNextUpKey("tt1")
        activeProfile.value = 2
        assertEquals(emptySet<String>(), store.dismissedNextUpKeys.first())
        store.addDismissedNextUpKey("tt2")
        activeProfile.value = 1
        assertEquals(setOf("tt1"), store.dismissedNextUpKeys.first())
    }

    @Test
    fun `show unaired next up writes are read back and isolated per profile`() = runTest {
        val store = store()
        store.setShowUnairedNextUp(false)
        assertEquals(false, store.showUnairedNextUp.first())
        activeProfile.value = 2
        assertEquals(true, store.showUnairedNextUp.first())
    }

    @Test
    fun `next up from furthest episode writes are read back and isolated per profile`() = runTest {
        val store = store()
        store.setNextUpFromFurthestEpisode(false)
        assertEquals(false, store.nextUpFromFurthestEpisode.first())
        activeProfile.value = 2
        assertEquals(true, store.nextUpFromFurthestEpisode.first())
    }
}
