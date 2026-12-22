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
    val event: AniListWriteEvent,
    /** Tells two submissions of the same mark apart, so confirming the older one keeps the newer. */
    val submissionId: String = ""
)

/** Per-profile, persistent queue; the writes for one entry are kept in the order they were made. */
class DataStoreAniListWriteQueueStorage(
    private val storeFor: (profileId: Int) -> DataStore<Preferences>
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AniListQueuedWrite.serializer())

    suspend fun read(profileId: Int): List<AniListQueuedWrite> =
        decode(storeFor(profileId).data.first())

    /**
     * Appends [write], merging it only with the last write queued for its entry ([mergeAniListEvents]);
     * when that older one already covers it, the queue stays as it is. A removal drops all of the
     * entry's writes before it.
     */
    suspend fun put(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        if (write.event is AniListWriteEvent.Removed) {
            return@update queue.filterNot { it.entryKey == write.entryKey } + write
        }
        val last = queue.lastOrNull { it.entryKey == write.entryKey } ?: return@update queue + write
        when (mergeAniListEvents(last.event, write.event)) {
            null -> queue + write
            write.event -> queue - last + write
            else -> queue
        }
    }

    /** Removes [write] only while it is still queued. */
    suspend fun remove(profileId: Int, write: AniListQueuedWrite) = update(profileId) { queue ->
        queue.filterNot { it == write }
    }

    suspend fun clear(profileId: Int) {
        storeFor(profileId).edit { preferences -> preferences.remove(QUEUE_KEY) }
    }

    /** The queued writes, oldest first. */
    fun writes(profileId: Int): Flow<List<AniListQueuedWrite>> =
        storeFor(profileId).data.map(::decode).distinctUntilChanged()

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
