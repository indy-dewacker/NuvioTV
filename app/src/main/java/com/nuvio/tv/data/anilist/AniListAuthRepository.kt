package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okio.ByteString.Companion.decodeBase64

sealed interface AniListAuthState {
    data object Disconnected : AniListAuthState
    data class Connected(val userId: Long, val userName: String, val expiresAtEpochMs: Long) : AniListAuthState
    data class NeedsReconnection(val userId: Long, val userName: String, val expiresAtEpochMs: Long?) : AniListAuthState
}

data class AniListAuthScope(val profileId: Int, val userId: Long, val accessToken: String)

interface AniListAuthRepository {
    /** The active profile's state. */
    val state: StateFlow<AniListAuthState>

    fun state(profileId: Int): Flow<AniListAuthState>
    suspend fun saveToken(profileId: Int, rawToken: String): Result<AniListAuthState.Connected>
    suspend fun disconnect(profileId: Int)
    suspend fun markNeedsReconnection(profileId: Int)

    /** Null unless the profile holds a token. */
    suspend fun authScope(profileId: Int): AniListAuthScope?

    /** True while the profile still holds the same AniList user and the same token as [scope]. */
    suspend fun isCurrent(scope: AniListAuthScope): Boolean
}

class DefaultAniListAuthRepository(
    private val api: AniListApi,
    private val storage: AniListAuthStorage,
    activeProfileId: StateFlow<Int>,
    scope: CoroutineScope,
    private val nowEpochMs: () -> Long = System::currentTimeMillis
) : AniListAuthRepository, ProfileScopedCredentialStore {
    private val mutex = Mutex()

    /** Bumped on every write so the state flows re-read storage. */
    private val revision = MutableStateFlow(0L)

    override val state: StateFlow<AniListAuthState> = combine(activeProfileId, revision) { profileId, _ ->
        currentState(profileId)
    }.stateIn(scope, SharingStarted.Eagerly, currentState(activeProfileId.value))

    // shortcut: the state is re-read on writes and profile switches, not when the expiry time
    // passes while it is observed; add a timer if a long-lived screen must flip on expiry.
    override fun state(profileId: Int): Flow<AniListAuthState> =
        revision.map { currentState(profileId) }.distinctUntilChanged()

    override suspend fun saveToken(profileId: Int, rawToken: String): Result<AniListAuthState.Connected> {
        val token = rawToken.trim()
        if (token.isEmpty()) return Result.failure(AniListApiException.Invalid("AniList token is empty"))
        val expiresAtEpochMs = jwtExpiryEpochMs(token)
            ?: return Result.failure(AniListApiException.Invalid("AniList token has no expiry"))
        val viewer = try {
            api.viewer(token)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return Result.failure(error)
        }
        mutex.withLock {
            storage.write(
                profileId,
                AniListStoredAuth(
                    accessToken = token,
                    userId = viewer.id,
                    userName = viewer.name,
                    expiresAtEpochMs = expiresAtEpochMs,
                    needsReconnection = false
                )
            )
            bump()
        }
        return Result.success(AniListAuthState.Connected(viewer.id, viewer.name, expiresAtEpochMs))
    }

    override suspend fun disconnect(profileId: Int) = mutex.withLock {
        storage.delete(profileId)
        bump()
    }

    override suspend fun markNeedsReconnection(profileId: Int) = mutex.withLock {
        val stored = storage.read(profileId) ?: return@withLock
        if (!stored.needsReconnection) {
            storage.write(profileId, stored.copy(needsReconnection = true))
            bump()
        }
    }

    override suspend fun authScope(profileId: Int): AniListAuthScope? =
        storage.read(profileId)?.let { AniListAuthScope(profileId, it.userId, it.accessToken) }

    override suspend fun isCurrent(scope: AniListAuthScope): Boolean = authScope(scope.profileId) == scope

    override fun removeProfile(profileId: Int) {
        storage.delete(profileId)
        bump()
    }

    override fun clearAllProfiles() {
        storage.deleteAll()
        bump()
    }

    private fun currentState(profileId: Int): AniListAuthState {
        val stored = storage.read(profileId) ?: return AniListAuthState.Disconnected
        val expiresAt = stored.expiresAtEpochMs
        val expired = expiresAt != null && expiresAt <= nowEpochMs()
        return if (stored.needsReconnection || expired || expiresAt == null) {
            AniListAuthState.NeedsReconnection(stored.userId, stored.userName, expiresAt)
        } else {
            AniListAuthState.Connected(stored.userId, stored.userName, expiresAt)
        }
    }

    private fun bump() = revision.update { it + 1L }
}

/** The JWT `exp` claim in epoch milliseconds, or null when [token] is not a JWT that carries one. */
internal fun jwtExpiryEpochMs(token: String): Long? {
    val parts = token.split('.')
    if (parts.size != 3) return null
    val payload = parts[1].decodeBase64()?.utf8() ?: return null
    val claims = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
    val exp = (claims["exp"] as? JsonPrimitive)?.longOrNull ?: return null
    return exp * 1_000L
}
