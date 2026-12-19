package com.nuvio.tv.core.streams

import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamResolverTest {

    @Test
    fun `a ytId stream opens the watch page externally`() = runTest {
        val resolver = YouTubeStreamResolver()

        val resolved = resolver.resolve(youTubeStream())

        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", resolved?.externalUrl)
        assertNull(resolved?.url)
        assertTrue(resolved!!.isExternal())
        assertNull(resolved.youTubeIdToResolve())
    }

    @Test
    fun `streams that don't need resolving are returned unchanged`() = runTest {
        val resolver = YouTubeStreamResolver()
        val direct = youTubeStream().copy(url = "https://example.com/video.mp4")
        val plain = youTubeStream().copy(ytId = null, url = "https://example.com/other.mp4")

        assertSame(direct, resolver.resolve(direct))
        assertSame(plain, resolver.resolve(plain))
    }

    @Test
    fun `the watch url is built from the video id`() {
        assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", YouTubeStreamResolver.watchUrl("aqz-KE-bpKQ"))
    }

    private fun youTubeStream(): Stream = Stream(
        name = "News",
        title = "Headline",
        description = "Channel",
        url = null,
        ytId = "dQw4w9WgXcQ",
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null
    )
}
