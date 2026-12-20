package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.StreamDto
import com.nuvio.tv.data.remote.dto.StreamResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.repository.AddonRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class StreamRepositoryImplTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val debridResolve = mapOf("type" to "debrid", "infoHash" to hash, "service" to "realdebrid", "isCached" to true)

    private fun mixedStreams() = listOf(
        StreamDto(name = "A", url = "https://cdn.example/a.mkv", infoHash = hash),
        StreamDto(name = "B", infoHash = hash),
        StreamDto(name = "C", url = "magnet:?xt=urn:btih:$hash"),
        StreamDto(name = "D", nzbUrl = "https://indexer.example/get.nzb"),
        StreamDto(name = "E", clientResolve = debridResolve),
        StreamDto(name = "F", ytId = "dQw4w9WgXcQ"),
        StreamDto(name = "G", externalUrl = "https://site.example/watch/1"),
        StreamDto(name = "H", url = "https://cdn.example/h.mkv", clientResolve = debridResolve),
        StreamDto(name = "I", url = "torrent://$hash/0")
    )

    @Test
    fun `only addon streams with a playable handle are returned in order`() = runBlocking {
        val result = fetch(mixedStreams())

        assertEquals(listOf("A", "F", "G", "H"), result.single().streams.map { it.name })
    }

    @Test
    fun `an addon whose streams are all hidden contributes nothing and the lookup ends in an error state`() = runBlocking {
        val hidden = mixedStreams().filter { it.name in setOf("B", "C", "D", "E", "I") }

        val emissions = emissions(hidden)

        assertTrue(emissions.none { it is NetworkResult.Success && it.data.isNotEmpty() })
        assertTrue(emissions.last() is NetworkResult.Error)
    }

    @Test
    fun `addon text reaches the list exactly as sent`() = runBlocking {
        val sent = StreamDto(
            name = "[RD+] Torrentio\n1080p",
            description = "Show.S01E01.1080p.mkv\n\uD83D\uDCBE 1.2 GB",
            url = "https://cdn.example/a.mkv"
        )

        val stream = fetch(listOf(sent)).single().streams.single()

        assertEquals("[RD+] Torrentio\n1080p", stream.name)
        assertEquals("Show.S01E01.1080p.mkv\n\uD83D\uDCBE 1.2 GB", stream.description)
        assertTrue(stream.badges.isEmpty())
    }

    @Test
    fun `an srv1 id queries the addons like any id and returns what they return`() = runBlocking {
        val result = (emissions(
            listOf(StreamDto(name = "A", url = "https://cdn.example/a.mkv")),
            videoId = "srv1:conn:item",
            idPrefixes = listOf("srv1:")
        ).last { it is NetworkResult.Success } as NetworkResult.Success).data

        assertEquals(listOf("A"), result.single().streams.map { it.name })
    }

    @Test
    fun `the filter hides a magnet in externalUrl and keeps a stream with no handle`() {
        assertTrue(stream(externalUrl = "magnet:?xt=urn:btih:$hash").isUnplayableAddonStream())
        assertFalse(stream().isUnplayableAddonStream())
    }

    @Test
    fun `an addon response keeps only the stream with a url`() = runBlocking {
        val streams = listOf(
            StreamDto(url = "https://cdn.example/a.mkv"),
            StreamDto(infoHash = "0123456789abcdef0123456789abcdef01234567"),
            StreamDto(nzbUrl = "https://indexer.example/get.nzb")
        )

        val result = fetch(streams)

        assertEquals(listOf("https://cdn.example/a.mkv"), result.single().streams.map { it.url })
    }

    @Test
    fun `a raw addon response with a debrid clientResolve parses and its stream is hidden`() = runBlocking {
        val json = """{"streams":[{"url":"https://cdn.example/a.mkv"},{"name":"E","clientResolve":{"type":"debrid","infoHash":"$hash","isCached":true,"stream":{"raw":{"size":5}}}}]}"""
        val parsed = com.squareup.moshi.Moshi.Builder().build().adapter(StreamResponseDto::class.java).fromJson(json)!!

        assertEquals(listOf(false, true), parsed.streams!!.map { it.isUnplayableAddonStream() })
    }

    private fun stream(externalUrl: String? = null) = StreamDto(externalUrl = externalUrl)

    private suspend fun fetch(
        streams: List<StreamDto>
    ): List<AddonStreams> = (emissions(streams).last { it is NetworkResult.Success } as NetworkResult.Success).data

    private suspend fun emissions(
        streams: List<StreamDto>,
        videoId: String = "tt1341338",
        idPrefixes: List<String> = listOf("tt")
    ): List<NetworkResult<List<AddonStreams>>> {
        val addon = Addon(
            id = "addon", name = "Addon", version = "1", description = null, logo = null,
            baseUrl = "https://addon.example", catalogs = emptyList(), types = emptyList(),
            resources = listOf(AddonResource(name = "stream", types = listOf("movie"), idPrefixes = idPrefixes))
        )
        val api = mockk<AddonApi>()
        coEvery { api.getStreams(any()) } returns Response.success(StreamResponseDto(streams = streams))
        coEvery { api.getMeta(any()) } throws IllegalStateException("no meta")
        val addonRepository = mockk<AddonRepository>()
        every { addonRepository.getInstalledAddons() } returns flowOf(if (streams.isEmpty()) emptyList() else listOf(addon))
        val profileManager = mockk<ProfileManager>(relaxed = true)
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val repository = StreamRepositoryImpl(mockk<Context>(relaxed = true), api, addonRepository, profileManager)
        return repository.getStreamsFromAllAddons("movie", videoId).toList()
    }
}
