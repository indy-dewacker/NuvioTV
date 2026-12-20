package com.nuvio.tv.core.profile

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.watchProgressEntriesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * One-time, idempotent cleanup of data the removed media-server integration (Plex, Jellyfin, Emby,
 * Silo) left on the device: `srv1:` rows, server catalog keys, stored connections and tokens, and
 * the sync identity prefs. Rows cannot be mapped to catalog ids offline, so they are dropped.
 *
 * Deliberately has no import from `data/mediaserver` (that code is deleted by a later ticket), so
 * every identifier it needs is hardcoded below.
 */
@Singleton
class LegacyServerDataPurge internal constructor(
    private val profileIds: suspend () -> List<Int>,
    private val storeFor: (profileId: Int, feature: String) -> DataStore<Preferences>?,
    private val wipeServerCredentials: () -> Unit,
    private val wipeSyncClientIdentity: () -> Unit,
    private val isDone: () -> Boolean = { false },
    private val markDone: () -> Unit = {}
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        profileDataStore: ProfileDataStore,
        factory: ProfileDataStoreFactory
    ) : this(
        profileIds = { profileDataStore.profilesList.first().map { it.id } },
        storeFor = { profileId, feature ->
            val fileName = if (profileId == 1) feature else "${feature}_p$profileId"
            // Never create a store just to find it empty.
            val file = File(File(context.filesDir, "datastore"), "$fileName.preferences_pb")
            if (file.exists()) factory.get(profileId, feature) else null
        },
        wipeServerCredentials = {
            if (clearSharedPrefsIfPresent(context, SERVER_PREFS_NAME)) deleteKeystoreAlias(SERVER_KEY_ALIAS)
        },
        wipeSyncClientIdentity = { clearSharedPrefsIfPresent(context, SYNC_IDENTITY_PREFS_NAME) },
        isDone = {
            context.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE).getBoolean(STATE_DONE_KEY, false)
        },
        markDone = {
            context.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(STATE_DONE_KEY, true).apply()
        }
    )

    private val ownScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    /** Entry point for app start: runs [purgeAll] once off the calling thread, never throwing. */
    fun start(scope: CoroutineScope = ownScope): Job = scope.launch {
        try {
            purgeAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Legacy server data purge failed", e)
        }
    }

    // Set by a failed step; a failed pass leaves the done flag unset so the next launch retries.
    @Volatile
    private var failed = false

    suspend fun purgeAll() {
        if (isDone()) return
        failed = false
        step("server credentials", wipeServerCredentials)
        step("sync client identity", wipeSyncClientIdentity)
        val ids = try {
            profileIds()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            Log.w(TAG, "Cannot list profiles", e)
            emptyList()
        }
        ids.distinct().forEach { purgeProfile(it) }
        if (!failed) step("done flag", markDone)
    }

    private suspend fun purgeProfile(profileId: Int) {
        for (feature in WATCH_PROGRESS_FEATURES) {
            purgeStore(profileId, feature) { dropProgressRows(it) }
        }
        purgeStore(profileId, WATCHED_FEATURE) { prefs ->
            dropSetRows(prefs, "watched_items", "contentId")
        }
        purgeStore(profileId, LIBRARY_FEATURE) { prefs ->
            dropSetRows(prefs, "library_items", "id")
            dropSetRows(prefs, "library_pending_upserts", "contentId")
            dropSetRows(prefs, "library_pending_deletes", "contentId")
        }
        purgeStore(profileId, LAYOUT_FEATURE) { dropLayoutKeys(it) }
    }

    private suspend fun purgeStore(
        profileId: Int,
        feature: String,
        transform: (MutablePreferences) -> Unit
    ) {
        try {
            val store = storeFor(profileId, feature) ?: return
            store.edit(transform)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            Log.w(TAG, "Skipped $feature for profile $profileId", e)
        }
    }

    private fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            failed = true
            Log.w(TAG, "Skipped $name", e)
        }
    }

    private fun dropProgressRows(prefs: MutablePreferences) {
        val key = watchProgressEntriesKey
        val json = prefs.asMap()[key] as? String ?: return
        val root = parse(json) as? JsonObject ?: return
        val kept = JsonObject()
        var changed = false
        for ((entryKey, value) in root.entrySet()) {
            val contentId = (value as? JsonObject)?.stringField("contentId")
            if (isServerId(entryKey) || isServerId(contentId)) changed = true else kept.add(entryKey, value)
        }
        if (!changed) return
        if (kept.size() == 0) prefs.remove(key) else prefs[key] = kept.toString()
    }

    private fun dropSetRows(prefs: MutablePreferences, keyName: String, idField: String) {
        val key = stringSetPreferencesKey(keyName)
        val values = prefs.asMap()[key] as? Set<*> ?: return
        val kept = values.filter { raw ->
            val json = raw as? String ?: return@filter true
            val id = (parse(json) as? JsonObject)?.stringField(idField)
            !isServerId(id)
        }
        if (kept.size == values.size) return
        if (kept.isEmpty()) prefs.remove(key) else prefs[key] = kept.filterIsInstance<String>().toSet()
    }

    private fun dropLayoutKeys(prefs: MutablePreferences) {
        for (name in CATALOG_KEY_LIST_PREFS) {
            val key = stringPreferencesKey(name)
            val json = prefs.asMap()[key] as? String ?: continue
            val array = parse(json) as? JsonArray ?: continue
            val kept = JsonArray()
            array.forEach { element ->
                val text = (element as? JsonPrimitive)?.takeIf { it.isString }?.asString
                if (text == null || !isServerCatalogKey(text)) kept.add(element)
            }
            if (kept.size() == array.size()) continue
            if (kept.size() == 0) prefs.remove(key) else prefs[key] = kept.toString()
        }
        val titlesKey = stringPreferencesKey("custom_catalog_titles")
        val titles = (prefs.asMap()[titlesKey] as? String)?.let { parse(it) as? JsonObject }
        if (titles != null) {
            val kept = JsonObject()
            titles.entrySet().forEach { (k, v) -> if (!isServerCatalogKey(k)) kept.add(k, v) }
            if (kept.size() != titles.size()) {
                if (kept.size() == 0) prefs.remove(titlesKey) else prefs[titlesKey] = kept.toString()
            }
        }
        // hero_catalog_key mirrors the first entry of hero_catalog_keys.
        val heroKey = stringPreferencesKey("hero_catalog_key")
        val hero = prefs.asMap()[heroKey] as? String
        if (hero != null && isServerCatalogKey(hero)) {
            val heroList = (prefs.asMap()[stringPreferencesKey("hero_catalog_keys")] as? String)
                ?.let { parse(it) as? JsonArray }
            val first = heroList?.firstOrNull()?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.asString }
            if (first != null) prefs[heroKey] = first else prefs.remove(heroKey)
        }
    }

    private fun parse(json: String): JsonElement? = try {
        JsonParser.parseString(json)
    } catch (_: Exception) {
        null
    }

    private fun JsonObject.stringField(name: String): String? =
        (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.asString

    private fun isServerId(id: String?): Boolean = id?.startsWith(SERVER_ID_PREFIX) == true

    private fun isServerCatalogKey(key: String): Boolean =
        key.startsWith(SERVER_ADDON_ID_PREFIX) || key.startsWith(SERVER_BASE_URL_PREFIX)

    companion object {
        private const val TAG = "LegacyServerDataPurge"

        /** True when the file existed and was cleared; never creates a preferences file. */
        private fun clearSharedPrefsIfPresent(context: Context, name: String): Boolean {
            if (!File(File(context.dataDir, "shared_prefs"), "$name.xml").exists()) return false
            if (!context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()) {
                error("Unable to clear $name")
            }
            return true
        }

        private fun deleteKeystoreAlias(alias: String) {
            try {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete keystore alias", e)
            }
        }

        // Hardcoded from the removed data/mediaserver code (ServerItemRef, ServerCatalog, ServerStore).
        private const val SERVER_ID_PREFIX = "srv1:"
        private const val SERVER_ADDON_ID_PREFIX = "server."
        private const val SERVER_BASE_URL_PREFIX = "nuvio-server://"
        private const val SERVER_PREFS_NAME = "media_servers"
        private const val SERVER_KEY_ALIAS = "com.nuvio.tv.mediaservers.v1"
        private const val SYNC_IDENTITY_PREFS_NAME = "nuvio_sync_client_identity"
        private const val STATE_PREFS_NAME = "legacy_server_purge"
        private const val STATE_DONE_KEY = "done"

        private val WATCH_PROGRESS_FEATURES = listOf(
            "watch_progress_preferences",
            "watch_progress_recent_preferences",
            "watch_progress_archive_preferences"
        )
        private const val WATCHED_FEATURE = "watched_items_preferences"
        private const val LIBRARY_FEATURE = "library_preferences"
        private const val LAYOUT_FEATURE = "layout_settings"
        private val CATALOG_KEY_LIST_PREFS = listOf(
            "home_catalog_order_keys",
            "disabled_home_catalog_keys",
            "hero_catalog_keys"
        )
    }
}
