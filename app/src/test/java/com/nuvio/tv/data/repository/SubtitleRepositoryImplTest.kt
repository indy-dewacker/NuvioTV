package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.SubtitleItemDto
import com.nuvio.tv.data.remote.dto.SubtitleResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class SubtitleRepositoryImplTest {
    @Test
    fun `an srv1 id queries the subtitle addons like any id and returns what they return`() = runBlocking {
        val addon = Addon(
            id = "subs", name = "Subs", version = "1", description = null, logo = null,
            baseUrl = "https://subs.example", catalogs = emptyList(), types = emptyList(),
            resources = listOf(AddonResource(name = "subtitles", types = listOf("movie"), idPrefixes = null))
        )
        val urls = mutableListOf<String>()
        val api = mockk<AddonApi>()
        coEvery { api.getSubtitles(capture(urls)) } returns Response.success(
            SubtitleResponseDto(listOf(SubtitleItemDto(id = "1", url = "https://subs.example/1.srt", lang = "eng")))
        )
        val addonRepository = mockk<AddonRepositoryImpl>(relaxed = true) {
            every { getInstalledAddons() } returns flowOf(listOf(addon))
        }
        val repository = SubtitleRepositoryImpl(mockk<Context>(relaxed = true), api, addonRepository)

        val result = repository.getSubtitles("movie", "srv1:conn:item", null, null, null, null, null, null)

        assertEquals(1, urls.size)
        assertEquals(listOf("https://subs.example/1.srt"), result.map { it.url })
    }
}
