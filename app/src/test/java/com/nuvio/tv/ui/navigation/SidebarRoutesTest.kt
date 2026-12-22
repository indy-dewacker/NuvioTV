package com.nuvio.tv.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarRoutesTest {
    @Test
    fun `all entries show in order without a library entry`() {
        assertEquals(
            listOf("home", "discover", "search", "calendar", "settings"),
            sidebarRoutes(showDiscover = true, showCalendar = true)
        )
    }

    @Test
    fun `hidden entries leave the others in order`() {
        assertEquals(
            listOf("home", "search", "settings"),
            sidebarRoutes(showDiscover = false, showCalendar = false)
        )
    }
}
