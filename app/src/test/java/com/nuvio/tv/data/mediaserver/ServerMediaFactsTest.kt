package com.nuvio.tv.data.mediaserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerMediaFactsTest {
    @Test fun `a track's own title is left out of the server's words`() {
        assertEquals("English - AC3", ServerMediaFacts.withoutTitle("Commentary with Stan Lee - English - AC3", "Commentary with Stan Lee"))
        assertEquals("English AC3 Stereo", ServerMediaFacts.withoutTitle("Commentary (English AC3 Stereo)", "Commentary"))
        assertEquals("English (TRUEHD 7.1)", ServerMediaFacts.withoutTitle("English (TRUEHD 7.1)", null))
        assertNull(ServerMediaFacts.withoutTitle("Director's commentary", "Director's commentary"))
    }

    @Test fun `picture sizes and resolution labels give standard lines`() {
        assertEquals(2160, ServerMediaFacts.lines(3840, 1600))
        assertEquals(1080, ServerMediaFacts.lines(1920, 800))
        assertEquals(720, ServerMediaFacts.lines(1280, 536))
        assertEquals(576, ServerMediaFacts.lines(720, 576))
        assertNull(ServerMediaFacts.lines(null, null))
        assertEquals(2160, ServerMediaFacts.lines("4k"))
        assertEquals(1080, ServerMediaFacts.lines("1080"))
        assertEquals(720, ServerMediaFacts.lines("720p"))
        assertEquals(480, ServerMediaFacts.lines("sd"))
        assertNull(ServerMediaFacts.lines(""))
    }

    @Test fun `video codecs read as release names write them`() {
        assertEquals("HEVC", ServerMediaFacts.codecLabel("hevc"))
        assertEquals("AVC", ServerMediaFacts.codecLabel("h264"))
        assertEquals("AV1", ServerMediaFacts.codecLabel("av1"))
        assertEquals("VP9", ServerMediaFacts.codecLabel("vp9"))
        assertNull(ServerMediaFacts.codecLabel(""))
    }
}
