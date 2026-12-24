package com.nuvio.tv.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.TsExtractor
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The framing and gating the native rewriter is called with; the native code itself is stubbed. */
@UnstableApi
class DolbyVisionMp4RewriteTest {

    private data class RewriteCall(
        val sample: List<Byte>,
        val nalFormat: Int,
        val convert: Boolean,
        val stripDovi: Boolean,
        val stripHdr10Plus: Boolean,
        val zeroLevel5: Boolean
    )

    private val calls = mutableListOf<RewriteCall>()

    // Base-layer slice, Profile 7 RPU (type 62) and enhancement layer (type 63), as Media3 emits them.
    private val dv7AnnexBSample = byteArrayOf(
        0, 0, 0, 1, 0x26, 0x01, 0x11,
        0, 0, 0, 1, 0x7C, 0x01, 0x19, 0x08,
        0, 0, 0, 1, 0x7E, 0x01, 0x22
    )
    private val rewrittenSample = byteArrayOf(0, 0, 0, 1, 0x26, 0x01, 0x11, 0, 0, 0, 1, 0x7C, 0x01, 0x33)

    @Before
    fun setUp() {
        mockkObject(DoviBridge)
        every {
            DoviBridge.processVideoSampleNonAllocating(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
            )
        } answers {
            calls += RewriteCall(
                sample = arg<ByteArray>(0).take(arg<Int>(1)),
                nalFormat = arg(2),
                convert = arg(4),
                stripDovi = arg(7),
                stripHdr10Plus = arg(8),
                zeroLevel5 = arg(9)
            )
            rewrittenSample.copyInto(DoviBridge.rpuOutBuffer)
            rewrittenSample.size
        }
    }

    @After
    fun tearDown() = unmockkObject(DoviBridge)

