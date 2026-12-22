package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.AddonManifestDto
import com.nuvio.tv.data.remote.dto.MetaDto
import com.nuvio.tv.data.remote.dto.MetaResponseDto
import com.nuvio.tv.data.remote.dto.VideoDto
import com.nuvio.tv.domain.model.Meta
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Metadata cached per title belongs to the ordered list of enabled addons it was fetched under.
 * Runs on the real [AddonRepositoryImpl], driven through the preferences a profile switch or the
 * addon manager changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MetaRepositoryAddonListChangeTest {

    private val contentId = "tt0944947"
    private val x = "https://x.example"
    private val y = "https://y.example"

    @Test
    fun `switching to a profile with another addon shows that addon's meta`() = runTest {
        val harness = Harness(this, listOf(x))
        harness.openAndExpect("X")

        harness.urls.value = listOf(y)

        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `the old profile's meta is not served while the new profile's manifest is still loading`() = runTest {
        val harness = Harness(this, listOf(x))
        harness.openAndExpect("X")
        val gate = CompletableDeferred<Unit>().also { harness.yManifestGate = it }

        harness.urls.value = listOf(y)

        assertNull(harness.meta.getCachedMeta("series", contentId))
        assertTrue(harness.meta.getMetaFromAllAddons("series", contentId).last() is NetworkResult.Error)
        assertTrue(harness.meta.getMetaFromPrimaryAddon("series", contentId).last() is NetworkResult.Error)

        gate.complete(Unit)
        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `a lookup during a profile switch waits for the new profile's manifest`() = runTest {
        val harness = Harness(this, listOf(x))
        harness.openAndExpect("X")
        val gate = CompletableDeferred<Unit>().also { harness.yManifestGate = it }
        harness.urls.value = listOf(y)

        val all = async { harness.meta.getMetaFromAllAddons("series", contentId).last() }
        val primary = async { harness.meta.getMetaFromPrimaryAddon("series", contentId).last() }
        testScheduler.runCurrent()
        gate.complete(Unit)

        assertEquals("Y", all.await().meta().name)
        assertEquals("Y", primary.await().meta().name)
    }

    @Test
    fun `removing the first addon shows the next addon's meta`() = runTest {
        val harness = Harness(this, listOf(x, y))
        harness.openAndExpect("X")

        harness.addons.removeAddon(x)

        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `disabling the first addon shows the next addon's meta`() = runTest {
        val harness = Harness(this, listOf(x, y))
        harness.openAndExpect("X")

        harness.addons.setAddonEnabled(x, false)

        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `moving another addon to the top shows its meta`() = runTest {
        val harness = Harness(this, listOf(x, y))
        harness.openAndExpect("X")

        harness.addons.setAddonOrder(listOf(y, x))

        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `adding an addon and moving it to the top shows its meta`() = runTest {
        val harness = Harness(this, listOf(y))
        harness.openAndExpect("Y")

        harness.addons.addAddon(x)
        harness.addons.setAddonOrder(listOf(x, y))

        harness.expectNothingCachedThenMetaFrom("X")
    }

    @Test
    fun `an all-addons lookup still running for the old list does not supply the new one`() =
        lateAnswerFromTheOldListIsIgnored { getMetaFromAllAddons("series", contentId) }

    @Test
    fun `a primary-addon lookup still running for the old list does not supply the new one`() =
        lateAnswerFromTheOldListIsIgnored { getMetaFromPrimaryAddon("series", contentId) }

    @Test
    fun `a single-addon lookup still running for the old list does not supply the new one`() = runTest {
        val harness = Harness(this, listOf(x))
        val gate = CompletableDeferred<Unit>().also { harness.xGate = it }
        val old = async { harness.meta.getMeta(x, "series", contentId).last() }
        testScheduler.runCurrent()

        harness.urls.value = listOf(y)
        gate.complete(Unit)

        assertEquals("X", old.await().meta().name)
        harness.expectNothingCachedThenMetaFrom("Y")
    }

    @Test
    fun `an unchanged addon list keeps serving the cache`() = runTest {
        val harness = Harness(this, listOf(x, y))

        harness.openAndExpect("X")
        harness.openAndExpect("X")

        assertEquals("X", harness.meta.getCachedMeta("series", contentId)?.name)
        // One request for each kind of lookup, none for the repeats.
        assertEquals(listOf(metaUrl(x), metaUrl(x)), harness.metaRequests)
    }

    @Test
    fun `a change that leaves the enabled addons and their order alone keeps the cache`() = runTest {
        val harness = Harness(this, listOf(x, y))
        harness.addons.setAddonEnabled(y, false)
        harness.openAndExpect("X")

        harness.addons.removeAddon(y)
        harness.openAndExpect("X")

        assertEquals(2, harness.metaRequests.size)
    }

    @Test
    fun `a title fetched before any addon list loaded is served without a new request`() = runTest {
        val harness = Harness(this, emptyList())
        harness.meta.getMeta(x, "series", contentId).last()
        val waitedUntil = testScheduler.currentTime

        val result = harness.meta.getMetaFromAllAddons("series", contentId).last()

        assertEquals("X", result.meta().name)
        assertEquals("a cache hit must not wait for the addon list", waitedUntil, testScheduler.currentTime)
        assertEquals(listOf(metaUrl(x)), harness.metaRequests)
    }

    @Test
    fun `clearing the cache drops the meta of the current addon list`() = runTest {
        val harness = Harness(this, listOf(x))
        harness.openAndExpect("X")

        harness.meta.clearCache()

        harness.expectNothingCachedThenMetaFrom("X")
        assertEquals(4, harness.metaRequests.size)
    }

    private fun lateAnswerFromTheOldListIsIgnored(
        lookup: MetaRepositoryImpl.() -> Flow<NetworkResult<Meta>>
    ) = runTest {
        val harness = Harness(this, listOf(x))
        val gate = CompletableDeferred<Unit>().also { harness.xGate = it }
        val old = async { harness.meta.lookup().last() }
        testScheduler.runCurrent()

        harness.urls.value = listOf(y)
        val new = async { harness.meta.lookup().last() }
        testScheduler.runCurrent()
        // A lookup that joined the old request can only end once X answers, so let X answer
        // when the new one did not finish by itself.
        harness.awaitMetaRequest(metaUrl(y))
        gate.complete(Unit)

        assertEquals("X", old.await().meta().name)
        assertEquals("Y", new.await().meta().name)
        assertEquals("Y", harness.meta.lookup().last().meta().name)
    }

    private fun metaUrl(baseUrl: String) = "$baseUrl/meta/series/$contentId.json"

    private fun NetworkResult<Meta>.meta(): Meta = (this as NetworkResult.Success).data

    private inner class Harness(scope: TestScope, installed: List<String>) {
        val urls = MutableStateFlow(installed)
        private val enabledStates = MutableStateFlow(emptyMap<String, Boolean>())
        val metaRequests = CopyOnWriteArrayList<String>()

        /** Holds back X's metadata answer while set. */
        @Volatile
        var xGate: CompletableDeferred<Unit>? = null

        /** Holds back Y's manifest while set. */
        @Volatile
        var yManifestGate: CompletableDeferred<Unit>? = null

        private val api = mockk<AddonApi> {
            coEvery { getManifest(any()) } coAnswers {
                if (firstArg<String>().startsWith(y)) yManifestGate?.await()
                Response.success(
                    AddonManifestDto(
                        id = firstArg(),
                        name = firstArg(),
                        version = "1.0.0",
                        resources = listOf("meta"),
                        types = listOf("series")
                    )
                )
            }
            coEvery { getMeta(any()) } coAnswers {
                val url = firstArg<String>()
                metaRequests += url
                if (url.startsWith(x)) xGate?.await()
                metaResponse(if (url.startsWith(x)) "X" else "Y")
            }
        }

        private val preferences = mockk<AddonPreferences> {
            every { installedAddonUrls } returns urls
            every { addonEnabledStates } returns enabledStates
            every { userSetNames } returns flowOf(emptyMap())
            coEvery { addAddon(any()) } coAnswers {
                urls.value += firstArg<String>()
                true
            }
            coEvery { removeAddon(any()) } coAnswers {
                urls.value -= firstArg<String>()
                true
            }
            coEvery { setAddonOrder(any()) } coAnswers {
                urls.value = firstArg()
                true
            }
            coEvery { setAddonEnabled(any(), any()) } coAnswers {
                enabledStates.value += firstArg<String>() to secondArg<Boolean>()
                true
            }
        }

        private val context = mockk<Context>(relaxed = true) {
            every { getString(any()) } returns "Episode"
        }

        val addons = AddonRepositoryImpl(
            api = api,
            preferences = preferences,
            context = context,
            dispatcher = UnconfinedTestDispatcher(scope.testScheduler),
            clock = { 0L }
        )

        val meta = MetaRepositoryImpl(context = context, api = api, addonRepository = addons)

        /** Both lookups answer with [addon]'s metadata and its own episode. */
        suspend fun openAndExpect(addon: String) {
            val all = meta.getMetaFromAllAddons("series", contentId).last().meta()
            assertEquals(addon, all.name)
            assertEquals(listOf("$addon episode"), all.videos.map { it.title })
            assertEquals(addon, meta.getMetaFromPrimaryAddon("series", contentId).last().meta().name)
        }

        suspend fun expectNothingCachedThenMetaFrom(addon: String) {
            assertNull(meta.getCachedMeta("series", contentId))
            openAndExpect(addon)
            assertEquals(addon, meta.getCachedMeta("series", contentId)?.name)
        }

        /** Real-time wait: MetaRepositoryImpl sends its requests on Dispatchers.IO. */
        fun awaitMetaRequest(url: String) {
            val deadline = System.nanoTime() + 2_000_000_000L
            while (url !in metaRequests && System.nanoTime() < deadline) Thread.sleep(5)
        }
    }

    private fun metaResponse(addon: String) = Response.success(
        MetaResponseDto(
            meta = MetaDto(
                id = contentId,
                type = "series",
                name = addon,
                videos = listOf(VideoDto(id = "$contentId:1:1", title = "$addon episode", season = 1, episode = 1))
            )
        )
    )
}
