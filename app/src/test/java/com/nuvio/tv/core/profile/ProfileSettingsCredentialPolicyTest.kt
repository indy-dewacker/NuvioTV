package com.nuvio.tv.core.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileSettingsCredentialPolicyTest {
    @Test
    fun `non tracker credentials are excluded from profile settings blobs`() {
        assertTrue(shouldExcludePreferenceFromProfileSettingsSync("animeskip_settings", "animeskip_client_id"))
    }

    @Test
    fun `non credential settings remain in their existing sync surfaces`() {
        assertFalse(shouldExcludePreferenceFromProfileSettingsSync("animeskip_settings", "animeskip_enabled"))
    }

    @Test
    fun `profile settings sync carries no plugin or debrid settings`() {
        assertFalse("plugin_settings" in profileSettingsSyncedFeatures)
        assertFalse("debrid_settings" in profileSettingsSyncedFeatures)
        assertTrue("animeskip_settings" in profileSettingsSyncedFeatures)
    }

    @Test
    fun `show chapters syncs while device specific player settings stay local`() {
        assertFalse(shouldExcludePreferenceFromProfileSettingsSync("player_settings", "exo_chapters_enabled"))
        assertTrue(shouldExcludePreferenceFromProfileSettingsSync("player_settings", "tunneling_enabled"))
    }

    @Test
    fun `4k trailers stay on the device while other trailer settings sync`() {
        assertTrue(shouldExcludePreferenceFromProfileSettingsSync("trailer_settings", "trailer_allow_4k"))
        assertFalse(shouldExcludePreferenceFromProfileSettingsSync("trailer_settings", "trailer_enabled"))
    }
}
