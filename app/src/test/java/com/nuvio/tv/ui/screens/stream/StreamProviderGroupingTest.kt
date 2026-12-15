package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamProviderGroupingTest {
    private fun stream(name: String, addon: String) = Stream(
        name = name, title = null, description = null, url = name, ytId = null,
        infoHash = null, fileIdx = null, externalUrl = null, behaviorHints = null,
        addonName = addon, addonLogo = null
    )

    @Test fun `an addon's streams stay together and keep their order`() {
        val a1 = stream("a1", "AddonA")
        val b1 = stream("b1", "AddonB")
        val a2 = stream("a2", "AddonA")
        assertEquals(listOf(a1, a2, b1), groupStreamsByProvider(listOf(a1, b1, a2)))
    }

    @Test fun `addons are not reordered alphabetically and duplicate results are retained`() {
        val z = stream("z", "Zulu")
        val a = stream("a", "alpha")
        assertEquals(listOf(z, z, a), groupStreamsByProvider(listOf(z, a, z)))
        assertEquals(listOf(z, a), groupStreamsByProvider(listOf(z, a)))
        assertEquals(emptyList<Stream>(), groupStreamsByProvider(emptyList()))
    }

    @Test fun `grouping an already grouped list changes nothing so page expansion stays stable`() {
        val input = (1..120).map { stream("$it", if (it % 2 == 0) "Alpha" else "Zulu") }
        val grouped = groupStreamsByProvider(input)
        assertEquals(List(60) { "Zulu" }, grouped.take(60).map { it.addonName })
        assertEquals(grouped, groupStreamsByProvider(grouped))
    }
}
