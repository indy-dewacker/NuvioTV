package com.nuvio.tv.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// getValid keeps an entry only when isUsableCachedLink accepts it (its url passes isPlayableCachedUrl). An entry with only an
// infoHash or nzbUrl has url "", so it is a miss and the normal stream lookup runs.
class StreamLinkCacheDataStoreTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun `an empty url is a miss`() = assertFalse(isPlayableCachedUrl(""))

    @Test
    fun `a magnet or torrent url is a miss`() {
        assertFalse(isPlayableCachedUrl("magnet:?xt=urn:btih:$hash"))
        assertFalse(isPlayableCachedUrl("torrent://$hash/0"))
    }

    @Test
    fun `a legacy entry with an infoHash or nzbUrl has a blank url and is a miss`() {
        assertFalse(isUsableCachedLink(url = "", streamName = "s", cachedAtMs = 1000, maxAgeMs = 5000, nowMs = 2000))
    }

    @Test
    fun `a fresh named entry with a playable url is a hit`() {
        assertTrue(
            isUsableCachedLink(
                url = "https://cdn.example/a.mkv", streamName = "s",
                cachedAtMs = 1000, maxAgeMs = 5000, nowMs = 2000
            )
        )
    }

    @Test
    fun `an entry older than the max age is a miss`() {
        assertFalse(
            isUsableCachedLink(
                url = "https://cdn.example/a.mkv", streamName = "s",
                cachedAtMs = 1000, maxAgeMs = 500, nowMs = 2000
            )
        )
    }

    @Test
    fun `an entry with a blank name or no timestamp is a miss`() {
        assertFalse(isUsableCachedLink("https://cdn.example/a.mkv", " ", 1000, 5000, 2000))
        assertFalse(isUsableCachedLink("https://cdn.example/a.mkv", "s", 0, 5000, 2000))
    }

    @Test
    fun `an http url is a hit`() = assertTrue(isPlayableCachedUrl("https://cdn.example/a.mkv"))
}
