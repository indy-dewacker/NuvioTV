package com.nuvio.tv.data.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"

interface AniListApi {
    suspend fun viewer(token: String): AniListViewer
    suspend fun animeListCollection(token: String, userId: Long): List<AniListEntry>
    suspend fun mediaWithListEntry(token: String, key: AniListMediaKey): AniListMedia?
    suspend fun saveEntry(
        token: String,
        mediaId: Long,
        progress: Int,
        status: AniListStatus,
        startedAt: AniListDate? = null,
        /** The rewatch count; null leaves it as it is. */
        repeat: Int? = null
    ): AniListEntry

    /** Removes the list entry [listEntryId] from the user's list. */
    suspend fun deleteEntry(token: String, listEntryId: Long)

    /** The titles on the user's Watching and Planning lists, with their upcoming and first episode air times. */
    suspend fun airingSchedule(token: String, userId: Long): List<AniListAiringShow> = emptyList()
}

/** A calendar day, as AniList's `FuzzyDateInput` takes it. */
data class AniListDate(val year: Int, val month: Int, val day: Int)

class OkHttpAniListApi(
    private val client: OkHttpClient,
    private val endpoint: String = ANILIST_GRAPHQL_URL
) : AniListApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun viewer(token: String): AniListViewer {
        val data = execute(token, VIEWER_QUERY, JsonObject(emptyMap())).data
        val viewer = data.objectOrNull("Viewer") ?: throw AniListApiException.Invalid("AniList returned no viewer")
        return AniListViewer(
            id = viewer.long("id") ?: throw AniListApiException.Invalid("AniList viewer has no id"),
            name = viewer.string("name").orEmpty()
        )
    }

    override suspend fun animeListCollection(token: String, userId: Long): List<AniListEntry> {
        val data = execute(token, LIST_COLLECTION_QUERY, buildJsonObject { put("userId", userId) }).data
        val lists = data.objectOrNull("MediaListCollection")?.arrayOrNull("lists").orEmpty()
        // A title on a custom list also shows up in its status list; keep one entry per media.
        return lists
            .flatMap { list -> (list as? JsonObject)?.arrayOrNull("entries").orEmpty() }
            .mapNotNull { entry -> (entry as? JsonObject)?.let(::parseEntryWithMedia) }
            .distinctBy(AniListEntry::mediaId)
    }

    override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey): AniListMedia? {
        val (query, variables) = when (key) {
            is AniListMediaKey.Mal -> MEDIA_BY_MAL_QUERY to buildJsonObject { put("idMal", key.idMal) }
            is AniListMediaKey.AniList -> MEDIA_BY_ID_QUERY to buildJsonObject { put("id", key.id) }
        }
        val response = execute(token, query, variables, notFoundIsEmpty = true)
        val media = response.data.objectOrNull("Media") ?: return null
        val id = media.long("id") ?: throw AniListApiException.Invalid("AniList media has no id")
        val idMal = media.long("idMal")
        val episodes = media.int("episodes")
        val format = media.string("format")
        return AniListMedia(
            id = id,
            idMal = idMal,
            episodes = episodes,
            format = format,
            listEntry = media.objectOrNull("mediaListEntry")?.let { entry ->
                parseEntry(entry, mediaId = id, idMal = idMal, episodes = episodes, format = format)
            }
        )
    }

    override suspend fun saveEntry(
        token: String,
        mediaId: Long,
        progress: Int,
        status: AniListStatus,
        startedAt: AniListDate?,
        repeat: Int?
    ): AniListEntry {
        val variables = buildJsonObject {
            put("mediaId", mediaId)
            put("progress", progress)
            put("status", status.name)
            if (repeat != null) put("repeat", repeat)
            if (startedAt != null) {
                put("startedAt", buildJsonObject {
                    put("year", startedAt.year)
                    put("month", startedAt.month)
                    put("day", startedAt.day)
                })
            }
        }
        val saved = execute(token, SAVE_ENTRY_MUTATION, variables).data.objectOrNull("SaveMediaListEntry")
            ?: throw AniListApiException.Invalid("AniList returned no saved entry")
        return parseEntryWithMedia(saved) ?: throw AniListApiException.Invalid("AniList returned an unreadable entry")
    }

    override suspend fun deleteEntry(token: String, listEntryId: Long) {
        val deleted = execute(token, DELETE_ENTRY_MUTATION, buildJsonObject { put("id", listEntryId) })
            .data.objectOrNull("DeleteMediaListEntry")
        if (deleted?.get("deleted")?.let { (it as? JsonPrimitive)?.contentOrNull } == "false") {
            throw AniListApiException.Invalid("AniList did not delete the entry", definitive = true)
        }
    }

    override suspend fun airingSchedule(token: String, userId: Long): List<AniListAiringShow> {
        val data = execute(token, AIRING_QUERY, buildJsonObject { put("userId", userId) }).data
        val lists = data.objectOrNull("MediaListCollection")?.arrayOrNull("lists").orEmpty()
        return lists
            .flatMap { list -> (list as? JsonObject)?.arrayOrNull("entries").orEmpty() }
            .mapNotNull { entry -> (entry as? JsonObject)?.let(::parseAiringShow) }
            .distinctBy(AniListAiringShow::id)
    }

    private fun parseAiringShow(entry: JsonObject): AniListAiringShow? {
        val media = entry.objectOrNull("media") ?: return null
        val id = media.long("id") ?: return null
        val rawStatus = entry.string("status")
        val status = AniListStatus.entries.firstOrNull { it.name == rawStatus } ?: return null
        val title = media.objectOrNull("title")
        val episodes = parseAiringNodes(media.objectOrNull("airingSchedule"))
        // Episode 1 is in the first schedule page once it has aired, and among the upcoming ones before.
        val premiere = (parseAiringNodes(media.objectOrNull("firstAiring")) + episodes)
            .firstOrNull { it.episode == 1 }
        return AniListAiringShow(
            id = id,
            idMal = media.long("idMal"),
            title = title?.string("english") ?: title?.string("romaji") ?: title?.string("native").orEmpty(),
            poster = media.objectOrNull("coverImage")?.string("extraLarge"),
            banner = media.string("bannerImage"),
            episodes = episodes,
            status = status,
            progress = entry.int("progress") ?: 0,
            format = media.string("format"),
            firstEpisodeAiringAtEpochSec = premiere?.airingAtEpochSec
        )
    }

    private fun parseAiringNodes(connection: JsonObject?): List<AniListAiringEpisode> =
        connection?.arrayOrNull("nodes").orEmpty().mapNotNull { node ->
            val obj = node as? JsonObject ?: return@mapNotNull null
            val episode = obj.int("episode")?.takeIf { it > 0 } ?: return@mapNotNull null
            val airingAt = obj.long("airingAt")?.takeIf { it > 0L } ?: return@mapNotNull null
            AniListAiringEpisode(episode, airingAt)
        }

    private suspend fun execute(
        token: String,
        query: String,
        variables: JsonObject,
        notFoundIsEmpty: Boolean = false
    ): GraphQlResponse = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val (code, retryAfter, body) = try {
            client.newCall(request).execute().use { response ->
                Triple(response.code, response.header("Retry-After"), response.body?.string().orEmpty())
            }
        } catch (error: IOException) {
            throw AniListApiException.Network(error)
        }
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val errorMessages = root?.arrayOrNull("errors").orEmpty()
            .mapNotNull { (it as? JsonObject)?.string("message") }
        when {
            code == 401 || errorMessages.any { it.equals(INVALID_TOKEN_MESSAGE, ignoreCase = true) } ->
                throw AniListApiException.Unauthorized()
            code == 429 -> throw AniListApiException.RateLimited(
                retryAfter?.trim()?.toLongOrNull()?.coerceAtLeast(0L)
            )
            code in 500..599 -> throw AniListApiException.Server(code)
        }
        val data = root?.objectOrNull("data")
        val notFound = errorMessages.any { it.equals(NOT_FOUND_MESSAGE, ignoreCase = true) }
        when {
            data != null && code in 200..299 -> GraphQlResponse(data)
            // AniList answers a missing Media with HTTP 404, "Not Found." and a null field.
            notFoundIsEmpty && notFound -> GraphQlResponse(data ?: JsonObject(emptyMap()))
            else -> throw AniListApiException.Invalid(
                errorMessages.firstOrNull() ?: "AniList request failed with HTTP $code",
                // A 403 (API disabled, edge block) or a body without GraphQL errors (captive
                // portal) says nothing about the request itself.
                definitive = errorMessages.isNotEmpty() && (code in 200..299 || code == 400 || code == 404)
            )
        }
    }

    private fun parseEntryWithMedia(entry: JsonObject): AniListEntry? {
        val media = entry.objectOrNull("media") ?: return null
        val mediaId = media.long("id") ?: return null
        return parseEntry(
            entry,
            mediaId = mediaId,
            idMal = media.long("idMal"),
            episodes = media.int("episodes"),
            format = media.string("format")
        )
    }

    private fun parseEntry(
        entry: JsonObject,
        mediaId: Long,
        idMal: Long?,
        episodes: Int?,
        format: String?
    ): AniListEntry {
        val rawStatus = entry.string("status")
        val status = AniListStatus.entries.firstOrNull { it.name == rawStatus }
            ?: throw AniListApiException.Invalid("AniList returned an unknown list status")
        return AniListEntry(
            mediaId = mediaId,
            idMal = idMal,
            status = status,
            progress = entry.int("progress") ?: 0,
            episodes = episodes,
            format = format,
            updatedAtEpochSec = entry.long("updatedAt")?.takeIf { it > 0L },
            listEntryId = entry.long("id"),
            hasStartDate = entry.objectOrNull("startedAt")?.int("year") != null,
            // 0 is AniList's "no score" in every score format.
            hasScore = ((entry["score"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) > 0.0,
            hasCompletionDate = entry.objectOrNull("completedAt")?.int("year") != null,
            repeat = entry.int("repeat") ?: 0
        )
    }

    private class GraphQlResponse(val data: JsonObject)

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        const val INVALID_TOKEN_MESSAGE = "Invalid token"
        const val NOT_FOUND_MESSAGE = "Not Found."
        const val MEDIA_FIELDS = "id idMal episodes format"
        const val ENTRY_FIELDS = "id status progress updatedAt score startedAt { year } completedAt { year } repeat"
        const val VIEWER_QUERY = "query { Viewer { id name } }"
        const val LIST_COLLECTION_QUERY =
            "query (\$userId: Int) { MediaListCollection(userId: \$userId, type: ANIME) " +
                "{ lists { entries { $ENTRY_FIELDS media { $MEDIA_FIELDS } } } } }"
        const val MEDIA_BY_MAL_QUERY =
            "query (\$idMal: Int) { Media(idMal: \$idMal, type: ANIME) " +
                "{ $MEDIA_FIELDS mediaListEntry { $ENTRY_FIELDS } } }"
        const val MEDIA_BY_ID_QUERY =
            "query (\$id: Int) { Media(id: \$id, type: ANIME) " +
                "{ $MEDIA_FIELDS mediaListEntry { $ENTRY_FIELDS } } }"
        const val AIRING_QUERY =
            "query (\$userId: Int) { MediaListCollection(userId: \$userId, type: ANIME, " +
                "status_in: [CURRENT, PLANNING]) { lists { entries { status progress media { id idMal format " +
                "title { romaji english native } coverImage { extraLarge } bannerImage " +
                "firstAiring: airingSchedule(perPage: 5) { nodes { episode airingAt } } " +
                "airingSchedule(notYetAired: true, perPage: 25) { nodes { episode airingAt } } } } } } }"
        const val SAVE_ENTRY_MUTATION =
            "mutation (\$mediaId: Int, \$progress: Int, \$status: MediaListStatus, \$startedAt: FuzzyDateInput, " +
                "\$repeat: Int) " +
                "{ SaveMediaListEntry(mediaId: \$mediaId, progress: \$progress, status: \$status, " +
                "startedAt: \$startedAt, repeat: \$repeat) { $ENTRY_FIELDS media { $MEDIA_FIELDS } } }"
        const val DELETE_ENTRY_MUTATION =
            "mutation (\$id: Int) { DeleteMediaListEntry(id: \$id) { deleted } }"
    }
}

private fun JsonObject.objectOrNull(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.arrayOrNull(key: String): JsonArray? = this[key] as? JsonArray

private fun JsonObject.primitive(key: String): JsonPrimitive? =
    this[key]?.takeUnless { it is JsonNull }?.let { it as? JsonPrimitive }

private fun JsonObject.long(key: String): Long? = primitive(key)?.longOrNull

private fun JsonObject.int(key: String): Int? = primitive(key)?.intOrNull

private fun JsonObject.string(key: String): String? = primitive(key)?.contentOrNull
