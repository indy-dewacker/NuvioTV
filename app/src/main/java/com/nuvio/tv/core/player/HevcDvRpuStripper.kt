package com.nuvio.tv.core.player

import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream

internal class ExposedByteArrayOutputStream(size: Int) : java.io.ByteArrayOutputStream(size) {
    fun backingArray(): ByteArray = buf
}

/**
 * Strips Dolby Vision RPU NAL units (HEVC NAL type 62) from an HEVC bitstream
 * on-the-fly, leaving the HDR10/HDR10+ base layer intact.
 */
@UnstableApi
internal object HevcDvRpuStripper {

    private const val NAL_TYPE_DV_RPU = 62

    /**
     * Rewrites a length-delimited (MP4/fMP4) sample directly into a reusable
     * ExposedByteArrayOutputStream, removing any NAL unit whose type is 62 (DV RPU).
     * Returns true if anything was stripped, false otherwise.
     */
    fun stripRpuLengthDelimited(
        sample: ByteArray,
        sampleLen: Int,
        nalLengthFieldLength: Int,
        out: ExposedByteArrayOutputStream
    ): Boolean {
        if (sampleLen < nalLengthFieldLength) return false
        out.reset()
        var pos = 0
        var changed = false
        while (pos + nalLengthFieldLength <= sampleLen) {
            var nalSize = 0
            for (i in 0 until nalLengthFieldLength) {
                nalSize = (nalSize shl 8) or (sample[pos + i].toInt() and 0xFF)
            }
            val nalStart = pos + nalLengthFieldLength
            if (nalSize <= 0 || nalStart + nalSize > sampleLen) return false
            val nalHeader = sample[nalStart].toInt()
            val nalType = (nalHeader ushr 1) and 0x3F
            val layerId =
                if (nalStart + 1 < sampleLen) {
                    ((nalHeader and 0x01) shl 5) or
                            ((sample[nalStart + 1].toInt() and 0xF8) ushr 3)
                } else {
                    0
                }
            val isRpu = nalType == NAL_TYPE_DV_RPU
            val isEnhancementLayer =
                layerId > 0
            val shouldDrop = isRpu || isEnhancementLayer
            if (shouldDrop) {
                changed = true
            } else {
                for (i in nalLengthFieldLength - 1 downTo 0) {
                    out.write((nalSize ushr (i * 8)) and 0xFF)
                }
                out.write(sample, nalStart, nalSize)
            }
            pos = nalStart + nalSize
        }
        return changed
    }

    private fun readLengthField(
        data: ByteArray,
        offset: Int,
        lengthBytes: Int
    ): Int {
        var value = 0
        for (i in 0 until lengthBytes) {
            value = (value shl 8) or (data[offset + i].toInt() and 0xFF)
        }
        return value
    }

    private const val NAL_TYPE_PREFIX_SEI = 39
    private const val SEI_PAYLOAD_TYPE_MASTERING_DISPLAY = 137
    private const val SEI_PAYLOAD_TYPE_CONTENT_LIGHT_LEVEL = 144

    /**
     * Scans for a Prefix SEI NAL (type 39) whose first payload is Mastering
     * Display Colour Volume (137) or Content Light Level Info (144) — i.e. the
     * base layer carries its own real HDR10 static metadata, independent of the
     * DV RPU. This is the actual discriminator between DV5 sources whose base
     * layer is directly viewable (safe to strip RPU) vs. ones that are only
     * valid via the DV reshaping curve (unsafe to strip). Every DV5 frame has
     * an RPU regardless — that's not a useful signal on its own.
     */
    fun containsHdr10StaticMetadataSei(
        sample: ByteArray,
        sampleLength: Int,
        nalUnitLengthFieldLength: Int
    ): Boolean {
        if (nalUnitLengthFieldLength !in 1..4) return false
        var offset = 0
        var found = false
        while (offset + nalUnitLengthFieldLength <= sampleLength) {
            val nalSize = readLengthField(sample, offset, nalUnitLengthFieldLength)
            offset += nalUnitLengthFieldLength
            if (nalSize <= 0 || offset + nalSize > sampleLength) break
            val nalType = (sample[offset].toInt() ushr 1) and 0x3F
            if (nalType == NAL_TYPE_PREFIX_SEI && nalSize >= 3) {
                // payload_type is a single byte here since 137/144 < 0xFF
                // (no 0xFF continuation prefix needed at these values).
                val payloadType = sample[offset + 2].toInt() and 0xFF
                if (payloadType == SEI_PAYLOAD_TYPE_MASTERING_DISPLAY ||
                    payloadType == SEI_PAYLOAD_TYPE_CONTENT_LIGHT_LEVEL) {
                    found = true
                }
            }
            offset += nalSize
        }
        return found
    }
}
