package com.nuvio.tv.domain.repository

import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.core.tracking.LibraryMembershipLookup
import com.nuvio.tv.core.tracking.libraryMembershipLookupOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface LibraryRepository {
    val isSyncing: Flow<Boolean>
    val libraryItems: Flow<List<LibraryEntry>>
    val membershipLookup: Flow<LibraryMembershipLookup>
        get() = libraryItems.map(::libraryMembershipLookupOf)

    fun isInLibrary(itemId: String, itemType: String): Flow<Boolean>
    fun isInWatchlist(itemId: String, itemType: String): Flow<Boolean>

    suspend fun toggleDefault(item: LibraryEntryInput)
}
