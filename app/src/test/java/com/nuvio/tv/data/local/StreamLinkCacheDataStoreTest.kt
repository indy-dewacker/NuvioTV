package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest

class StreamLinkCacheDataStoreTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val prefs = TestPreferencesStore()
    private val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns prefs }
    private val profiles = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
    private val dataStore = StreamLinkCacheDataStore(factory, profiles)

    private suspend fun seed(key: String, json: String) {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        prefs.updateData { it.toMutablePreferences().apply { set(stringPreferencesKey("stream_link_$digest"), json) } }
    }

    private fun entry(extra: String) =
        """{"streamName": "1080p", "cachedAtMs": ${System.currentTimeMillis()}, $extra}"""

    @Test
    fun `an entry holding only an infoHash is a miss`() = runTest {
        seed("k", entry(""""url": "", "infoHash": "$hash""""))
        assertNull(dataStore.getValid("k", 60_000L))
    }

    @Test
    fun `an entry holding only an nzbUrl is a miss`() = runTest {
        seed("k", entry(""""url": "", "nzbUrl": "https://indexer.example/get.nzb""""))
        assertNull(dataStore.getValid("k", 60_000L))
    }

    @Test
    fun `an entry whose url is a magnet or torrent link is a miss`() = runTest {
        seed("k", entry(""""url": "magnet:?xt=urn:btih:$hash""""))
        assertNull(dataStore.getValid("k", 60_000L))
        seed("k2", entry(""""url": "torrent://$hash/0""""))
        assertNull(dataStore.getValid("k2", 60_000L))
    }

    @Test
    fun `an entry with a playable url is returned`() = runTest {
        seed("k", entry(""""url": "https://cdn.example/a.mkv""""))
        val link = dataStore.getValid("k", 60_000L)
        assertNotNull(link)
        assertEquals("https://cdn.example/a.mkv", link!!.url)
        assertEquals("1080p", link.streamName)
    }
}
