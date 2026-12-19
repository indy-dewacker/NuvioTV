package com.nuvio.tv.data.repository

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.IntroDbApi
import com.nuvio.tv.data.remote.api.IntroDbSegment
import com.nuvio.tv.data.remote.api.IntroDbSegmentsResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import retrofit2.Response

class SkipIntroRepositoryTmdbTest {
    private val introDbApi = mockk<IntroDbApi>()
    private val simkl = mockk<SimklIdResolver>()
    private val repository = SkipIntroRepository(
        introDbApi = introDbApi,
        aniSkipApi = mockk(),
        animeSkipApi = mockk(),
        simklResolver = simkl,
        animeSkipSettingsDataStore = mockk()
    )

    private val credits = Response.success(
        IntroDbSegmentsResponse(outro = IntroDbSegment(startSec = 100.0, endSec = 200.0))
    )

    @Test
    fun `a tmdb id gets no markers and no lookup of any kind`() = runBlocking {
        val result = repository.getMovieSkipIntervals("tmdb:603")

        assertTrue(result.isEmpty())
        coVerify(exactly = 0) { introDbApi.getSegments(any(), any(), any(), any()) }
        coVerify(exactly = 0) { simkl.resolveIds(any(), any(), any()) }
    }

    @Test
    fun `a tt id still resolves markers`() = runBlocking {
        assumeTrue(BuildConfig.INTRODB_API_URL.isNotEmpty())
        coEvery { introDbApi.getSegments("tt0133093", any(), any(), any()) } returns credits

        val result = repository.getMovieSkipIntervals("tt0133093")

        assertEquals(listOf(100.0 to 200.0), result.map { it.startTime to it.endTime })
    }

    @Test
    fun `a mal id still resolves markers through the simkl resolver`() = runBlocking {
        assumeTrue(BuildConfig.INTRODB_API_URL.isNotEmpty())
        coEvery { simkl.resolveIds("mal", "21", any()) } returns
            SimklIdResolver.ResolvedIds(simklId = 1L, type = "movie", imdb = "tt0000021")
        coEvery { introDbApi.getSegments("tt0000021", any(), any(), any()) } returns credits

        val result = repository.getMovieSkipIntervals("mal:21")

        assertEquals(listOf(100.0 to 200.0), result.map { it.startTime to it.endTime })
    }
}
