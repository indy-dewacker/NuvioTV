package com.nuvio.tv.ui.screens.collection

import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CollectionSourceKeyTest {

    @Test
    fun `addon sources with distinct catalogs keep stable keys when reordered`() {
        val first = AddonCatalogCollectionSource(addonId = "addon", type = "movie", catalogId = "action")
        val second = AddonCatalogCollectionSource(addonId = "addon", type = "movie", catalogId = "scifi")

        val before = collectionSourceKeys(listOf(first, second))
        val after = collectionSourceKeys(listOf(second, first))

        assertNotEquals(before[0], before[1])
        assertEquals(before[0], after[1])
        assertEquals(before[1], after[0])
    }
}
