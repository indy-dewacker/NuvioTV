package com.nuvio.tv.core.player

import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.data.remote.dto.StreamDto
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioUsenetStreamFieldsTest {
    @Test
    fun `Stremio Usenet fields survive Moshi into the domain Stream`() {
        val dto = requireNotNull(Moshi.Builder().build().adapter(StreamDto::class.java).fromJson("""
            {"name":"AIOStreams","nzbUrl":"https://indexer.example/release.nzb",
             "servers":["nntps://user:password@news.example:563/80"],
             "fileIdx":2,"fileMustInclude":"/.mkv$/i","behaviorHints":{"filename":"Show.S01E02.mkv"}}
        """.trimIndent()))
        val stream = dto.toDomain("AIOStreams", null)
        assertTrue(stream.isUsenet())
        assertFalse(stream.isTorrent())
        assertFalse(stream.isExternal())
        assertEquals(2, stream.fileIdx)
        assertEquals("/.mkv$/i", stream.fileMustInclude)
        assertEquals(1, stream.servers?.size)
    }
}
