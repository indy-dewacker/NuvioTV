package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.LibraryPreferences
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.SavedLibraryItem
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** The library has no source choice: it is always the local library. */
class LibraryRepositoryLocalTest {
    @Test
    fun `library items are the local saved items, whatever their id scheme`() = runTest {
        val saved = listOf(saved("tt0944947"), saved("mal:1535"))
        val preferences = mockk<LibraryPreferences>(relaxed = true) {
            every { libraryItems } returns MutableStateFlow(saved)
        }

        val repository = LibraryRepositoryImpl(
            appContext = mockk<Context>(relaxed = true),
            libraryPreferences = preferences,
            metaRepository = mockk<MetaRepository>(relaxed = true),
            profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) },
            addonEventDispatcher = mockk(relaxed = true)
        )

        assertEquals(listOf("tt0944947", "mal:1535"), repository.libraryItems.first().map { it.id })
        val lookup = repository.membershipLookup.first()
        assertEquals(true, lookup.contains("mal:1535", "series"))
        assertEquals(false, lookup.contains("tt0000001", "series"))
    }

    @Test
    fun `toggling adds an absent item and removes a present one in the local library`() = runTest {
        val preferences = mockk<LibraryPreferences>(relaxed = true)
        coEvery { preferences.containsItem("tt0944947", "series", 1) } returnsMany listOf(false, true)

        val repository = LibraryRepositoryImpl(
            appContext = mockk<Context>(relaxed = true),
            libraryPreferences = preferences,
            metaRepository = mockk<MetaRepository>(relaxed = true),
            profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) },
            addonEventDispatcher = mockk(relaxed = true)
        )
        val input = LibraryEntryInput(itemId = "tt0944947", itemType = "series", title = "Game of Thrones")

        repository.toggleDefault(input)
        repository.toggleDefault(input)

        coVerifyOrder {
            preferences.addItem(match { it.id == "tt0944947" && it.type == "series" }, 1)
            preferences.removeItem("tt0944947", "series", 1)
        }
    }

    @Test
    fun `a tmdb id item with a tmdb number is stored under its tmdb id`() = runTest {
        val preferences = mockk<LibraryPreferences>(relaxed = true)
        coEvery { preferences.containsItem("tmdb:603", "movie", 1) } returns false

        val repository = LibraryRepositoryImpl(
            appContext = mockk<Context>(relaxed = true),
            libraryPreferences = preferences,
            metaRepository = mockk<MetaRepository>(relaxed = true),
            profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) },
            addonEventDispatcher = mockk(relaxed = true)
        )

        repository.toggleDefault(
            LibraryEntryInput(itemId = "tmdb:603", itemType = "movie", title = "The Matrix", tmdbId = 603)
        )

        coVerifyOrder {
            preferences.addItem(match { it.id == "tmdb:603" && it.type == "movie" && it.name == "The Matrix" }, 1)
        }
    }

    private fun saved(id: String) = SavedLibraryItem(
        id = id,
        type = "series",
        name = id,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        description = null,
        releaseInfo = null,
        genres = emptyList(),
        addonBaseUrl = null
    )
}
