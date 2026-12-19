package com.nuvio.tv.core.profile

import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ProfileSettingsCopier"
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

internal fun encodePreferenceValue(rawValue: Any?): JsonObject? {
    return when (rawValue) {
        is String -> buildJsonObject {
            put("type", "string")
            put("value", rawValue)
        }
        is Boolean -> buildJsonObject {
            put("type", "boolean")
            put("value", rawValue)
        }
        is Int -> buildJsonObject {
            put("type", "int")
            put("value", rawValue)
        }
        is Long -> buildJsonObject {
            put("type", "long")
            put("value", rawValue)
        }
        is Float -> buildJsonObject {
            put("type", "float")
            put("value", rawValue)
        }
        is Double -> buildJsonObject {
            put("type", "double")
            put("value", rawValue)
        }
        is Set<*> -> {
            val allStrings = rawValue.all { it is String }
            if (!allStrings) return null
            buildJsonObject {
                put("type", "string_set")
                val values = rawValue.map { it as String }.sorted()
                put("value", JsonArray(values.map { JsonPrimitive(it) }))
            }
        }
        else -> null
    }
}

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

                val sourceFeatures = exportSettingsBlob(sourceProfileId).getValue("features").jsonObject
                importSettingsBlob(targetProfileId, sourceFeatures)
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

    internal suspend fun exportSettingsBlob(profileId: Int): JsonObject {
        val features = buildJsonObject {
            profileSettingsSyncedFeatures.forEach { feature ->
                val prefs = profileDataStoreFactory.get(profileId, feature).data.first()
                val serialized = buildJsonObject {
                    prefs.asMap().forEach { (key, rawValue) ->
                        if (shouldExcludePreferenceFromProfileSettingsSync(feature, key.name)) return@forEach
                        val encoded = encodePreferenceValue(rawValue) ?: return@forEach
                        put(key.name, encoded)
                    }
                }
                put(feature, serialized)
            }
        }

        return buildJsonObject {
            put("version", 1)
            put("features", features)
        }
    }

    internal suspend fun importSettingsBlob(profileId: Int, featuresJson: JsonObject) {
        profileSettingsSyncedFeatures.forEach { feature ->
            val featureJson = featuresJson[feature]?.jsonObject ?: return@forEach
            profileDataStoreFactory.get(profileId, feature).edit { mutablePrefs ->
                val preservedEntries = captureLocalOnlyPreferenceEntries(feature, mutablePrefs)
                val priorDiscoverLocation = if (feature == "layout_settings") {
                    mutablePrefs[stringPreferencesKey("discover_location")]
                } else null
                val priorLastNonOff = if (feature == "layout_settings") {
                    mutablePrefs[stringPreferencesKey("last_non_off_discover_location")]?.let {
                        runCatching { DiscoverLocation.valueOf(it) }.getOrNull()
                    }?.takeIf { it != DiscoverLocation.OFF }
                } else null

                mutablePrefs.clear()
                val hasWellFormedNewDiscoverKey = feature == "layout_settings" &&
                    extractDiscoverLocationString(featureJson) != null
                featureJson.forEach { (keyName, encodedValue) ->
                    if (shouldExcludePreferenceFromProfileSettingsSync(feature, keyName)) {
                        if (feature != "layout_settings" || keyName != "search_discover_enabled") return@forEach
                        if (!hasWellFormedNewDiscoverKey) {
                            val legacy = (encodedValue as? JsonObject)
                                ?.get("value")?.jsonPrimitive?.contentOrNull
                                ?.toBooleanStrictOrNull()
                            if (legacy != null) {
                                val translated = DiscoverLocation.fromLegacySearchDiscoverEnabled(legacy)
                                val priorLocation = priorDiscoverLocation?.let {
                                    runCatching { DiscoverLocation.valueOf(it) }.getOrNull()
                                }
                                val priorIsValidNonOff = priorLocation != null && priorLocation != DiscoverLocation.OFF
                                when {
                                    translated == DiscoverLocation.OFF ->
                                        mutablePrefs[stringPreferencesKey("discover_location")] = translated.name
                                    priorIsValidNonOff -> {}
                                    priorLastNonOff != null ->
                                        mutablePrefs[stringPreferencesKey("discover_location")] = priorLastNonOff.name
                                    else ->
                                        mutablePrefs[stringPreferencesKey("discover_location")] = translated.name
                                }
                            }
                        }
                        return@forEach
                    }
                    if (feature == "layout_settings" && keyName == "discover_location" && !hasWellFormedNewDiscoverKey) return@forEach
                    applyEncodedPreference(mutablePrefs, keyName, encodedValue)
                }

                restorePreferenceEntries(mutablePrefs, preservedEntries)
                if (feature == "layout_settings" && priorDiscoverLocation != null) {
                    val discoverKey = stringPreferencesKey("discover_location")
                    if (mutablePrefs[discoverKey] == null) {
                        mutablePrefs[discoverKey] = priorDiscoverLocation
                    }
                }
                if (feature == "layout_settings") {
                    val finalDiscover = mutablePrefs[stringPreferencesKey("discover_location")]?.let {
                        runCatching { DiscoverLocation.valueOf(it) }.getOrNull()
                    }
                    if (finalDiscover != null && finalDiscover != DiscoverLocation.OFF) {
                        mutablePrefs[stringPreferencesKey("last_non_off_discover_location")] =
                            finalDiscover.name
                    }
                }
            }
        }
    }

    private fun captureLocalOnlyPreferenceEntries(
        feature: String,
        mutablePrefs: MutablePreferences
    ): Map<Preferences.Key<*>, Any> {
        val keyNames = when (feature) {
            "layout_settings" -> catalogKeysExcludedFromProfileSettingsBlob + localOnlyLayoutProfileSettingsKeys
            PLAYER_SETTINGS_FEATURE -> localOnlyPlayerProfileSettingsKeys
            else -> credentialProfileSettingsKeys[feature].orEmpty()
        }
        if (keyNames.isEmpty()) return emptyMap()
        val entries = mutableMapOf<Preferences.Key<*>, Any>()
        keyNames.forEach { keyName ->
            val stringKey = stringPreferencesKey(keyName)
            runCatching { mutablePrefs[stringKey] }.getOrNull()?.let { entries[stringKey] = it }
            val booleanKey = booleanPreferencesKey(keyName)
            runCatching { mutablePrefs[booleanKey] }.getOrNull()?.let { entries[booleanKey] = it }
            val intKey = intPreferencesKey(keyName)
            runCatching { mutablePrefs[intKey] }.getOrNull()?.let { entries[intKey] = it }
            val longKey = longPreferencesKey(keyName)
            runCatching { mutablePrefs[longKey] }.getOrNull()?.let { entries[longKey] = it }
            val floatKey = floatPreferencesKey(keyName)
            runCatching { mutablePrefs[floatKey] }.getOrNull()?.let { entries[floatKey] = it }
            val doubleKey = doublePreferencesKey(keyName)
            runCatching { mutablePrefs[doubleKey] }.getOrNull()?.let { entries[doubleKey] = it }
            val stringSetKey = stringSetPreferencesKey(keyName)
            runCatching { mutablePrefs[stringSetKey] }.getOrNull()?.let { entries[stringSetKey] = it }
        }
        return entries
    }

    @Suppress("UNCHECKED_CAST")
    private fun restorePreferenceEntries(
        mutablePrefs: MutablePreferences,
        entries: Map<Preferences.Key<*>, Any>
    ) {
        val gson = com.google.gson.Gson()
        entries.forEach { (key, value) ->
            when (value) {
                is String -> mutablePrefs[key as Preferences.Key<String>] = value
                is Boolean -> mutablePrefs[key as Preferences.Key<Boolean>] = value
                is Int -> mutablePrefs[key as Preferences.Key<Int>] = value
                is Long -> mutablePrefs[key as Preferences.Key<Long>] = value
                is Float -> mutablePrefs[key as Preferences.Key<Float>] = value
                is Double -> mutablePrefs[key as Preferences.Key<Double>] = value
                is Set<*> -> {
                    if (value.all { it is String }) {
                        // Catalog keys should be stored as JSON strings, not Sets.
                        // Convert to prevent ClassCastException on read.
                        if (key.name in catalogKeysExcludedFromProfileSettingsBlob) {
                            val jsonValue = gson.toJson((value as Set<String>).toList())
                            mutablePrefs[stringPreferencesKey(key.name)] = jsonValue
                        } else {
                            mutablePrefs[key as Preferences.Key<Set<String>>] = value as Set<String>
                        }
                    }
                }
            }
        }
    }

    private fun applyEncodedPreference(
        mutablePrefs: MutablePreferences,
        keyName: String,
        encodedValue: JsonElement
    ) {
        val obj = encodedValue as? JsonObject ?: return
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return
        val value = obj["value"] ?: JsonNull

        when (type) {
            "string" -> {
                val parsed = value.jsonPrimitive.contentOrNull ?: return
                mutablePrefs[stringPreferencesKey(keyName)] = parsed
            }
            "boolean" -> {
                val parsed = value.jsonPrimitive.contentOrNull?.toBooleanStrictOrNull() ?: return
                mutablePrefs[booleanPreferencesKey(keyName)] = parsed
            }
            "int" -> {
                val parsed = value.jsonPrimitive.intOrNull ?: return
                mutablePrefs[intPreferencesKey(keyName)] = parsed
            }
            "long" -> {
                val parsed = value.jsonPrimitive.longOrNull ?: return
                mutablePrefs[longPreferencesKey(keyName)] = parsed
            }
            "float" -> {
                val parsed = value.jsonPrimitive.floatOrNull ?: return
                mutablePrefs[floatPreferencesKey(keyName)] = parsed
            }
            "double" -> {
                val parsed = value.jsonPrimitive.doubleOrNull ?: return
                mutablePrefs[doublePreferencesKey(keyName)] = parsed
            }
            "string_set" -> {
                val parsed = value.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.toSet()
                mutablePrefs[stringSetPreferencesKey(keyName)] = parsed
            }
        }
    }
}

internal fun extractDiscoverLocationString(featureJson: JsonObject): String? {
    val encoded = featureJson["discover_location"] as? JsonObject ?: return null
    val type = encoded["type"]?.jsonPrimitive?.contentOrNull
    if (type != "string") return null
    return encoded["value"]?.jsonPrimitive?.contentOrNull
}
