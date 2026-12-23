package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.ByteBufferDataReader
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** /play redirects to /signed-a. Once that link is rejected, the next open asks /play again. */
class ParallelRangeExpiredRedirectTest {

    private val fileA = ByteArray(2_097_152) { (it * 31 + it / 251).toByte() }
    private val fileB = ByteArray(1_048_576) { (it * 17 + it / 241 + 5).toByte() }
    private val server = MockWebServer()
    private lateinit var play: Uri

    @Volatile private var redirectTo = "/signed-a"
    @Volatile private var playStatus = 302
    @Volatile private var failA: ((RecordedRequest) -> MockResponse?) = { null }

    private fun uriOf(url: String): Uri = mockk(relaxed = true) {
        every { this@mockk.toString() } returns url
        every { host } returns "127.0.0.1"
        every { path } returns "/file"
        every { getQueryParameter(any()) } returns null
    }

    @Before
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers { uriOf(firstArg()) }
        ParallelRangeDataSource.releaseRetainedSession()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/play" -> MockResponse().setResponseCode(playStatus).setHeader("Location", redirectTo)
                "/signed-a" -> failA(request) ?: serve(fileA, request)
                else -> serve(fileB, request)
            }
        }
        server.start()
        newStream()
    }

    @After
    fun tearDown() {
        ParallelRangeDataSource.releaseRetainedSession()
        server.shutdown()
        unmockkStatic(Uri::class)
    }

    /** A first playback of /play. One Uri per playback: mocked Uris are equal by identity. */
    private fun newStream() {
        ParallelRangeDataSource.releaseRetainedSession()
        play = uriOf(server.url("/play").toString())
        redirectTo = "/signed-a"
        failA = { null }
    }

    private fun RecordedRequest.start() =
        getHeader("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0

    private fun serve(file: ByteArray, request: RecordedRequest): MockResponse {
        val from = request.start()
        val to = minOf(request.getHeader("Range")?.substringAfter('-')?.toIntOrNull() ?: Int.MAX_VALUE, file.size - 1)
        return MockResponse().setResponseCode(206)
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("Content-Range", "bytes $from-$to/${file.size}")
            .setBody(Buffer().write(file, from, to - from + 1))
    }

    private fun expireA(status: Int = 403) {
        redirectTo = "/signed-b"
        failA = { MockResponse().setResponseCode(status) }
    }

    private fun factory() = ParallelRangeDataSource.Factory(
        OkHttpDataSource.Factory(OkHttpClient()),
        parallelConnections = 2,
        chunkSize = 256L * 1024L,
    )

    private fun spec(position: Long) = DataSpec.Builder().setUri(play).setPosition(position).build()

    private val arrayRead: (DataSource, ByteArrayOutputStream) -> Int = { source, out ->
        val target = ByteArray(64 * 1024)
        source.read(target, 0, target.size).also { if (it > 0) out.write(target, 0, it) }
    }

    private val byteBufferRead: (DataSource, ByteArrayOutputStream) -> Int = { source, out ->
        val target = ByteBuffer.allocateDirect(64 * 1024)
        (source as ByteBufferDataReader).read(target, target.capacity()).also {
            target.flip()
            out.write(ByteArray(target.remaining()).also(target::get))
        }
    }

    /** Appends to [out] until it holds [limit] bytes or the input ends. */
    private fun DataSource.readInto(
        out: ByteArrayOutputStream,
        limit: Int = Int.MAX_VALUE,
        read: (DataSource, ByteArrayOutputStream) -> Int = arrayRead,
    ) {
        while (out.size() < limit && read(this, out) != C.RESULT_END_OF_INPUT) Unit
    }

    /** Paths requested until the server has been quiet for a while. */
    private fun drainRequests(): List<String> =
        generateSequence { server.takeRequest(300, TimeUnit.MILLISECONDS) }.map { it.path.orEmpty() }.toList()

    /** Waits for the request that starts at [start]; the timeout only ends a failing run. */
    private fun assertRequested(start: Int) = assertTrue(
        "the chunk at $start was requested",
        generateSequence { server.takeRequest(10, TimeUnit.SECONDS) }.any { it.start() == start },
    )

    /** Reads past the bootstrap window, runs [fail], reads on into the failure, and returns the bytes read. */
    private fun DataSource.readUntilFailure(
        read: (DataSource, ByteArrayOutputStream) -> Int = arrayRead,
        fail: () -> Unit,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        readInto(out, limit = 300_000, read)
        fail()
        assertThrows(IOException::class.java) { readInto(out, read = read) }
        return out.toByteArray()
    }

    private fun assertRecovers(status: Int, read: (DataSource, ByteArrayOutputStream) -> Int) {
        newStream()
        val factory = factory()
        val first = factory.createDataSource()
        assertEquals(2_097_152L, first.open(spec(0)))
        assertArrayEquals(fileA.copyOfRange(0, 524_288), first.readUntilFailure(read) { expireA(status) })
        first.close()
        drainRequests()

        val second = factory.createDataSource()
        assertEquals("length after $status", 524_288L, second.open(spec(524_288)))
        assertEquals(server.url("/signed-b").toString(), second.uri.toString())
        val out = ByteArrayOutputStream()
        second.readInto(out, read = read)
        second.close()
        assertArrayEquals(fileB.copyOfRange(524_288, 1_048_576), out.toByteArray())

        val requests = drainRequests()
        assertEquals("/play asked once after $status", 1, requests.count { it == "/play" })
        assertEquals("/signed-a left alone after $status", 0, requests.count { it == "/signed-a" })
    }

    @Test
    fun `a rejected link is resolved again on the next open with array reads`() {
        for (status in listOf(403, 400, 401, 404, 410)) assertRecovers(status, arrayRead)
    }

    @Test
    fun `a rejected link is resolved again on the next open with byte buffer reads`() {
        for (status in listOf(403, 400, 401, 404, 410)) assertRecovers(status, byteBufferRead)
    }

    private fun assertRestartReadsB(factory: DataSource.Factory) {
        drainRequests()
        val source = factory.createDataSource()
        assertEquals(1_048_576L, source.open(spec(0)))
        val out = ByteArrayOutputStream()
        source.readInto(out)
        source.close()
        assertArrayEquals(fileB, out.toByteArray())
        assertEquals(0, drainRequests().count { it == "/signed-a" })
    }

    @Test
    fun `a restart from the beginning does not take the rejected link from the bootstrap window`() {
        val factory = factory()
        val first = factory.createDataSource()
        first.open(spec(0))
        first.readUntilFailure { expireA() }
        first.close()

        assertRestartReadsB(factory)
    }

    @Test
    fun `a bootstrap window that seeded another session is dropped with its link`() {
        val factory = factory()
        factory.createDataSource().run { open(spec(0)); close() }
        ParallelRangeDataSource.releaseRetainedSession()

        val requestsBefore = server.requestCount
        val second = factory.createDataSource()
        second.open(spec(0))
        assertEquals("answered by the bootstrap window", requestsBefore, server.requestCount)
        second.readUntilFailure { expireA() }
        second.close()

        assertRestartReadsB(factory)
    }

    @Test
    fun `prefetched windows of a rejected link are dropped`() {
        fun window(start: Int) = ParallelRangeDataSource.BootstrapCacheEntry(
            requestUri = play,
            startPosition = start.toLong(),
            resolvedUri = uriOf(server.url("/signed-a").toString()),
            totalFileLength = 2_097_152L,
            bootstrapData = fileA.copyOfRange(start, start + 1000),
            bootstrapSize = 1000,
            createdAtUptimeMs = 0L,
        )
        val factory = factory()
        val first = factory.createDataSource()
        first.open(spec(0))
        PrefetchWindowStore.putHead(window(0))
        PrefetchWindowStore.putTail(window(1_000_000))
        first.readUntilFailure { expireA() }
        first.close()

        assertRestartReadsB(factory)

        val tail = factory.createDataSource()
        tail.open(spec(1_000_000))
        val out = ByteArrayOutputStream()
        tail.readInto(out)
        tail.close()
        assertArrayEquals(fileB.copyOfRange(1_000_000, 1_048_576), out.toByteArray())
    }

    @Test
    fun `a reopen of the same source without a close also resolves again`() {
        val source = factory().createDataSource()
        source.open(spec(0))
        source.readUntilFailure { expireA() }

        assertEquals(524_288L, source.open(spec(524_288)))
        val out = ByteArrayOutputStream()
        source.readInto(out)
        source.close()
        assertArrayEquals(fileB.copyOfRange(524_288, 1_048_576), out.toByteArray())
    }

    @Test
    fun `when the add-on url is rejected too the open fails with its status`() {
        val factory = factory()
        val first = factory.createDataSource()
        first.open(spec(0))
        first.readUntilFailure {
            expireA(410)
            playStatus = 403
        }
        first.close()

        for (position in listOf(524_288L, 0L)) {
            val source = factory.createDataSource()
            val error = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) {
                source.open(spec(position))
            }
            assertEquals(403, error.responseCode)
            source.close()
        }
    }

    @Test
    fun `a rejected chunk ahead of the reader keeps the bytes before it readable`() {
        val factory = factory()
        val first = factory.createDataSource()
        first.open(spec(0))
        redirectTo = "/signed-b"
        failA = { if (it.start() >= 1_572_864) MockResponse().setResponseCode(403) else null }

        // Past 1 MiB the source prefetches further ahead, up to the rejected chunk.
        val out = ByteArrayOutputStream()
        first.readInto(out, limit = 1_100_000)
        assertRequested(1_572_864)

        assertThrows(IOException::class.java) { first.readInto(out) }
        first.close()
        assertArrayEquals(fileA.copyOfRange(0, 1_572_864), out.toByteArray())

        val second = factory.createDataSource()
        assertEquals(548_576L, second.open(spec(500_000)))
        second.close()
    }

    @Test
    fun `chunks ahead are requested while the chunk being read is still arriving`() {
        val source = factory().createDataSource()
        source.open(spec(0))
        failA = {
            if (it.start() == 1_048_576) serve(fileA, it).throttleBody(65_536, 250, TimeUnit.MILLISECONDS) else null
        }

        val out = ByteArrayOutputStream()
        source.readInto(out, limit = 1_100_000)
        assertRequested(1_572_864)

        source.readInto(out)
        source.close()
        assertArrayEquals(fileA, out.toByteArray())
    }

    @Test
    fun `failures that do not reject the link keep the warm session`() {
        val failures = mapOf(
            "429" to MockResponse().setResponseCode(429).setHeader("Retry-After", "0"),
            "503" to MockResponse().setResponseCode(503).setHeader("Retry-After", "0"),
            "500" to MockResponse().setResponseCode(500),
            "dropped" to MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
        )
        for ((name, response) in failures) {
            newStream()
            val factory = factory()
            val first = factory.createDataSource()
            first.open(spec(0))
            first.readUntilFailure {
                redirectTo = "/signed-b"
                failA = { response }
            }
            first.close()
            failA = { null }
            drainRequests()

            val second = factory.createDataSource()
            assertEquals(name, 1_572_864L, second.open(spec(524_288)))
            val out = ByteArrayOutputStream()
            second.readInto(out)
            second.close()
            assertArrayEquals(name, fileA.copyOfRange(524_288, 2_097_152), out.toByteArray())
            assertEquals(name, 0, drainRequests().count { it == "/play" })
        }
    }

    @Test
    fun `a healthy stream reopens without asking the add-on url again`() {
        val factory = factory()
        val first = factory.createDataSource()
        first.open(spec(0))
        first.readInto(ByteArrayOutputStream(), limit = 600_000)
        first.close()
        drainRequests()
        redirectTo = "/signed-b"

        val second = factory.createDataSource()
        assertEquals(1_572_864L, second.open(spec(524_288)))
        val out = ByteArrayOutputStream()
        second.readInto(out)
        second.close()
        assertArrayEquals(fileA.copyOfRange(524_288, 2_097_152), out.toByteArray())
        assertEquals(0, drainRequests().count { it == "/play" })
    }
}
