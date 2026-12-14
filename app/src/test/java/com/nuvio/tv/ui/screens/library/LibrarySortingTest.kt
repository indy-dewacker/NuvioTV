package com.nuvio.tv.ui.screens.library

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.domain.model.LibraryEntry
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibrarySortingTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `the library is the local one and offers only local sort options`() = runTest {
        val f = fixture()
        runCurrent()
        assertEquals(LibrarySortOption.LocalOptions, f.viewModel.uiState.value.availableSortOptions)
        assertEquals(LibrarySortOption.DEFAULT, f.viewModel.uiState.value.selectedSortOption)
    }

    @Test
    fun `every local sort option orders the entries`() = runTest {
        val f = fixture()
        runCurrent()
        val expected = mapOf(
            LibrarySortOption.ADDED_DESC to listOf("The Alpha", "Bravo", "Zulu"),
            LibrarySortOption.ADDED_ASC to listOf("Zulu", "Bravo", "The Alpha"),
            LibrarySortOption.TITLE_ASC to listOf("The Alpha", "Bravo", "Zulu"),
            LibrarySortOption.TITLE_DESC to listOf("Zulu", "Bravo", "The Alpha")
        )
        for ((option, names) in expected) {
            f.viewModel.onSelectSortOption(option)
            runCurrent()
            assertEquals(option.name, names, f.viewModel.uiState.value.visibleItems.map { it.name })
        }
    }

    private fun fixture(): LibraryViewModelTestFixture {
        val f = LibraryViewModelTestFixture()
        f.items.value = listOf(
            entry("tt1", "Zulu", 1L),
            entry("mal:2", "The Alpha", 3L),
            entry("tt3", "Bravo", 2L)
        )
        return f
    }

    private fun entry(id: String, name: String, listedAt: Long) = LibraryEntry(
        id = id,
        type = "movie",
        name = name,
        poster = null,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList(),
        addonBaseUrl = null,
        listedAt = listedAt
    )
}
