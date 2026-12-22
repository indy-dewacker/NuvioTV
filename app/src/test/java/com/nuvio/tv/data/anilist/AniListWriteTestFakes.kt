package com.nuvio.tv.data.anilist

import com.nuvio.tv.TestPreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException

/** AniList account state per profile, driven by the test. */
class FakeAniListAuth(private val activeProfileId: StateFlow<Int>) : AniListAuthRepository {
    private data class Account(val userId: Long, val token: String, val needsReconnection: Boolean)

    private val accounts = MutableStateFlow<Map<Int, Account>>(emptyMap())
    val markedNeedsReconnection = mutableListOf<Int>()

    /** Runs before each `isCurrent` check, so a test can switch account at that moment. */
    var beforeIsCurrent: suspend () -> Unit = {}

    fun connect(profileId: Int, userId: Long = 100L, token: String = "token-$profileId-$userId") {
        accounts.value = accounts.value + (profileId to Account(userId, token, needsReconnection = false))
    }

    override val state: StateFlow<AniListAuthState>
        get() = MutableStateFlow(stateOf(activeProfileId.value))

    override fun state(profileId: Int): Flow<AniListAuthState> = accounts.map { stateOf(profileId) }

    private fun stateOf(profileId: Int): AniListAuthState {
        val account = accounts.value[profileId] ?: return AniListAuthState.Disconnected
        return if (account.needsReconnection) {
            AniListAuthState.NeedsReconnection(account.userId, "user", null)
        } else {
            AniListAuthState.Connected(account.userId, "user", Long.MAX_VALUE)
        }
    }

    override suspend fun saveToken(profileId: Int, rawToken: String): Result<AniListAuthState.Connected> =
        error("not used")

    override suspend fun disconnect(profileId: Int) {
        accounts.value = accounts.value - profileId
    }

    override suspend fun markNeedsReconnection(profileId: Int) {
        markedNeedsReconnection += profileId
        val account = accounts.value[profileId] ?: return
        accounts.value = accounts.value + (profileId to account.copy(needsReconnection = true))
    }

    override suspend fun authScope(profileId: Int): AniListAuthScope? =
        accounts.value[profileId]?.let { AniListAuthScope(profileId, it.userId, it.token) }

    override suspend fun isCurrent(scope: AniListAuthScope): Boolean {
        beforeIsCurrent()
        return authScope(scope.profileId) == scope
    }
}

data class SavedEntry(val token: String, val mediaId: Long, val progress: Int, val status: AniListStatus)

/** AniList with one media per key; failures are queued per call. */
class FakeAniListApi : AniListApi {
    val media = mutableMapOf<AniListMediaKey, AniListMedia>()
    val lookups = mutableListOf<AniListMediaKey>()
    val saves = mutableListOf<SavedEntry>()
    /** The start date each save asked for, in step with [saves]. */
    val startDates = mutableListOf<AniListDate?>()
    /** The rewatch count each save asked for, in step with [saves]. */
    val repeats = mutableListOf<Int?>()
    /** Failures for saves AniList applies but whose answer never arrives. */
    val lostAnswers = ArrayDeque<Exception>()
    val deletes = mutableListOf<Long>()
    val saveFailures = ArrayDeque<Exception>()
    val lookupFailures = ArrayDeque<Exception>()

    /** While true every lookup fails as with no network. */
    var offline = false

    /** Runs between the lookup and the save, as a profile switch could. */
    var afterLookup: suspend () -> Unit = {}

    val requestCount: Int get() = lookups.size + saves.size

    fun anime(
        idMal: Long,
        mediaId: Long = idMal * 10,
        episodes: Int? = 64,
        format: String? = "TV",
        status: AniListStatus? = null,
        progress: Int = 0,
        hasStartDate: Boolean = true,
        repeat: Int = 0
    ) {
        media[AniListMediaKey.Mal(idMal)] = AniListMedia(
            id = mediaId,
            idMal = idMal,
            episodes = episodes,
            format = format,
            listEntry = status?.let { AniListEntry(mediaId, idMal, it, progress, episodes, format, null, listEntryId = mediaId + 1, hasStartDate = hasStartDate, repeat = repeat) }
        )
    }

    override suspend fun viewer(token: String): AniListViewer = error("not used")

    override suspend fun animeListCollection(token: String, userId: Long): List<AniListEntry> = error("not used")

    override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey): AniListMedia? {
        lookups += key
        if (offline) throw AniListApiException.Network(IOException("offline"))
        lookupFailures.removeFirstOrNull()?.let { throw it }
        return media[key].also { afterLookup() }
    }

    override suspend fun deleteEntry(token: String, listEntryId: Long) {
        deletes += listEntryId
        media.entries.firstOrNull { it.value.listEntry?.listEntryId == listEntryId }?.let { (key, current) ->
            media[key] = current.copy(listEntry = null)
        }
    }

    override suspend fun saveEntry(
        token: String,
        mediaId: Long,
        progress: Int,
        status: AniListStatus,
        startedAt: AniListDate?,
        repeat: Int?
    ): AniListEntry {
        saveFailures.removeFirstOrNull()?.let { throw it }
        saves += SavedEntry(token, mediaId, progress, status)
        startDates += startedAt
        repeats += repeat
        // Keep the list in step, as AniList would.
        media.entries.firstOrNull { it.value.id == mediaId }?.let { (key, current) ->
            val entry = AniListEntry(mediaId, current.idMal, status, progress, current.episodes, current.format, null, mediaId + 1, hasStartDate = true,
                repeat = repeat ?: current.listEntry?.repeat ?: 0)
            media[key] = current.copy(listEntry = entry)
            lostAnswers.removeFirstOrNull()?.let { throw it }
            return entry
        }
        return AniListEntry(mediaId, null, status, progress, null, null, null)
    }
}

class InMemoryQueueStores {
    val stores = mutableMapOf<Int, TestPreferencesStore>()

    fun storage(): DataStoreAniListWriteQueueStorage =
        DataStoreAniListWriteQueueStorage { profileId -> stores.getOrPut(profileId) { TestPreferencesStore() } }
}
