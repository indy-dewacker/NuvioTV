package com.nuvio.tv.core.player

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.H265Reader
import androidx.media3.extractor.ts.SeiReader
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Media3's TS readers send sample bytes before they call format(): none of them may get lost. */
@UnstableApi
class DolbyVisionTsFirstSampleTest {

    private val rewritten = bytes(0, 0, 0, 1, 0x26, 0x01, 0x33)
    private val rewriterInputs = mutableListOf<ByteArray>()

    @Before
    fun setUp() {
        mockkObject(DoviBridge)
        every {
            DoviBridge.processVideoSampleNonAllocating(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
            )
        } answers {
            rewriterInputs += arg<ByteArray>(0).copyOf(arg<Int>(1))
            // 0 means "nothing to change": the source sample is forwarded.
            if (rewriterInputs.size > 1) return@answers 0
            rewritten.copyInto(DoviBridge.rpuOutBuffer)
            rewritten.size
        }
    }

    @After
    fun tearDown() = unmockkObject(DoviBridge)

    @Test
    fun `the first hevc sample reaches the rewriter and the player complete`() {
        val plain = readHevc(wrapped = false)
        val wrapped = readHevc(wrapped = true)

        assertEquals(2, plain.samples.size)
        assertTrue(plain.bytesBeforeFormat > 0)
        assertArrayEquals(plain.samples[0], rewriterInputs[0])
        assertArrayEquals(rewritten, wrapped.samples[0])
        assertArrayEquals(plain.samples[1], wrapped.samples[1])
    }

    @Test
    fun `the first hevc sample is complete when the rewriter changes nothing`() {
        rewriterInputs += ByteArray(0)

        val plain = readHevc(wrapped = false)
        val wrapped = readHevc(wrapped = true)

        assertArrayEquals(plain.samples[0], wrapped.samples[0])
        assertArrayEquals(plain.samples[1], wrapped.samples[1])
    }

    @Test
    fun `h264 bytes sent before the format pass through unchanged`() {
        val sink = SampleSink()
        val track = wrap(sink)
        val head = bytes(0, 0, 0, 1, 0x67, 0x64)
        val tail = bytes(0, 0, 0, 1, 0x65, 0x88)

        track.sampleData(ParsableByteArray(head), head.size)
        track.format(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build())
        track.sampleData(ParsableByteArray(tail), tail.size)
        track.sampleMetadata(0L, C.BUFFER_FLAG_KEY_FRAME, head.size + tail.size, 0, null)

        assertArrayEquals(head + tail, sink.samples.single())
        assertEquals(emptyList<ByteArray>(), rewriterInputs)
    }

    @Test
    fun `a sample ending before any format leaves the next sample complete`() {
        val sink = SampleSink()
        val track = wrap(sink)
        val first = bytes(0, 0, 0, 1, 0x02, 0x01, 0x11)
        val secondHead = bytes(0, 0, 0, 1, 0x40, 0x01)
        val secondTail = bytes(0, 0, 0, 1, 0x26, 0x01, 0x22)
        rewriterInputs += ByteArray(0)

        track.sampleData(ParsableByteArray(first + secondHead), first.size + secondHead.size)
        track.sampleMetadata(0L, 0, first.size, secondHead.size, null)
        track.format(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build())
        track.sampleData(ParsableByteArray(secondTail), secondTail.size)
        track.sampleMetadata(1L, C.BUFFER_FLAG_KEY_FRAME, secondHead.size + secondTail.size, 0, null)

        assertArrayEquals(first, sink.samples[0])
        assertArrayEquals(secondHead + secondTail, sink.samples[1])
    }

    /** Cuts samples out of the written bytes by size and offset, as Media3's SampleQueue does. */
    private class SampleSink : TrackOutput {
        private var written = ByteArray(0)
        val samples = mutableListOf<ByteArray>()
        var bytesBeforeFormat = -1

        override fun format(format: Format) {
            if (bytesBeforeFormat < 0) bytesBeforeFormat = written.size
        }

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            throw UnsupportedOperationException()

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            val chunk = ByteArray(length)
            data.readBytes(chunk, 0, length)
            written += chunk
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
            val end = written.size - offset
            samples += written.copyOfRange(end - size, end)
        }
    }

    private fun output(video: TrackOutput) = object : ExtractorOutput {
        override fun track(id: Int, type: Int) = video
        override fun endTracks() {}
        override fun seekMap(seekMap: SeekMap) {}
    }

    private fun wrapOutput(player: ExtractorOutput): ExtractorOutput {
        val extractor = mockk<TsExtractor>(relaxed = true)
        val wrapped = slot<ExtractorOutput>()
        every { (extractor as Extractor).init(capture(wrapped)) } returns Unit
        DolbyVisionExtractorsFactory(
            delegate = ExtractorsFactory { arrayOf(extractor) },
            config = DolbyVisionConversionConfig(active = false),
            stripHdr10PlusSei = true
        ).createExtractors().single().init(player)
        return wrapped.captured
    }

    private fun wrap(sink: SampleSink) = wrapOutput(output(sink)).track(1, C.TRACK_TYPE_VIDEO)

    /** Three access units through Media3's H265Reader, fed one TS packet payload at a time. */
    private fun readHevc(wrapped: Boolean): SampleSink {
        val sink = SampleSink()
        val reader = H265Reader(SeiReader(emptyList(), MimeTypes.VIDEO_MP2T), MimeTypes.VIDEO_MP2T)
        val player = output(sink)
        reader.createTracks(if (wrapped) wrapOutput(player) else player, TsPayloadReader.TrackIdGenerator(1, 1))

        val aud = bytes(0, 0, 0, 1, 0x46, 0x01, 0x50)
        val parameterSets = bytes(
            0, 0, 0, 1, 0x40, 0x01, 0x0C, 0x01, 0xFF, 0xFF, 0x01, 0x60, 0x00, 0x00, 0x03, 0x00,
            0x90, 0x00, 0x00, 0x03, 0x00, 0x00, 0x03, 0x00, 0x5D, 0x95, 0x98, 0x09,
            0, 0, 0, 1, 0x42, 0x01, 0x01, 0x01, 0x60, 0x00, 0x00, 0x03, 0x00, 0x90, 0x00, 0x00,
            0x03, 0x00, 0x00, 0x03, 0x00, 0x5D, 0xA0, 0x02, 0x80, 0x80, 0x2D, 0x16, 0x59, 0x59,
            0xA4, 0x93, 0x2B, 0xC0, 0x5A, 0x70, 0x80, 0x00, 0x00, 0x03, 0x00, 0x80, 0x00, 0x00,
            0x0C, 0x84,
            0, 0, 0, 1, 0x44, 0x01, 0xC1, 0x72, 0xB4, 0x62, 0x40
        )
        fun slice(type: Int, length: Int) =
            bytes(0, 0, 0, 1, type, 0x01, 0xAF) + ByteArray(length) { (it % 100 + 1).toByte() }

        val accessUnits = listOf(
            aud + parameterSets + slice(0x26, 600),
            aud + slice(0x02, 300),
            aud + slice(0x02, 300)
        )
        accessUnits.forEachIndexed { index, unit ->
            reader.packetStarted(index * 40_000L, TsPayloadReader.FLAG_DATA_ALIGNMENT_INDICATOR)
            unit.toList().chunked(TS_PAYLOAD_BYTES).forEach {
                reader.consume(ParsableByteArray(it.toByteArray()))
            }
            reader.packetFinished(false)
        }
        return sink
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private companion object {
        // Smaller than the parameter sets, so format() comes several packets into the sample.
        const val TS_PAYLOAD_BYTES = 32
    }
}
