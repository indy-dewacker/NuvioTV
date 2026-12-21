package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.MetaResponseDto
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetaMalScoreTest {

    private val adapter = Moshi.Builder().build().adapter(MetaResponseDto::class.java)

    private fun parse(ratings: String, imdbRating: String = "8.9") = adapter.fromJson(
        """{"meta":{"id":"mal:1","type":"series","name":"X","imdbRating":"$imdbRating",
           "app_extras":{"ratings":$ratings}}}"""
    )!!.meta!!.toDomain()

    @Test
    fun `mal entry on scale 10 is used, not imdbRating`() {
        val meta = parse("""[{"source":"imdb","value":8.9,"scale":10},{"source":"mal","value":9.1,"scale":10}]""")
        assertEquals(9.1, meta.malScore!!, 0.0001)
    }

    @Test
    fun `mal entry on scale 100 is normalised to ten`() {
        val meta = parse("""[{"source":"mal","value":91,"scale":100}]""")
        assertEquals(9.1, meta.malScore!!, 0.0001)
    }

    @Test
    fun `no mal entry gives no score and imdb is not substituted`() {
        val meta = parse("""[{"source":"imdb","value":8.9,"scale":10}]""")
        assertNull(meta.malScore)
    }

    @Test
    fun `missing ratings gives no score`() {
        val meta = adapter.fromJson("""{"meta":{"id":"mal:1","type":"series","name":"X"}}""")!!.meta!!.toDomain()
        assertNull(meta.malScore)
    }
}
