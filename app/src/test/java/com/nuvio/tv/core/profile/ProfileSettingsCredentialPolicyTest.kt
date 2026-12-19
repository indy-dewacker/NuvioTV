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
    fun `profile settings sync carries no tmdb or trailer features`() {
        assertFalse("tmdb_settings" in profileSettingsSyncedFeatures)
        assertFalse("trailer_settings" in profileSettingsSyncedFeatures)
    }

    @Test
    fun `layout keys of removed trailer rating and poster features stay out of the blob`() {
        listOf(
            "focused_poster_backdrop_trailer_enabled",
            "card_depth_trailers_enabled",
            "detail_page_trailer_button_enabled",
            "home_imdb_ratings_visibility",
            "detail_imdb_ratings_visibility",
            "custom_poster_url_pattern",
            "custom_poster_enabled_screens"
        ).forEach {
            assertTrue(it, shouldExcludePreferenceFromProfileSettingsSync("layout_settings", it))
        }
        assertFalse(shouldExcludePreferenceFromProfileSettingsSync("layout_settings", "poster_card_width_dp"))
    }
}
