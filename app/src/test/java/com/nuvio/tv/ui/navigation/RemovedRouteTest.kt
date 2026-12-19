package com.nuvio.tv.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovedRouteTest {
    @Test
    fun `tmdb settings and entity browse routes are removed routes`() {
        assertTrue(isRemovedRoute("tmdb_settings"))
        assertTrue(isRemovedRoute("tmdb_entity_browse/company/420/Marvel?sourceType=tv"))
    }

    @Test
    fun `live routes are not removed`() {
        assertFalse(isRemovedRoute("home"))
        assertFalse(isRemovedRoute("detail/tt1/movie"))
        assertFalse(isRemovedRoute(null))
    }

    @Test
    fun `a removed route opens home and others pass through`() {
        assertEquals("home", routeOrHomeIfRemoved("tmdb_settings"))
        assertEquals("home", routeOrHomeIfRemoved("tmdb_entity_browse/person/1/X?sourceType=tv"))
        assertEquals("library", routeOrHomeIfRemoved("library"))
    }
}
