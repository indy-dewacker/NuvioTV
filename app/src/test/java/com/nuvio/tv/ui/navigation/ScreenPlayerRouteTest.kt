package com.nuvio.tv.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenPlayerRouteTest {
    @Test
    fun `the player route pattern has no torrent arguments`() {
        assertFalse(Screen.Player.route.contains("infoHash"))
        assertFalse(Screen.Player.route.contains("fileIdx"))
    }

    @Test
    fun `the player route pattern keeps the cloud session token argument`() {
        assertTrue(Screen.Player.route.contains("cloudSessionToken={cloudSessionToken}"))
    }

    @Test
    fun `a created player route has no torrent arguments`() {
        val route = Screen.Player.createRoute(
            streamUrl = "https://cdn.example/ep1.mkv",
            title = "Show"
        )

        assertFalse(route.contains("infoHash"))
        assertFalse(route.contains("fileIdx"))
        assertFalse(route.contains("torrent://"))
    }
}
