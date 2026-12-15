package com.nuvio.tv.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamAutoPlaySourceTest {
    @Test
    fun `a stored plugins-only source reads as installed addons only`() {
        assertEquals(StreamAutoPlaySource.INSTALLED_ADDONS_ONLY, "ENABLED_PLUGINS_ONLY".toStreamAutoPlaySource())
    }

    @Test
    fun `a stored known source reads as itself`() {
        assertEquals(StreamAutoPlaySource.INSTALLED_ADDONS_ONLY, "INSTALLED_ADDONS_ONLY".toStreamAutoPlaySource())
        assertEquals(StreamAutoPlaySource.ALL_SOURCES, "ALL_SOURCES".toStreamAutoPlaySource())
    }

    @Test
    fun `an unknown or missing source reads as all sources`() {
        assertEquals(StreamAutoPlaySource.ALL_SOURCES, "SOMETHING_ELSE".toStreamAutoPlaySource())
        assertEquals(StreamAutoPlaySource.ALL_SOURCES, (null as String?).toStreamAutoPlaySource())
    }
}
