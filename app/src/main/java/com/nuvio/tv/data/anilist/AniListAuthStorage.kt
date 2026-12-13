package com.nuvio.tv.data.anilist

/** What one profile keeps about its AniList account. */
data class AniListStoredAuth(
    val accessToken: String,
    val userId: Long,
    val userName: String,
    val expiresAtEpochMs: Long?,
    val needsReconnection: Boolean = false
)

/** Per-profile persistence for AniList credentials. Implementations keep the token encrypted. */
interface AniListAuthStorage {
    fun read(profileId: Int): AniListStoredAuth?
    fun write(profileId: Int, auth: AniListStoredAuth)
    fun delete(profileId: Int)
    fun deleteAll()
}
