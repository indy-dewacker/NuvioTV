package com.nuvio.tv.data.local

import com.google.gson.Gson
import com.nuvio.tv.domain.model.SavedLibraryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedLibraryItemJsonTest {

    @Test
    fun `saved item stored with a rating and a custom poster still loads`() {
        val json = """
            {"id":"tmdb:603","type":"movie","name":"The Matrix","poster":"p","posterShape":"POSTER",
             "background":null,"description":null,"releaseInfo":"1999","imdbRating":8.7,
             "customPosterUrl":"https://poster.example/603.jpg","genres":["Action"],
             "addonBaseUrl":null,"addedAt":5}
        """.trimIndent()

        val item = Gson().fromJson(json, SavedLibraryItem::class.java)

        assertEquals("tmdb:603", item.id)
        assertEquals("The Matrix", item.name)
        assertEquals(listOf("Action"), item.genres)
        assertEquals(5L, item.addedAt)
    }
}
