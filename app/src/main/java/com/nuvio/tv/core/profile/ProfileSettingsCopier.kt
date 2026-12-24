package com.nuvio.tv.core.profile

import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.nuvio.tv.data.local.AmbientModeDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.StreamBadgeSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.domain.model.DiscoverLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ProfileSettingsCopier"
private const val LAYOUT_SETTINGS_FEATURE = "layout_settings"
private const val PLAYER_SETTINGS_FEATURE = "player_settings"

private val catalogKeysExcludedFromProfileSettingsBlob = setOf(
    "home_catalog_order_keys",
    "disabled_home_catalog_keys",
    "custom_catalog_titles"
)

internal val localOnlyLayoutProfileSettingsKeys = setOf(
    "last_non_off_discover_location"
)

private val localOnlyPlayerProfileSettingsKeys = setOf(
    "player_preference",
    "internal_player_engine",
    "auto_switch_internal_player_on_error",
    "use_libass",
    "libass_render_type",
    "decoder_priority",
    "downmix_enabled",
    "audio_output_channels",
    "maintain_original_audio_on_downmix",
    "downmix_lfe_level",
    "downmix_normalization_enabled",
    "tunneling_enabled",
    "force_optical_passthrough",
    "audio_amplification_db",
    "center_mix_level_db",
    "night_mode",
    "persist_audio_amplification",
    "remember_audio_delay_per_device",
    "experimental_dv5_to_dv81_enabled",
    "experimental_dv7_to_dv81_preserve_mapping_enabled",
    "dv7_handling_mode",
    "map_dv7_to_hevc",
    "dv7_libdovi_mode_override",
    "strip_hdr10plus_sei",
    "chapter_title_enabled",
    "mpv_hardware_decode_mode",
    "frame_rate_matching",
    "frame_rate_matching_mode",
    "resolution_matching_enabled",
    "external_player_forward_subtitles",
    "external_player_send_skip_segments",
    "vod_cache_enabled",
    "vod_cache_size_mode",
    "vod_cache_size_mb",
    "use_parallel_connections",
    "buffer_engine_enabled",
    "parallel_network_enabled",
    "allow_large_target_buffer",
    "buffer_budget_managed",
    "parallel_connection_count",
    "parallel_chunk_size_mb",
    "parallel_chunk_size_kb",
    "enable_http2",
    "last_playback_diagnostics_json",
    "enable_buffer_logs",
    "resize_mode",
    "min_buffer_ms",
    "max_buffer_ms",
    "buffer_for_playback_ms",
    "buffer_for_playback_after_rebuffer_ms",
    "target_buffer_size_mb",
    "back_buffer_duration_ms",
    "retain_back_buffer_from_keyframe",
    "migration_load_control_defaults_aligned_done",
    "migration_load_control_defaults_retuned_done",
    "migration_load_control_min_buffer_retuned_done",
    "migration_vod_cache_split_done",
    "migration_back_buffer_duration_bumped_done",
    "migration_max_buffer_bumped_done",
    "migration_target_buffer_size_bumped_done",
    "migration_after_rebuffer_lowered_done",
    "migration_back_buffer_duration_reduced_done",
    "migration_target_buffer_size_reduced_done",
    "migration_allow_large_target_buffer_off_done",
    "migration_buffer_budget_managed_exo_done",
    "migration_vod_cache_back_buffer_zeroed_done",
    "nuvio_performance_mode_enabled"
)

// Layout keys of removed features (trailers, IMDb ratings, custom posters). Never uploaded and
// ignored when a downloaded payload still carries them; stored values are left untouched.
private val removedFeatureLayoutProfileSettingsKeys = setOf(
    "focused_poster_backdrop_trailer_enabled",
    "focused_poster_backdrop_trailer_muted",
    "focused_poster_trailer_continue_in_details",
    "focused_poster_backdrop_trailer_playback_target",
    "card_depth_trailers_enabled",
    "detail_page_trailer_button_enabled",
    "home_imdb_ratings_visibility",
    "detail_imdb_ratings_visibility",
    "custom_poster_url_pattern",
    "custom_poster_enabled_screens"
)

private val credentialProfileSettingsKeys = mapOf(
    "animeskip_settings" to setOf("animeskip_client_id")
)

internal fun shouldExcludePreferenceFromProfileSettingsSync(feature: String, keyName: String): Boolean {
    return when {
        feature == "layout_settings" && keyName in catalogKeysExcludedFromProfileSettingsBlob -> true
        feature == "layout_settings" && keyName in localOnlyLayoutProfileSettingsKeys -> true
        feature == "layout_settings" && keyName == "search_discover_enabled" -> true
        feature == "layout_settings" && keyName in removedFeatureLayoutProfileSettingsKeys -> true
        feature == PLAYER_SETTINGS_FEATURE && keyName in localOnlyPlayerProfileSettingsKeys -> true
        keyName in credentialProfileSettingsKeys[feature].orEmpty() -> true
        else -> false
    }
}

