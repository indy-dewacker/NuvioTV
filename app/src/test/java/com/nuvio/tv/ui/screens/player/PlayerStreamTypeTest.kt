package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerStreamTypeTest {
    @Test fun `the stream types are the server, cloud, local and direct ones`() {
        assertEquals(
            listOf("SERVER", "CLOUD", "LOCAL", "DIRECT"),
            PlayerStreamType.values().map { it.name }
        )
    }

    @Test fun `server and cloud playback are named before the link`() {
        assertEquals(PlayerStreamType.SERVER, streamTypeOf(true, "movie", "https://plex.example/video.mkv"))
        assertEquals(PlayerStreamType.CLOUD, streamTypeOf(false, "cloud", "https://cdn.example/file.mkv"))
    }

    @Test fun `a loopback link is direct`() {
        assertEquals(PlayerStreamType.DIRECT, streamTypeOf(false, "movie", "http://127.0.0.1:8090/stream/abc"))
    }

    @Test fun `files on the device are local and other links are direct`() {
        assertEquals(PlayerStreamType.LOCAL, streamTypeOf(false, "movie", "file:///storage/emulated/0/Movie.mkv"))
        assertEquals(PlayerStreamType.LOCAL, streamTypeOf(false, "movie", "content://media/external/video/1"))
        assertEquals(PlayerStreamType.DIRECT, streamTypeOf(false, "series", "https://cdn.example/Show.S01E01.mkv"))
    }

    @Test fun `a direct link names its addon`() {
        assertEquals("Direct · Torrentio", streamTypeLabel(PlayerStreamType.DIRECT, "Torrentio"))
        assertEquals("Direct", streamTypeLabel(PlayerStreamType.DIRECT, null))
        assertEquals("Server", streamTypeLabel(PlayerStreamType.SERVER, "Plex"))
    }
}