    @Test
    fun `dv7 conversion hands mp4 samples to the rewriter as annex b and forwards the result`() {
        val out = feed(mockk<Mp4Extractor>(relaxed = true), dv7Format, dv7AnnexBSample, convert = true)

        assertEquals(listOf(call(convert = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    @Test
    fun `dv7 conversion hands fmp4 samples to the rewriter as annex b and forwards the result`() {
        val out = feed(mockk<FragmentedMp4Extractor>(relaxed = true), dv7Format, dv7AnnexBSample, convert = true)

        assertEquals(listOf(call(convert = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    @Test
    fun `dv strip hands mp4 samples to the rewriter as annex b`() {
        val out = feed(mockk<Mp4Extractor>(relaxed = true), dv7Format, dv7AnnexBSample, stripDovi = true)

        assertEquals(listOf(call(stripDovi = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    @Test
    fun `hdr10plus strip hands plain hevc mp4 samples to the rewriter as annex b`() {
        val out = feed(mockk<Mp4Extractor>(relaxed = true), hevcFormat, dv7AnnexBSample, stripHdr10Plus = true)

        assertEquals(listOf(call(stripHdr10Plus = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    @Test
    fun `level 5 zeroing hands mp4 samples to the rewriter as annex b`() {
        val out = feed(mockk<Mp4Extractor>(relaxed = true), dv7Format, dv7AnnexBSample, zeroLevel5 = true)

        assertEquals(listOf(call(zeroLevel5 = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    @Test
    fun `h264 mp4 samples are never parsed as hevc nal units`() {
        val avcFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setCodecs("avc1.640028")
            .build()
        // Read as HEVC, an IDR slice header (0x65) looks like an enhancement layer and would be dropped.
        val avcSample = byteArrayOf(0, 0, 0, 1, 0x65, 0x88.toByte(), 0x44)

        val out = feed(
            mockk<Mp4Extractor>(relaxed = true), avcFormat, avcSample,
            stripDovi = true, stripHdr10Plus = true
        )

        assertEquals(emptyList<RewriteCall>(), calls)
        assertArrayEquals(avcSample, out)
    }

    @Test
    fun `h264 ts samples are never parsed as hevc nal units`() {
        val avcFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setCodecs("avc1.640028")
            .build()
        val avcSample = byteArrayOf(0, 0, 0, 1, 0x65, 0x88.toByte(), 0x44)

        val out = feed(
            mockk<TsExtractor>(relaxed = true), avcFormat, avcSample,
            stripDovi = true, stripHdr10Plus = true
        )

        assertEquals(emptyList<RewriteCall>(), calls)
        assertArrayEquals(avcSample, out)
    }

    @Test
    fun `encrypted fmp4 samples pass through unchanged with their encryption data`() {
        // Signal byte and IV, as FragmentedMp4Extractor writes them ahead of the sample.
        val encryptionData = byteArrayOf(8, 1, 2, 3, 4, 5, 6, 7, 8)
        val formats = mutableListOf<Format>()

        val out = feed(
            mockk<FragmentedMp4Extractor>(relaxed = true), dv7Format, dv7AnnexBSample,
            convert = true, stripHdr10Plus = true,
            encryptionData = encryptionData, formats = formats
        )

        assertEquals(emptyList<RewriteCall>(), calls)
        assertArrayEquals(encryptionData + dv7AnnexBSample, out)
        assertEquals(dv7Format, formats.last())
    }

    @Test
    fun `ts samples still reach the rewriter as annex b`() {
        val out = feed(mockk<TsExtractor>(relaxed = true), hevcFormat, dv7AnnexBSample, stripHdr10Plus = true)

        assertEquals(listOf(call(stripHdr10Plus = true)), calls)
        assertArrayEquals(rewrittenSample, out)
    }

    private val dv7Format = Format.Builder()
        .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
        .setCodecs("dvhe.07.06")
        .build()

    private val hevcFormat = Format.Builder()
        .setSampleMimeType(MimeTypes.VIDEO_H265)
        .setCodecs("hvc1.2.4.L153.B0")
        .build()

    private fun call(
        convert: Boolean = false,
        stripDovi: Boolean = false,
        stripHdr10Plus: Boolean = false,
        zeroLevel5: Boolean = false
    ) = RewriteCall(dv7AnnexBSample.toList(), 0, convert, stripDovi, stripHdr10Plus, zeroLevel5)

    /** Runs one sample through the wrapped [extractor] and returns the sample the player receives. */
    private fun feed(
        extractor: Extractor,
        format: Format,
        sample: ByteArray,
        convert: Boolean = false,
        stripDovi: Boolean = false,
        stripHdr10Plus: Boolean = false,
        zeroLevel5: Boolean = false,
        encryptionData: ByteArray? = null,
        formats: MutableList<Format> = mutableListOf()
    ): ByteArray {
        var written = ByteArray(0)
        var committed: ByteArray? = null
        val track = mockk<TrackOutput>(relaxed = true)
        fun append(data: ParsableByteArray, length: Int) {
            val chunk = ByteArray(length)
            data.readBytes(chunk, 0, length)
            written += chunk
        }
        every { track.sampleData(any<ParsableByteArray>(), any()) } answers { append(firstArg(), secondArg()) }
        every { track.sampleData(any<ParsableByteArray>(), any(), any()) } answers { append(firstArg(), secondArg()) }
        every { track.sampleMetadata(any(), any(), any(), any(), any()) } answers {
            committed = written.takeLast(thirdArg<Int>()).toByteArray()
        }
        every { track.format(capture(formats)) } returns Unit
        val playerOutput = mockk<ExtractorOutput>(relaxed = true)
        every { playerOutput.track(any(), C.TRACK_TYPE_VIDEO) } returns track
        val wrappedOutput = slot<ExtractorOutput>()
        every { extractor.init(capture(wrappedOutput)) } returns Unit

        DolbyVisionExtractorsFactory(
            delegate = ExtractorsFactory { arrayOf(extractor) },
            config = DolbyVisionConversionConfig(active = convert),
            stripDvRpu = stripDovi,
            stripHdr10PlusSei = stripHdr10Plus,
            zeroDoviLevel5 = zeroLevel5
        ).createExtractors().single().init(playerOutput)

        val video = wrappedOutput.captured.track(1, C.TRACK_TYPE_VIDEO)
        video.format(format)
        var flags = C.BUFFER_FLAG_KEY_FRAME
        var size = sample.size
        var cryptoData: TrackOutput.CryptoData? = null
        if (encryptionData != null) {
            video.sampleData(
                ParsableByteArray(encryptionData), encryptionData.size, TrackOutput.SAMPLE_DATA_PART_ENCRYPTION
            )
            flags = flags or C.BUFFER_FLAG_ENCRYPTED
            size += encryptionData.size
            cryptoData = TrackOutput.CryptoData(C.CRYPTO_MODE_AES_CTR, ByteArray(16), 0, 0)
        }
        video.sampleData(ParsableByteArray(sample), sample.size, TrackOutput.SAMPLE_DATA_PART_MAIN)
        video.sampleMetadata(1000L, flags, size, 0, cryptoData)
        return checkNotNull(committed)
    }
}