internal val profileSettingsSyncedFeatures = listOf(
    "theme_settings",
    "layout_settings",
    ExperienceModeDataStore.FEATURE,
    PLAYER_SETTINGS_FEATURE,
    StreamBadgeSettingsDataStore.FEATURE,
    WatchProgressSettingsDataStore.FEATURE,
    "animeskip_settings",
    "track_preference",
    AmbientModeDataStore.FEATURE
)

/**
 * Copies one profile's settings onto another profile on this device. Device-specific player and
 * trailer settings, catalog layout keys and provider credentials stay with the target profile;
 * credentials are copied only when asked, and only into empty slots.
 */
@Singleton
class ProfileSettingsCopier @Inject constructor(
    private val profileManager: ProfileManager,
    private val profileDataStoreFactory: ProfileDataStoreFactory
) {
    private val copyMutex = Mutex()

    suspend fun copy(
        sourceProfileId: Int,
        targetProfileId: Int,
        copyProviderCredentials: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        copyMutex.withLock {
            try {
                require(sourceProfileId != targetProfileId)
                require(profileManager.profiles.value.any { it.id == sourceProfileId })
                require(profileManager.profiles.value.any { it.id == targetProfileId })

                copySettings(sourceProfileId, targetProfileId)
                if (copyProviderCredentials) {
                    copyProviderCredentialsLocally(sourceProfileId, targetProfileId)
                }
                Log.d(TAG, "Copied profile settings from $sourceProfileId to $targetProfileId")
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy profile settings from $sourceProfileId to $targetProfileId", e)
                Result.failure(e)
            }
        }
    }

    internal suspend fun copyProviderCredentialsLocally(sourceProfileId: Int, targetProfileId: Int) {
        credentialProfileSettingsKeys.forEach { (feature, keyNames) ->
            val sourcePreferences = profileDataStoreFactory.get(sourceProfileId, feature).data.first()
            profileDataStoreFactory.get(targetProfileId, feature).edit { targetPreferences ->
                keyNames.forEach { keyName ->
                    val key = stringPreferencesKey(keyName)
                    val sourceValue = sourcePreferences[key]?.trim().orEmpty()
                    val targetValue = targetPreferences[key]?.trim().orEmpty()
                    if (sourceValue.isNotEmpty() && targetValue.isEmpty()) {
                        targetPreferences[key] = sourceValue
                    }
                }
            }
        }
    }

    private suspend fun copySettings(sourceProfileId: Int, targetProfileId: Int) {
        val sources = profileSettingsSyncedFeatures.associateWith { feature ->
            profileDataStoreFactory.get(sourceProfileId, feature).data.first().asMap()
        }
        sources.forEach { (feature, source) ->
            profileDataStoreFactory.get(targetProfileId, feature).edit { target ->
                replacePreferences(feature, source, target)
            }
        }
    }

    /** Makes [target] equal to [source], except for the keys that stay with the target profile. */
    @Suppress("UNCHECKED_CAST")
    private fun replacePreferences(
        feature: String,
        source: Map<Preferences.Key<*>, Any>,
        target: MutablePreferences
    ) {
        val localOnlyKeys = when (feature) {
            LAYOUT_SETTINGS_FEATURE -> catalogKeysExcludedFromProfileSettingsBlob + localOnlyLayoutProfileSettingsKeys
            PLAYER_SETTINGS_FEATURE -> localOnlyPlayerProfileSettingsKeys
            else -> credentialProfileSettingsKeys[feature].orEmpty()
        }
        val preserved = target.asMap().filterKeys { it.name in localOnlyKeys }
        val discoverKey = stringPreferencesKey("discover_location")
        val priorDiscoverLocation = if (feature == LAYOUT_SETTINGS_FEATURE) target[discoverKey] else null

        target.clear()
        source.forEach { (key, value) ->
            if (shouldExcludePreferenceFromProfileSettingsSync(feature, key.name)) return@forEach
            if (feature == LAYOUT_SETTINGS_FEATURE && key.name == discoverKey.name && value !is String) return@forEach
            target[key as Preferences.Key<Any>] = value
        }
        preserved.forEach { (key, value) ->
            if (value is Set<*> && key.name in catalogKeysExcludedFromProfileSettingsBlob) {
                // Catalog keys are read as JSON strings: an old set-typed value would throw on read.
                target[stringPreferencesKey(key.name)] = Gson().toJson(value.toList())
            } else {
                target[key as Preferences.Key<Any>] = value
            }
        }

        if (feature != LAYOUT_SETTINGS_FEATURE) return
        if (priorDiscoverLocation != null && target[discoverKey] == null) {
            target[discoverKey] = priorDiscoverLocation
        }
        val finalDiscover = target[discoverKey]?.let { runCatching { DiscoverLocation.valueOf(it) }.getOrNull() }
        if (finalDiscover != null && finalDiscover != DiscoverLocation.OFF) {
            target[stringPreferencesKey("last_non_off_discover_location")] = finalDiscover.name
        }
    }
}
