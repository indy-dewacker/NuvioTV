package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.CatalogResponseDto
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogMapperTest {

    private val adapter = Moshi.Builder().build().adapter(CatalogResponseDto::class.java)

    @Test
    fun `catalog row maps id name poster background and genres and ignores trailer and rating keys`() {
        val response = requireNotNull(
            adapter.fromJson(
                """
                {"metas":[{"id":"mal:1","type":"series","name":"Cowboy Bebop",
                  "poster":"https://img.example/p.jpg","background":"https://img.example/b.jpg",
                  "genres":["Action","Sci-Fi"],"imdbRating":"8.9",
                  "trailers":[{"source":"aaaaaaaaaaa","type":"Trailer"}],
                  "trailerStreams":[{"ytId":"bbbbbbbbbbb"}]}]}
                """.trimIndent()
            )
        )

        val item = requireNotNull(response.metas.first()?.toDomainOrNull("series", "https://addon.example"))

        assertEquals("mal:1", item.id)
        assertEquals("Cowboy Bebop", item.name)
        assertEquals("https://img.example/p.jpg", item.poster)
        assertEquals("https://img.example/b.jpg", item.background)
        assertEquals(listOf("Action", "Sci-Fi"), item.genres)
    }
}
