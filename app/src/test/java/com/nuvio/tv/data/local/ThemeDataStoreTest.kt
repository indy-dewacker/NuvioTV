package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.AppTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeDataStoreTest {
    private val themeKey = stringPreferencesKey("selected_theme")

    private fun storeWith(savedTheme: String?): Pair<ThemeDataStore, TestPreferencesStore> {
        val prefs = if (savedTheme == null) TestPreferencesStore() else TestPreferencesStore(preferencesOf(themeKey to savedTheme))
        val factory = mockk<ProfileDataStoreFactory> {
            every { get(1, "theme_settings") } returns prefs
        }
        val profiles = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(1)
        }
        return ThemeDataStore(factory, profiles) to prefs
    }

    @Test
    fun `a removed supporter theme reads as White and stays stored`() = runTest {
        val (store, prefs) = storeWith("GOLD")

        assertEquals(AppTheme.WHITE, store.selectedTheme.first())
        assertEquals("GOLD", prefs.value[themeKey])
    }

    @Test
    fun `the removed custom theme reads as White`() = runTest {
        val (store, prefs) = storeWith("CUSTOM")

        assertEquals(AppTheme.WHITE, store.selectedTheme.first())
        assertEquals("CUSTOM", prefs.value[themeKey])
    }

    @Test
    fun `an unknown theme reads as White`() = runTest {
        val (store, _) = storeWith("NOT_A_THEME")

        assertEquals(AppTheme.WHITE, store.selectedTheme.first())
    }

    @Test
    fun `no saved theme reads as White`() = runTest {
        val (store, _) = storeWith(null)

        assertEquals(AppTheme.WHITE, store.selectedTheme.first())
    }

    @Test
    fun `a remaining theme reads as itself`() = runTest {
        val (store, _) = storeWith("CRIMSON")

        assertEquals(AppTheme.CRIMSON, store.selectedTheme.first())
    }

    @Test
    fun `the picker order is White then the colour themes`() {
        assertEquals(
            listOf(
                AppTheme.WHITE, AppTheme.CRIMSON, AppTheme.OCEAN, AppTheme.VIOLET,
                AppTheme.EMERALD, AppTheme.AMBER, AppTheme.ROSE
            ),
            AppTheme.pickerOrder
        )
    }
}
