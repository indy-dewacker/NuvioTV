package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.LibrarySyncService
import com.nuvio.tv.data.local.LibraryPreferences
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.SavedLibraryItem
import com.nuvio.tv.domain.repository.MetaRepository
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
            librarySyncService = mockk<LibrarySyncService>(relaxed = true),
            authManager = mockk<AuthManager>(relaxed = true),
            metaRepository = mockk<MetaRepository>(relaxed = true),
            profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) },
            addonEventDispatcher = mockk(relaxed = true)
        )

        assertEquals(listOf("tt0944947", "mal:1535"), repository.libraryItems.first().map { it.id })
        val lookup = repository.membershipLookup.first()
        assertEquals(true, lookup.contains("mal:1535", "series"))
        assertEquals(false, lookup.contains("tt0000001", "series"))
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
        imdbRating = null,
        genres = emptyList(),
        addonBaseUrl = null
    )
}
