package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerStreamTypeTest {
    @Test fun `the stream types are the cloud, local and direct ones`() {
        assertEquals(
            listOf("CLOUD", "LOCAL", "DIRECT"),
            PlayerStreamType.values().map { it.name }
        )
    }

    @Test fun `cloud playback is named before the link`() {
        assertEquals(PlayerStreamType.CLOUD, streamTypeOf("cloud", "https://cdn.example/file.mkv"))
    }

    @Test fun `a loopback link is direct`() {
        assertEquals(PlayerStreamType.DIRECT, streamTypeOf("movie", "http://127.0.0.1:8090/stream/abc"))
    }

    @Test fun `files on the device are local and other links are direct`() {
        assertEquals(PlayerStreamType.LOCAL, streamTypeOf("movie", "file:///storage/emulated/0/Movie.mkv"))
        assertEquals(PlayerStreamType.LOCAL, streamTypeOf("movie", "content://media/external/video/1"))
        assertEquals(PlayerStreamType.DIRECT, streamTypeOf("series", "https://cdn.example/Show.S01E01.mkv"))
    }

    @Test fun `a direct link names its addon`() {
        assertEquals("Direct · Torrentio", streamTypeLabel(PlayerStreamType.DIRECT, "Torrentio"))
        assertEquals("Direct", streamTypeLabel(PlayerStreamType.DIRECT, null))
    }
}
