package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Profile-scoped settings for the Continue Watching row and Next Up. Starts at defaults: it never
 * reads any older settings file, so nothing is migrated.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class WatchProgressSettingsDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        const val FEATURE = "watch_progress_settings"
        const val CONTINUE_WATCHING_DAYS_CAP_ALL = 0
        const val DEFAULT_CONTINUE_WATCHING_DAYS_CAP = 60
        const val MIN_CONTINUE_WATCHING_DAYS_CAP = 7
        const val MAX_CONTINUE_WATCHING_DAYS_CAP = 365
        const val DEFAULT_SHOW_UNAIRED_NEXT_UP = true
        const val DEFAULT_NEXT_UP_FROM_FURTHEST_EPISODE = true
    }

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    private val continueWatchingDaysCapKey = intPreferencesKey("continue_watching_days_cap")
    private val dismissedNextUpKeysKey = stringSetPreferencesKey("dismissed_next_up_keys")
    private val showUnairedNextUpKey = booleanPreferencesKey("show_unaired_next_up")
    private val nextUpFromFurthestEpisodeKey = booleanPreferencesKey("next_up_from_furthest_episode")
    private val ratingSourceKey = stringPreferencesKey("rating_source")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val continueWatchingDaysCap: Flow<Int> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            normalizeContinueWatchingDaysCap(
                prefs[continueWatchingDaysCapKey] ?: DEFAULT_CONTINUE_WATCHING_DAYS_CAP
            )
        }
    }

    val dismissedNextUpKeys: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            (prefs[dismissedNextUpKeysKey] ?: emptySet()).mapTo(mutableSetOf()) { it.substringBefore("|") }
        }
    }

    val showUnairedNextUp: Flow<Boolean> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[showUnairedNextUpKey] ?: DEFAULT_SHOW_UNAIRED_NEXT_UP
        }
    }

    val nextUpFromFurthestEpisode: Flow<Boolean> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[nextUpFromFurthestEpisodeKey] ?: DEFAULT_NEXT_UP_FROM_FURTHEST_EPISODE
        }
    }

    suspend fun setContinueWatchingDaysCap(days: Int) {
        store().edit { prefs ->
            prefs[continueWatchingDaysCapKey] = normalizeContinueWatchingDaysCap(days)
        }
    }

    private fun normalizeContinueWatchingDaysCap(days: Int): Int =
        if (days == CONTINUE_WATCHING_DAYS_CAP_ALL) {
            CONTINUE_WATCHING_DAYS_CAP_ALL
        } else {
            days.coerceIn(MIN_CONTINUE_WATCHING_DAYS_CAP, MAX_CONTINUE_WATCHING_DAYS_CAP)
        }

    suspend fun addDismissedNextUpKey(key: String) {
        if (key.isBlank()) return
        // Store just the contentId (no season/episode suffix) so dismiss
        // survives anime episode remapping and seed changes.
        val contentIdOnly = key.trim().substringBefore("|")
        store().edit { prefs ->
            prefs[dismissedNextUpKeysKey] = (prefs[dismissedNextUpKeysKey] ?: emptySet()) + contentIdOnly
        }
    }

    suspend fun removeDismissedNextUpKeysForContent(
        contentId: String,
        profileId: Int = profileManager.activeProfileId.value
    ) {
        if (contentId.isBlank()) return
        val trimmed = contentId.trim()
        val prefix = "$trimmed|"
        store(profileId).edit { prefs ->
            val current = prefs[dismissedNextUpKeysKey] ?: emptySet()
            val filtered = current.filterNot { it == trimmed || it.startsWith(prefix) }
            if (filtered.size != current.size) {
                prefs[dismissedNextUpKeysKey] = filtered.toSet()
            }
        }
    }

    suspend fun clearDismissedNextUpKeys() {
        store().edit { prefs -> prefs.remove(dismissedNextUpKeysKey) }
    }

    suspend fun setShowUnairedNextUp(enabled: Boolean) {
        store().edit { prefs -> prefs[showUnairedNextUpKey] = enabled }
    }

    suspend fun setNextUpFromFurthestEpisode(enabled: Boolean) {
        store().edit { prefs -> prefs[nextUpFromFurthestEpisodeKey] = enabled }
    }

    val ratingSource: StateFlow<TrackingProviderId?> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            TrackingProviderId.fromStorage(prefs[ratingSourceKey])
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun setRatingSource(source: TrackingProviderId?) {
        store().edit { prefs ->
            if (source == null) {
                prefs.remove(ratingSourceKey)
            } else {
                prefs[ratingSourceKey] = source.storageId
            }
        }
    }
}
