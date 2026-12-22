package com.nuvio.tv.data.anilist

import kotlinx.serialization.Serializable

enum class AniListStatus {
    CURRENT,
    PLANNING,
    COMPLETED,
    DROPPED,
    PAUSED,
    REPEATING
}

sealed interface AniListMediaKey {
    data class Mal(val idMal: Long) : AniListMediaKey
    data class AniList(val id: Long) : AniListMediaKey
}

data class AniListViewer(
    val id: Long,
    val name: String
)

data class AniListEntry(
    val mediaId: Long,
    val idMal: Long?,
    val status: AniListStatus,
    val progress: Int,
    val episodes: Int?,
    val format: String?,
    val updatedAtEpochSec: Long?,
    /** The list entry's own id, which a delete needs; null when AniList did not send it. */
    val listEntryId: Long? = null,
    val hasStartDate: Boolean = false,
    val hasScore: Boolean = false,
    val hasCompletionDate: Boolean = false,
    /** How often the title was rewatched to the end; read fresh for each write, so never cached. */
    val repeat: Int = 0,
    /** A list cached by an older app version: score and dates are not known until the next refresh. */
    val detailsUnknown: Boolean = false
)

data class AniListMedia(
    val id: Long,
    val idMal: Long?,
    val episodes: Int?,
    val format: String?,
    val listEntry: AniListEntry?
)

@Serializable
data class AniListAiringEpisode(val episode: Int, val airingAtEpochSec: Long)

/** A Watching or Planning title with its not-yet-aired episodes. */
@Serializable
data class AniListAiringShow(
    val id: Long,
    val idMal: Long?,
    val title: String,
    val poster: String?,
    val banner: String?,
    val episodes: List<AniListAiringEpisode>,
    val status: AniListStatus = AniListStatus.CURRENT,
    val progress: Int = 0,
    val format: String? = null,
    /** When episode 1 airs or aired; null when AniList does not say. */
    val firstEpisodeAiringAtEpochSec: Long? = null
)

sealed class AniListApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Unauthorized : AniListApiException("AniList rejected the access token")
    class RateLimited(val retryAfterSeconds: Long?) : AniListApiException("AniList rate limit reached")
    class Server(val httpCode: Int) : AniListApiException("AniList server error HTTP $httpCode")
    class Network(cause: Throwable) : AniListApiException("AniList request failed", cause)
    /** [definitive] only when AniList itself refused the request: sending it again cannot succeed. */
    class Invalid(message: String, val definitive: Boolean = false) : AniListApiException(message)
}
