package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DolbyVisionRpuAccumulatorTest {
    private val upgrades = mutableListOf<DolbyVisionRpuMetadata>()
    private val accumulator = DolbyVisionRpuAccumulator()

    private val mel = DolbyVisionRpuMetadata(7, DolbyVisionEnhancementLayer.MEL)
    private val fel = DolbyVisionRpuMetadata(7, DolbyVisionEnhancementLayer.FEL)
    private val melWithCm = DolbyVisionRpuMetadata(7, DolbyVisionEnhancementLayer.MEL, DolbyVisionCmVersion.CMV4_0)

    private fun add(metadata: DolbyVisionRpuMetadata) = accumulator.add(metadata) { upgrades += it }

    @Test
    fun `anything but a MEL profile 7 sample is final at once`() {
        assertTrue(add(fel))
        assertEquals(listOf(fel), upgrades)
    }

    @Test
    fun `a MEL stream is final only after three MEL samples`() {
        assertFalse(add(mel))
        assertFalse(add(mel))
        assertTrue(add(mel))
        assertEquals(listOf(mel), upgrades)
    }

    @Test
    fun `a later FEL sample or a first CM version upgrades the metadata`() {
        add(mel)
        add(melWithCm)
        add(mel)
        add(fel)

        assertEquals(listOf(mel, melWithCm, fel), upgrades)
    }
}
