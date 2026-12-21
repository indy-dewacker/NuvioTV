package com.nuvio.tv.core.profile

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.nio.file.Files
import io.mockk.spyk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LegacyServerDataPurgeTest {

    private val progressKey = stringPreferencesKey("watch_progress_map")
    private val watchedKey = stringSetPreferencesKey("watched_items")
    private val libraryKey = stringSetPreferencesKey("library_items")
    private val orderKey = stringPreferencesKey("home_catalog_order_keys")
    private val disabledKey = stringPreferencesKey("disabled_home_catalog_keys")
    private val heroKeysKey = stringPreferencesKey("hero_catalog_keys")
    private val heroKey = stringPreferencesKey("hero_catalog_key")

    private val stores = mutableMapOf<Pair<Int, String>, TestPreferencesStore>()
    private var credentialsWiped = 0
    private var identityWiped = 0
    private var serverCredentials = mapOf("connection" to "c1", "token" to "t1")
    private var identity = mapOf("client_instance_id" to "nuvio-tv-abc")

    private fun store(profile: Int, feature: String) =
        stores.getOrPut(profile to feature) { TestPreferencesStore() }

    private fun purge(profiles: List<Int> = listOf(1)) = LegacyServerDataPurge(
        profileIds = { profiles },
        storeFor = { profile, feature -> stores[profile to feature] },
        wipeServerCredentials = { credentialsWiped++; serverCredentials = emptyMap() },
        wipeSyncClientIdentity = { identityWiped++; identity = emptyMap() }
    )

    private suspend fun seed(profile: Int) {
        val progress = """{"srv1:abc:1":{"contentId":"srv1:abc:1","position":5},"tt1234567":{"contentId":"tt1234567","position":9},"srv1:abc:2_s1e2":{"contentId":"srv1:abc:2","season":1,"episode":2}}"""
        store(profile, "watch_progress_recent_preferences").edit { it[progressKey] = progress }
        store(profile, "watch_progress_archive_preferences").edit { it[progressKey] = progress }
        store(profile, "watched_items_preferences").edit {
            it[watchedKey] = setOf(
                """{"contentId":"srv1:abc:2","contentType":"movie","watchedAt":1}""",
                """{"contentId":"mal:21","contentType":"series","watchedAt":2}""",
                """{"contentId":"anilist:99","contentType":"series","watchedAt":3}"""
            )
        }
        store(profile, "library_preferences").edit {
            it[libraryKey] = setOf(
                """{"id":"srv1:abc:2","type":"movie","name":"A"}""",
                """{"id":"mal:21","type":"series","name":"B"}""",
                """{"id":"anilist:99","type":"series","name":"C"}"""
            )
        }
        store(profile, "layout_settings").edit {
            it[orderKey] = """["addon.a_movie_top","server.conn1_movie_lib","nuvio-server://conn1_movie_x","addon.b_series_new"]"""
            it[disabledKey] = """["server.conn1_series_y","addon.c_movie_z"]"""
            it[heroKeysKey] = """["server.conn1_movie_lib","addon.a_movie_top"]"""
            it[heroKey] = "server.conn1_movie_lib"
        }
    }

    private fun Preferences.str(key: Preferences.Key<String>) = this[key]
    private fun String.progressKeys() =
        Regex("\"((?:srv1:)?[^\"]*)\":\\{").findAll(this).map { it.groupValues[1] }.toList()

    @Test
    fun `watch progress drops srv1 rows in recent and archive`() = runTest {
        seed(1)
        purge().purgeAll()
        for (feature in listOf("watch_progress_recent_preferences", "watch_progress_archive_preferences")) {
            val json = store(1, feature).value.str(progressKey)!!
            assertEquals(listOf("tt1234567"), json.progressKeys())
        }
    }

    @Test
    fun `watched items and library drop srv1 and keep mal and anilist`() = runTest {
        seed(1)
        purge().purgeAll()
        val watched = store(1, "watched_items_preferences").value[watchedKey]!!
        assertEquals(2, watched.size)
        assertTrue(watched.any { "mal:21" in it } && watched.any { "anilist:99" in it })
        assertFalse(watched.any { "srv1:" in it })
        val library = store(1, "library_preferences").value[libraryKey]!!
        assertEquals(2, library.size)
        assertFalse(library.any { "srv1:" in it })
        assertTrue(library.contains("""{"id":"mal:21","type":"series","name":"B"}"""))
    }

    @Test
    fun `server catalog keys are removed and addon keys keep their order`() = runTest {
        seed(1)
        purge().purgeAll()
        val prefs = store(1, "layout_settings").value
        assertEquals("""["addon.a_movie_top","addon.b_series_new"]""", prefs[orderKey])
        assertEquals("""["addon.c_movie_z"]""", prefs[disabledKey])
        assertEquals("""["addon.a_movie_top"]""", prefs[heroKeysKey])
        assertEquals("addon.a_movie_top", prefs[heroKey])
    }

    @Test
    fun `server credentials and sync identity are wiped`() = runTest {
        seed(1)
        purge().purgeAll()
        assertTrue(serverCredentials.isEmpty())
        assertTrue(identity.isEmpty())
        assertEquals(1, credentialsWiped)
        assertEquals(1, identityWiped)
    }

    @Test
    fun `every profile is cleaned`() = runTest {
        seed(1)
        seed(2)
        purge(listOf(1, 2)).purgeAll()
        for (profile in listOf(1, 2)) {
            assertEquals(
                listOf("tt1234567"),
                store(profile, "watch_progress_recent_preferences").value.str(progressKey)!!.progressKeys()
            )
            assertFalse(store(profile, "library_preferences").value[libraryKey]!!.any { "srv1:" in it })
        }
    }

    @Test
    fun `second run changes nothing`() = runTest {
        seed(1)
        val purge = purge()
        purge.purgeAll()
        val after1 = stores.mapValues { it.value.value.asMap() }
        purge.purgeAll()
        val after2 = stores.mapValues { it.value.value.asMap() }
        assertEquals(after1, after2)
    }

    @Test
    fun `corrupt blob is left as is and other stores are still cleaned`() = runTest {
        seed(1)
        store(1, "watch_progress_recent_preferences").edit { it[progressKey] = "not json" }
        purge().purgeAll()
        assertEquals("not json", store(1, "watch_progress_recent_preferences").value.str(progressKey))
        assertEquals(
            listOf("tt1234567"),
            store(1, "watch_progress_archive_preferences").value.str(progressKey)!!.progressKeys()
        )
        assertFalse(store(1, "library_preferences").value[libraryKey]!!.any { "srv1:" in it })
        assertTrue(serverCredentials.isEmpty())
    }

    @Test
    fun `a throwing store does not stop the pass`() = runTest {
        seed(1)
        val purge = LegacyServerDataPurge(
            profileIds = { listOf(1) },
            storeFor = { profile, feature ->
                if (feature == "watched_items_preferences") error("unreadable") else stores[profile to feature]
            },
            wipeServerCredentials = { error("undecryptable") },
            wipeSyncClientIdentity = { identityWiped++ }
        )
        purge.purgeAll()
        assertFalse(store(1, "library_preferences").value[libraryKey]!!.any { "srv1:" in it })
        assertEquals(1, identityWiped)
    }

    @Test
    fun `no server data means nothing is written`() = runTest {
        store(1, "watch_progress_recent_preferences").edit {
            it[progressKey] = """{"tt1":{"contentId":"tt1"}}"""
        }
        store(1, "layout_settings").edit { it[orderKey] = """["addon.a_movie_top"]""" }
        val before = stores.mapValues { it.value.value.asMap() }
        purge(listOf(1, 2)).purgeAll()
        assertEquals(before, stores.mapValues { it.value.value.asMap() })
    }

    @Test
    fun `start calls purgeAll once`() = runTest {
        val spy = spyk(purge())
        spy.start(this)
        advanceUntilIdle()
        coVerify(exactly = 1) { spy.purgeAll() }
    }

    @Test
    fun `purge source has no import from data mediaserver`() {
        val source = File("src/main/java/com/nuvio/tv/core/profile/LegacyServerDataPurge.kt").readText()
        assertFalse(source.lines().any { it.startsWith("import") && "data.mediaserver" in it })
    }

    private fun prefsMock(): Pair<SharedPreferences, SharedPreferences.Editor> {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.clear() } returns editor
        every { editor.putBoolean(any(), any()) } returns editor
        every { editor.commit() } returns true
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.edit() } returns editor
        return prefs to editor
    }

    private fun realWiring(createFiles: Boolean): Triple<LegacyServerDataPurge, Map<String, SharedPreferences.Editor>, SharedPreferences> {
        val dir = Files.createTempDirectory("purge").toFile()
        val shared = File(dir, "shared_prefs").apply { mkdirs() }
        val editors = mutableMapOf<String, SharedPreferences.Editor>()
        val state = mockk<SharedPreferences>(relaxed = true)
        every { state.getBoolean(any(), any()) } returns false
        val stateEditor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { stateEditor.putBoolean(any(), any()) } returns stateEditor
        every { state.edit() } returns stateEditor
        val context = mockk<Context>(relaxed = true)
        every { context.dataDir } returns dir
        every { context.filesDir } returns File(dir, "files")
        for (name in listOf("media_servers", "nuvio_sync_client_identity")) {
            if (createFiles) File(shared, "$name.xml").writeText("<map/>")
            val (prefs, editor) = prefsMock()
            editors[name] = editor
            every { context.getSharedPreferences(name, any()) } returns prefs
        }
        every { context.getSharedPreferences("legacy_server_purge", any()) } returns state
        val profileDataStore = mockk<ProfileDataStore>(relaxed = true)
        every { profileDataStore.profilesList } returns kotlinx.coroutines.flow.flowOf(emptyList())
        val purge = LegacyServerDataPurge(context, profileDataStore, mockk<ProfileDataStoreFactory>(relaxed = true))
        return Triple(purge, editors, state)
    }

    @Test
    fun `real wiring clears media_servers and the sync identity prefs by name`() = runTest {
        val (purge, editors, state) = realWiring(createFiles = true)
        purge.purgeAll()
        verify(exactly = 1) { editors.getValue("media_servers").clear() }
        verify(exactly = 1) { editors.getValue("nuvio_sync_client_identity").clear() }
        verify(exactly = 1) { state.edit() }
    }

    @Test
    fun `real wiring touches no preferences file that does not exist`() = runTest {
        val (purge, editors, _) = realWiring(createFiles = false)
        purge.purgeAll()
        editors.values.forEach { verify(exactly = 0) { it.clear() } }
    }

    @Test
    fun `a failed step leaves the done flag unset so the next launch retries`() = runTest {
        var done = false
        var attempts = 0
        val purge = LegacyServerDataPurge(
            profileIds = { listOf(1) },
            storeFor = { _, _ -> null },
            wipeServerCredentials = { attempts++; if (attempts == 1) error("transient") },
            wipeSyncClientIdentity = { identityWiped++ },
            isDone = { done },
            markDone = { done = true }
        )
        purge.purgeAll()
        assertEquals(false, done)
        purge.purgeAll()
        assertEquals(2, attempts)
        assertEquals(true, done)
    }

    @Test
    fun `a finished pass is not repeated`() = runTest {
        var done = false
        val purge = LegacyServerDataPurge(
            profileIds = { listOf(1) },
            storeFor = { _, _ -> null },
            wipeServerCredentials = { credentialsWiped++ },
            wipeSyncClientIdentity = { identityWiped++ },
            isDone = { done },
            markDone = { done = true }
        )
        purge.purgeAll()
        purge.purgeAll()
        assertEquals(1, credentialsWiped)
        assertEquals(1, identityWiped)
    }
}
