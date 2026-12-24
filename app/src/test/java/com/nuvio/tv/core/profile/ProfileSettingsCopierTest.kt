package com.nuvio.tv.core.profile

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileSettingsCopierTest {
    private val themeKey = stringPreferencesKey("selected_theme")
    private val posterWidthKey = intPreferencesKey("poster_card_width_dp")
    private val heroKey = booleanPreferencesKey("hero_section_enabled")
    private val subtitleSizeKey = intPreferencesKey("subtitle_size")
    private val chaptersKey = booleanPreferencesKey("exo_chapters_enabled")
    private val tunnelingKey = booleanPreferencesKey("tunneling_enabled")
    private val animeSkipIdKey = stringPreferencesKey("animeskip_client_id")

    private val stores = mutableMapOf<Pair<Int, String>, TestPreferencesStore>()
    private val factory = mockk<ProfileDataStoreFactory> {
        every { get(any(), any()) } answers {
            stores.getOrPut(firstArg<Int>() to secondArg<String>()) { TestPreferencesStore() }
        }
    }
    private val profileManager = mockk<ProfileManager> {
        every { profiles } returns MutableStateFlow(
            listOf(UserProfile(1, "Main", "#1E88E5"), UserProfile(2, "Mika", "#E91E63"))
        )
    }
    private val copier = ProfileSettingsCopier(profileManager, factory)

    private fun store(profileId: Int, feature: String): TestPreferencesStore =
        stores.getOrPut(profileId to feature) { TestPreferencesStore() }

    private fun seed(profileId: Int, feature: String, preferences: Preferences) {
        stores[profileId to feature] = TestPreferencesStore(preferences)
    }

    private fun seedTwoProfiles() {
        seed(1, "theme_settings", preferencesOf(themeKey to "OCEAN"))
        seed(1, "layout_settings", preferencesOf(posterWidthKey to 140, heroKey to false))
        seed(1, "player_settings", preferencesOf(subtitleSizeKey to 24, chaptersKey to true))

        seed(2, "theme_settings", preferencesOf(themeKey to "CRIMSON"))
        seed(2, "layout_settings", preferencesOf(posterWidthKey to 110, heroKey to true))
        seed(2, "player_settings", preferencesOf(subtitleSizeKey to 16, tunnelingKey to true))
    }

    private fun snapshot(): Map<Pair<Int, String>, Preferences> = stores.mapValues { it.value.value }

    @Test
    fun `copy makes the target's theme layout and player settings equal the source's`() = runTest {
        seedTwoProfiles()
        val sourceBefore = stores.filterKeys { it.first == 1 }.mapValues { it.value.value }

        val result = copier.copy(1, 2)

        assertTrue(result.isSuccess)
        assertEquals(preferencesOf(themeKey to "OCEAN"), store(2, "theme_settings").value)
        assertEquals(preferencesOf(posterWidthKey to 140, heroKey to false), store(2, "layout_settings").value)
        val targetPlayer = store(2, "player_settings").value
        assertEquals(24, targetPlayer[subtitleSizeKey])
        assertEquals(true, targetPlayer[chaptersKey])
        // Device-specific player settings stay with the target profile.
        assertEquals(true, targetPlayer[tunnelingKey])
        assertEquals(
            sourceBefore,
            stores.filterKeys { it.first == 1 && it in sourceBefore.keys }.mapValues { it.value.value }
        )
    }

    @Test
    fun `copy onto the same profile fails and changes nothing`() = runTest {
        seedTwoProfiles()
        val before = snapshot()

        val result = copier.copy(2, 2)

        assertTrue(result.isFailure)
        assertEquals(before, snapshot().filterKeys { it in before.keys })
        assertEquals(before.keys, snapshot().filterValues { it.asMap().isNotEmpty() }.keys)
    }

    @Test
    fun `copy to a profile that does not exist fails and changes nothing`() = runTest {
        seedTwoProfiles()
        val before = snapshot()

        val result = copier.copy(1, 9)

        assertTrue(result.isFailure)
        assertEquals(before, snapshot().filterKeys { it in before.keys })
        assertTrue(stores.keys.none { it.first == 9 && stores.getValue(it).value.asMap().isNotEmpty() })
    }

    @Test
    fun `copy from a profile that does not exist fails and changes nothing`() = runTest {
        seedTwoProfiles()
        val before = snapshot()

        val result = copier.copy(9, 2)

        assertTrue(result.isFailure)
        assertEquals(before, snapshot().filterKeys { it in before.keys })
    }

    @Test
    fun `copy with provider credentials copies the stored credential into an empty target`() = runTest {
        seedTwoProfiles()
        seed(1, "animeskip_settings", preferencesOf(animeSkipIdKey to "source-client"))

        val result = copier.copy(1, 2, copyProviderCredentials = true)

        assertTrue(result.isSuccess)
        assertEquals("source-client", store(2, "animeskip_settings").value[animeSkipIdKey])
        assertEquals("source-client", store(1, "animeskip_settings").value[animeSkipIdKey])
    }

    @Test
    fun `copy without provider credentials leaves the target's credential untouched`() = runTest {
        seedTwoProfiles()
        seed(1, "animeskip_settings", preferencesOf(animeSkipIdKey to "source-client"))
        seed(2, "animeskip_settings", preferencesOf(animeSkipIdKey to "target-client"))

        val result = copier.copy(1, 2, copyProviderCredentials = false)

        assertTrue(result.isSuccess)
        assertEquals("target-client", store(2, "animeskip_settings").value[animeSkipIdKey])
    }

    @Test
    fun `copy without provider credentials does not fill an empty target credential`() = runTest {
        seedTwoProfiles()
        seed(1, "animeskip_settings", preferencesOf(animeSkipIdKey to "source-client"))

        val result = copier.copy(1, 2, copyProviderCredentials = false)

        assertTrue(result.isSuccess)
        assertNull(store(2, "animeskip_settings").value[animeSkipIdKey])
    }

    @Test
    fun `copy keeps the discover location rules and the target's catalog keys`() = runTest {
        val discover = stringPreferencesKey("discover_location")
        val lastNonOff = stringPreferencesKey("last_non_off_discover_location")
        val legacy = booleanPreferencesKey("search_discover_enabled")
        val order = stringPreferencesKey("home_catalog_order_keys")
        val oldDisabled = stringSetPreferencesKey("disabled_home_catalog_keys")

        // A source with only the legacy switch keeps the location the target already uses.
        seed(1, "layout_settings", preferencesOf(legacy to true, order to "source-order"))
        seed(2, "layout_settings", preferencesOf(discover to "IN_SIDEBAR", order to "target-order", oldDisabled to setOf("a")))
        assertTrue(copier.copy(1, 2).isSuccess)
        assertEquals(
            preferencesOf(
                discover to "IN_SIDEBAR",
                lastNonOff to "IN_SIDEBAR",
                order to "target-order",
                // An old set-typed catalog key is rewritten as the JSON string it is read as.
                stringPreferencesKey("disabled_home_catalog_keys") to "[\"a\"]"
            ),
            store(2, "layout_settings").value
        )

        // The legacy switch is never carried over, on or off.
        seed(1, "layout_settings", preferencesOf(legacy to false))
        seed(2, "layout_settings", preferencesOf(discover to "IN_SIDEBAR"))
        assertTrue(copier.copy(1, 2).isSuccess)
        assertEquals(
            preferencesOf(discover to "IN_SIDEBAR", lastNonOff to "IN_SIDEBAR"),
            store(2, "layout_settings").value
        )

        // A source with a location passes it on; OFF leaves the last used one alone.
        seed(1, "layout_settings", preferencesOf(discover to "OFF"))
        seed(2, "layout_settings", preferencesOf(discover to "IN_SIDEBAR", lastNonOff to "IN_SIDEBAR"))
        assertTrue(copier.copy(1, 2).isSuccess)
        assertEquals(
            preferencesOf(discover to "OFF", lastNonOff to "IN_SIDEBAR"),
            store(2, "layout_settings").value
        )

        // A source without any discover setting leaves the target's location.
        seed(1, "layout_settings", preferencesOf(heroKey to true))
        seed(2, "layout_settings", preferencesOf(discover to "IN_SEARCH"))
        assertTrue(copier.copy(1, 2).isSuccess)
        assertEquals(
            preferencesOf(heroKey to true, discover to "IN_SEARCH", lastNonOff to "IN_SEARCH"),
            store(2, "layout_settings").value
        )
    }
}
