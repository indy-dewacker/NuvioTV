package com.nuvio.tv.data.anilist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A write AniList has not confirmed yet. [userId] is the AniList account it was made for, so it is
 * never sent to another account; the token is not kept here, a drain takes the profile's current one.
 */
@Serializable
data class AniListQueuedWrite(
    val entryKey: String,
    val userId: Long,
    val event: AniListWriteEvent
)

/** Per-profile, persistent, ordered queue holding at most one write per entry key. */
interface AniListWriteQueueStorage {
    suspend fun read(profileId: Int): List<AniListQueuedWrite>

    /** Replaces any write already queued for the same entry, and appends [write] at the end. */
    suspend fun put(profileId: Int, write: AniListQueuedWrite)

    /** Removes [write] only while it is still the one queued for its entry. */
    suspend fun remove(profileId: Int, write: AniListQueuedWrite)

    suspend fun removeEntry(profileId: Int, entryKey: String)

    suspend fun clear(profileId: Int)

    fun count(profileId: Int): Flow<Int>
}

class DataStoreAniListWriteQueueStorage(
    private val storeFor: (profileId: Int) -> DataStore<Preferences>
) : AniListWriteQueueStorage {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AniListQueuedWrite.serializer())

    override suspend fun read(profileId: Int): List<AniListQueuedWrite> =
        decode(storeFor(profileId).data.first())

    override suspend fun put(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        queue.filterNot { it.entryKey == write.entryKey } + write
    }

    override suspend fun remove(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        queue.filterNot { it == write }
    }

    override suspend fun removeEntry(profileId: Int, entryKey: String) = update(profileId) { queue ->
        queue.filterNot { it.entryKey == entryKey }
    }

    override suspend fun clear(profileId: Int) {
        storeFor(profileId).edit { preferences -> preferences.remove(QUEUE_KEY) }
    }

    override fun count(profileId: Int): Flow<Int> =
        storeFor(profileId).data.map { decode(it).size }.distinctUntilChanged()

    private suspend fun update(profileId: Int, transform: (List<AniListQueuedWrite>) -> List<AniListQueuedWrite>) {
        storeFor(profileId).edit { preferences ->
            val next = transform(decode(preferences))
            if (next.isEmpty()) {
                preferences.remove(QUEUE_KEY)
            } else {
                preferences[QUEUE_KEY] = json.encodeToString(serializer, next)
            }
        }
    }

    // An unreadable queue (written by a future, incompatible version) is dropped rather than crashing writes.
    private fun decode(preferences: Preferences): List<AniListQueuedWrite> =
        preferences[QUEUE_KEY]?.let { raw -> runCatching { json.decodeFromString(serializer, raw) }.getOrNull() }
            .orEmpty()

    companion object {
        const val FEATURE_NAME = "anilist_write_queue"
        private val QUEUE_KEY = stringPreferencesKey("pending_writes")
    }
}
