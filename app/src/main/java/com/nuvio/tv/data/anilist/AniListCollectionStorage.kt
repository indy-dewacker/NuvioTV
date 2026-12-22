package com.nuvio.tv.data.anilist

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The last complete AniList anime list of one profile's AniList account. */
data class AniListCollectionSnapshot(val userId: Long, val entries: List<AniListEntry>)

/** Per-profile disk copy of the AniList collection. */
interface AniListCollectionStorage {
    suspend fun load(profileId: Int): AniListCollectionSnapshot?
    suspend fun save(profileId: Int, snapshot: AniListCollectionSnapshot)
    suspend fun remove(profileId: Int)
}

class AndroidAniListCollectionStorage(
    private val factory: ProfileDataStoreFactory
) : AniListCollectionStorage {
    override suspend fun load(profileId: Int): AniListCollectionSnapshot? =
        factory.get(profileId, FEATURE_NAME).data.first()[SNAPSHOT]?.let(AniListCollectionCodec::decode)

    override suspend fun save(profileId: Int, snapshot: AniListCollectionSnapshot) {
        factory.get(profileId, FEATURE_NAME).edit { preferences ->
            // A deleted profile's store must not be recreated by a refresh that finishes late.
            if (factory.isProfileDeleted(profileId)) return@edit
            preferences[SNAPSHOT] = AniListCollectionCodec.encode(snapshot)
        }
    }

    override suspend fun remove(profileId: Int) {
        factory.get(profileId, FEATURE_NAME).edit { preferences -> preferences.remove(SNAPSHOT) }
    }

    companion object {
        const val FEATURE_NAME = "anilist_collection"
        private val SNAPSHOT = stringPreferencesKey("snapshot")
    }
}

internal object AniListCollectionCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(snapshot: AniListCollectionSnapshot): String = json.encodeToString(
        StoredCollection(
            userId = snapshot.userId,
            entries = snapshot.entries.map { entry ->
                StoredEntry(
                    mediaId = entry.mediaId,
                    idMal = entry.idMal,
                    status = entry.status.name,
                    progress = entry.progress,
                    episodes = entry.episodes,
                    format = entry.format,
                    updatedAt = entry.updatedAtEpochSec,
                    hasStartDate = entry.hasStartDate.takeUnless { entry.detailsUnknown },
                    hasScore = entry.hasScore.takeUnless { entry.detailsUnknown },
                    hasCompletionDate = entry.hasCompletionDate.takeUnless { entry.detailsUnknown }
                )
            }
        )
    )

    /** Null for a payload this version cannot read in full: a partial list is never shown. */
    fun decode(payload: String): AniListCollectionSnapshot? = runCatching {
        val stored = json.decodeFromString<StoredCollection>(payload)
        AniListCollectionSnapshot(
            userId = stored.userId,
            entries = stored.entries.map { entry ->
                AniListEntry(
                    mediaId = entry.mediaId,
                    idMal = entry.idMal,
                    status = AniListStatus.valueOf(entry.status),
                    progress = entry.progress,
                    episodes = entry.episodes,
                    format = entry.format,
                    updatedAtEpochSec = entry.updatedAt,
                    hasStartDate = entry.hasStartDate == true,
                    hasScore = entry.hasScore == true,
                    hasCompletionDate = entry.hasCompletionDate == true,
                    detailsUnknown = entry.hasStartDate == null || entry.hasScore == null ||
                        entry.hasCompletionDate == null
                )
            }
        )
    }.getOrNull()

    @Serializable
    private data class StoredCollection(val userId: Long, val entries: List<StoredEntry>)

    @Serializable
    private data class StoredEntry(
        val mediaId: Long,
        val idMal: Long? = null,
        val status: String,
        val progress: Int,
        val episodes: Int? = null,
        val format: String? = null,
        val updatedAt: Long? = null,
        val hasStartDate: Boolean? = null,
        val hasScore: Boolean? = null,
        val hasCompletionDate: Boolean? = null
    )
}
