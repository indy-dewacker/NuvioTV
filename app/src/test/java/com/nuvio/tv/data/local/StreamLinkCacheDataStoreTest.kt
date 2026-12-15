package com.nuvio.tv.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// getValid keeps an entry only when its url passes isPlayableCachedUrl. An entry with only an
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
    fun `a legacy entry with an infoHash and a blank url is a miss`() {
        val raw = """{"cachedAtMs":1000,"streamName":"s","url":"","infoHash":"$hash","fileIdx":2}"""

        assertNull(parseCachedStreamLink(raw, maxAgeMs = 5000, nowMs = 2000))
    }

    @Test
    fun `a legacy entry with an nzbUrl and a blank url is a miss`() {
        val raw = """{"cachedAtMs":1000,"streamName":"s","url":"","nzbUrl":"https://indexer.example/get.nzb"}"""

        assertNull(parseCachedStreamLink(raw, maxAgeMs = 5000, nowMs = 2000))
    }

    @Test
    fun `a legacy entry with a url and extra legacy keys is a hit with that url`() {
        val raw = """{"cachedAtMs":1000,"streamName":"s","url":"https://cdn.example/a.mkv","infoHash":"$hash","nzbUrl":"https://indexer.example/get.nzb","releaseTitle":"R","usenetSeason":1,"usenetEpisode":2}"""

        val link = parseCachedStreamLink(raw, maxAgeMs = 5000, nowMs = 2000)

        assertEquals("https://cdn.example/a.mkv", link?.url)
        assertEquals("s", link?.streamName)
    }

    @Test
    fun `an entry older than the max age is a miss`() {
        val raw = """{"cachedAtMs":1000,"streamName":"s","url":"https://cdn.example/a.mkv"}"""

        assertNull(parseCachedStreamLink(raw, maxAgeMs = 500, nowMs = 2000))
    }

    @Test
    fun `an http url is a hit`() = assertTrue(isPlayableCachedUrl("https://cdn.example/a.mkv"))
}
