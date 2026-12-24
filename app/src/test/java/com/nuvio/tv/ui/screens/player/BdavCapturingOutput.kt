package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals

internal class Sample(val timeUs: Long, val data: ByteArray, val flags: Int) {
    val size: Int get() = data.size
}

/** One track's formats and whole samples, as a BDAV reader writes them. */
internal class CapturingOutput : ExtractorOutput, TrackOutput {
    val formats = mutableListOf<Format>()
    val format: Format? get() = formats.lastOrNull()
    var trackType = C.TRACK_TYPE_UNKNOWN
    val samples = mutableListOf<Sample>()
    private var pending = byteArrayOf()
    override fun track(id: Int, type: Int): TrackOutput = also { trackType = type }
    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) = Unit
    override fun format(format: Format) { formats += format }
    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
        throw UnsupportedOperationException()
    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        val bytes = ByteArray(length)
        data.readBytes(bytes, 0, length)
        pending += bytes
    }
    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        assertEquals("sample data written whole", size, pending.size)
        samples += Sample(timeUs, pending, flags)
        pending = byteArrayOf()
    }
}
