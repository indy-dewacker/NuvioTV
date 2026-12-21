package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateUtilsHlsProbeTest {

    private fun packet(pid: Int, pusi: Boolean, payload: ByteArray): ByteArray {
        val p = ByteArray(188) { 0xFF.toByte() }
        p[0] = 0x47
        p[1] = ((if (pusi) 0x40 else 0) or (pid shr 8)).toByte()
        p[2] = (pid and 0xFF).toByte()
        p[3] = 0x10
        payload.copyInto(p, 4)
        return p
    }

    private fun pat(pmtPid: Int) = packet(
        0, true,
        byteArrayOf(0, 0, 0xB0.toByte(), 13, 0, 1, 0xC1.toByte(), 0, 0, 0, 1, (0xE0 or (pmtPid shr 8)).toByte(), (pmtPid and 0xFF).toByte(), 0, 0, 0, 0)
    )

    private fun pmt(pmtPid: Int, videoPid: Int) = packet(
        pmtPid, true,
        byteArrayOf(
            0, 2, 0xB0.toByte(), 18, 0, 1, 0xC1.toByte(), 0, 0, 0xE1.toByte(), 0, 0xF0.toByte(), 0,
            0x1B, (0xE0 or (videoPid shr 8)).toByte(), (videoPid and 0xFF).toByte(), 0xF0.toByte(), 0,
            0, 0, 0, 0
        )
    )

    private fun pes(videoPid: Int, ptsUs: Long): ByteArray {
        val t = ptsUs * 90_000L / 1_000_000L
        val h = byteArrayOf(
            0, 0, 1, 0xE0.toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5,
            (0x21 or (((t shr 30) and 7) shl 1).toInt()).toByte(),
            ((t shr 22) and 0xFF).toByte(),
            ((((t shr 15) and 0x7F) shl 1) or 1).toInt().toByte(),
            ((t shr 7) and 0xFF).toByte(),
            (((t and 0x7F) shl 1) or 1).toInt().toByte()
        )
        return packet(videoPid, true, h)
    }

    private fun ts(vararg ptsUs: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(pat(0x100)); out.write(pmt(0x100, 0x101))
        ptsUs.forEach { out.write(pes(0x101, it)) }
        return out.toByteArray()
    }

    @Test
    fun `timestamps 40000us apart give 25 fps`() {
        val d = FrameRateUtils.detectFrameRateFromTsData(ts(0, 40_000, 80_000, 120_000, 160_000))!!
        assertEquals(25f, d.snapped, 0.001f)
    }

    @Test
    fun `fewer than two timestamps give null`() {
        assertNull(FrameRateUtils.detectFrameRateFromTsData(ts(0)))
        assertNull(FrameRateUtils.detectFrameRateFromTsData(ByteArray(10)))
    }

    @Test
    fun `master playlist declares frame rate`() {
        val info = FrameRateUtils.parseHlsPlaylist(
            "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,FRAME-RATE=23.976\nv/index.m3u8\n",
            "https://h/a/master.m3u8"
        )!!
        assertEquals(23.976f, info.declaredFrameRate!!, 0.001f)
        assertEquals("https://h/a/v/index.m3u8", info.nextUrl)
    }

    @Test
    fun `media playlist yields first segment`() {
        val info = FrameRateUtils.parseHlsPlaylist(
            "#EXTM3U\n#EXTINF:6,\nseg0.ts\n#EXTINF:6,\nseg1.ts\n", "https://h/a/v.m3u8"
        )!!
        assertNull(info.declaredFrameRate)
        assertEquals("https://h/a/seg0.ts", info.nextUrl)
    }
}
