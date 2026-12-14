package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.buffer
import okio.sink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AuthSessionNoticeDataStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun storeWithPersistedFile(vararg keys: Pair<String, Boolean>): AuthSessionNoticeDataStore {
        val prefs = mutablePreferencesOf()
        keys.forEach { (name, value) -> prefs[booleanPreferencesKey(name)] = value }
        val file = tmp.root.resolve("datastore/auth_session_notice_store.preferences_pb")
        file.parentFile!!.mkdirs()
        file.sink().buffer().use { sink ->
            kotlinx.coroutines.runBlocking { PreferencesSerializer.writeTo(prefs.toPreferences(), sink) }
        }
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.filesDir } returns tmp.root
        return AuthSessionNoticeDataStore(context)
    }

    @Test
    fun `the only startup notice is the Nuvio one`() {
        assertEquals(listOf(StartupAuthNotice.NUVIO), StartupAuthNotice.values().toList())
    }

    // The DataStore delegate is cached per process, so one file serves the whole class: one test.
    @Test
    fun `stored trakt notice keys from an older install are ignored and never raise a notice`() = runTest {
        val store = storeWithPersistedFile(
            "had_trakt_auth" to true,
            "trakt_explicit_logout" to false,
            "pending_trakt_notice" to true,
            "pending_nuvio_notice" to true
        )

        // The file was read: the Nuvio notice shows, the Trakt one does not exist.
        assertEquals(StartupAuthNotice.NUVIO, store.pendingNotice.first())
        store.consumeNotice(StartupAuthNotice.NUVIO)
        assertNull(store.pendingNotice.first())
        assertFalse(store.markUnexpectedNuvioLogoutIfNeeded())
        assertNull(store.pendingNotice.first())
    }
}
