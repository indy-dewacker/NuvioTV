package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.MetaDto
import com.nuvio.tv.data.remote.dto.MetaResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.core.network.NetworkResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response

class MetaRepositoryAioMetadataTest {

    private val id = "mal:59027"

    private fun addon(name: String, baseUrl: String) = Addon(
        id = name, name = name, version = "1", description = null, logo = null, baseUrl = baseUrl,
        catalogs = emptyList(), types = listOf(ContentType.SERIES), rawTypes = listOf("series"),
        resources = listOf(AddonResource(name = "meta", types = listOf("series"), idPrefixes = null)),
        idPrefixes = emptyList()
    )

    private fun repository(api: AddonApi, vararg addons: Addon): MetaRepositoryImpl {
        val context = mockk<Context>(relaxed = true) {
            every { getString(any()) } returns "Episode"
        }
        val addonRepository = mockk<AddonRepository>(relaxed = true) {
            every { getInstalledAddons() } returns flowOf(addons.toList())
        }
        return MetaRepositoryImpl(context, api, addonRepository)
    }

    private fun api(): AddonApi = mockk {
        coEvery { getMeta("https://crunchyroll.example/meta/series/mal%3A59027.json") } returns
            Response.success(MetaResponseDto(MetaDto(id = id, type = "series", name = "X", description = "Crunchyroll text")))
        coEvery { getMeta("https://aio.example/meta/series/mal%3A59027.json") } returns
            Response.success(MetaResponseDto(MetaDto(id = id, type = "series", name = "X", description = "MAL text")))
    }

    @Test
    fun `aiometadata meta wins although crunchyroll is installed first`() = runTest {
        val repo = repository(api(), addon("Crunchyroll", "https://crunchyroll.example"), addon("AIOMetadata", "https://aio.example"))
        assertEquals("MAL text", repo.getAioMetadataMeta("series", id)!!.description)
    }

    @Test
    fun `no aiometadata addon gives null`() = runTest {
        val repo = repository(api(), addon("Crunchyroll", "https://crunchyroll.example"))
        assertNull(repo.getAioMetadataMeta("series", id))
    }

    @Test
    fun `aiometadata without a meta gives null`() = runTest {
        val api = mockk<AddonApi> {
            coEvery { getMeta(any()) } returns Response.success(MetaResponseDto(meta = null))
        }
        val repo = repository(api, addon("AIOMetadata", "https://aio.example"))
        assertNull(repo.getAioMetadataMeta("series", id))
    }

    @Test
    fun `aiometadata fetch does not replace the cached preferred addon meta`() = runTest {
        val repo = repository(api(), addon("Crunchyroll", "https://crunchyroll.example"), addon("AIOMetadata", "https://aio.example"))
        val first = repo.getMetaFromAllAddons("series", id, null).first { it is NetworkResult.Success } as NetworkResult.Success
        assertEquals("Crunchyroll text", first.data.description)
        repo.getAioMetadataMeta("series", id)
        val again = repo.getMetaFromAllAddons("series", id, null).first { it is NetworkResult.Success } as NetworkResult.Success
        assertEquals("Crunchyroll text", again.data.description)
    }
}
