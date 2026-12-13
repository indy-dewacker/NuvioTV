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
class DataStoreAniListWriteQueueStorage(
    private val storeFor: (profileId: Int) -> DataStore<Preferences>
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AniListQueuedWrite.serializer())

    suspend fun read(profileId: Int): List<AniListQueuedWrite> =
        decode(storeFor(profileId).data.first())

    /**
     * Replaces the write already queued for the same entry and appends [write] at the end, unless the
     * queued one is a later watch ([aniListEventSupersedes]): then the queue stays as it is.
     */
    suspend fun put(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        val queued = queue.firstOrNull { it.entryKey == write.entryKey }
        if (queued != null && !aniListEventSupersedes(write.event, queued.event)) {
            queue
        } else {
            queue.filterNot { it.entryKey == write.entryKey } + write
        }
    }

    /** Removes [write] only while it is still the one queued for its entry. */
    suspend fun remove(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        queue.filterNot { it == write }
    }

    /** Removes the write queued for [write]'s entry when [write], now confirmed, supersedes it. */
    suspend fun removeSupersededBy(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        queue.filterNot { it.entryKey == write.entryKey && aniListEventSupersedes(write.event, it.event) }
    }

    suspend fun clear(profileId: Int) {
        storeFor(profileId).edit { preferences -> preferences.remove(QUEUE_KEY) }
    }

    fun count(profileId: Int): Flow<Int> =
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
