package com.nuvio.tv.data.repository

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.AddonStreams
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamSearchSessionCacheTest {

    @Test
    fun `peek returns held streams only for the same source setup`() = runTest {
        val cache = StreamSearchSessionCache()
        val key = StreamSearchRequestKey(
            profileId = 1,
            type = "series",
            videoId = "tt1",
            season = 1,
            episode = 6,
            sourceConfiguration = "config"
        )

        cache.observe(key, forceRefresh = false) {
            flow { emit(NetworkResult.Success(listOf(AddonStreams("Example", null, emptyList())))) }
        }.first { it is NetworkResult.Success }

        assertEquals("Example", cache.peek(key)?.single()?.addonName)
        assertNull(cache.peek(key.copy(sourceConfiguration = "updated-config")))
    }
}
