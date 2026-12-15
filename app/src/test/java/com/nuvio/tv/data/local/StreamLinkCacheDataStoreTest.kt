package com.nuvio.tv.data.local

import org.junit.Assert.assertFalse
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
    fun `an http url is a hit`() = assertTrue(isPlayableCachedUrl("https://cdn.example/a.mkv"))
}
