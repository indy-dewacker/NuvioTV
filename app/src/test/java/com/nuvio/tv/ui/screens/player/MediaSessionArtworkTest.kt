package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSessionArtworkTest {
    @Test
    fun `poster wins over backdrop`() {
        assertEquals("p.jpg", pickMediaSessionArtwork("p.jpg", "b.jpg"))
    }

    @Test
    fun `blank poster falls back to backdrop`() {
        assertEquals("b.jpg", pickMediaSessionArtwork(" ", "b.jpg"))
    }

    @Test
    fun `absent poster and backdrop gives null without crashing`() {
        assertNull(pickMediaSessionArtwork(null, null))
        assertNull(pickMediaSessionArtwork("", ""))
    }
}
