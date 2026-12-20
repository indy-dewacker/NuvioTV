package com.nuvio.tv.ui.screens.collection

import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionViewModelDependenciesTest {

    private val forbidden = listOf("Tmdb", "Trailer", "PosterOptions", "MetaRepository")

    private fun constructorTypeNames(type: Class<*>): List<String> =
        type.declaredConstructors.flatMap { it.parameterTypes.map { p -> p.name } }

    @Test
    fun `folder detail view model has no tmdb trailer rating or poster options dependency`() {
        val names = constructorTypeNames(FolderDetailViewModel::class.java)
        assertTrue("expected constructor params", names.size >= 5)
        val bad = names.filter { n -> forbidden.any { n.contains(it) } }
        assertTrue("forbidden dependencies: $bad", bad.isEmpty())
    }

    @Test
    fun `collection editor view model has no tmdb dependency`() {
        val names = constructorTypeNames(CollectionEditorViewModel::class.java)
        assertTrue("expected constructor params", names.size >= 4)
        val bad = names.filter { it.contains("Tmdb") }
        assertTrue("forbidden dependencies: $bad", bad.isEmpty())
    }

    @Test
    fun `collection editor ui state has no tmdb field`() {
        val fields = CollectionEditorUiState::class.java.declaredFields.map { it.name }
        assertTrue(fields.contains("showCatalogPicker"))
        assertTrue(fields.none { it.contains("tmdb", ignoreCase = true) })
    }
}
