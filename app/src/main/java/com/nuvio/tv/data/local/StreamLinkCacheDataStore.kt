package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.Subtitle
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class CachedStreamLink(
    val url: String,
    val streamName: String,
    val headers: Map<String, String>,
    val cachedAtMs: Long,
    val filename: String? = null,
    val videoHash: String? = null,
    val videoSize: Long? = null,
    val sources: List<String>? = null,
    val bingeGroup: String? = null,
    val contentLanguage: String? = null,
    val year: String? = null,
    val audioDelayMs: Int? = null,
    val audioDelayLanguage: String? = null,
    val clearKeys: String? = null,
    val addonName: String? = null,
    val addonLogo: String? = null,
    val streamDescription: String? = null,
    /** Subtitles the add-on delivered inline with the stream. */
    val subtitles: List<Subtitle> = emptyList()
)

/** A cached link is usable only when it holds a URL that is not a magnet or `torrent:` link. */
internal fun isPlayableCachedUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.isNotEmpty() &&
        !trimmed.startsWith("magnet:", ignoreCase = true) &&
        !trimmed.startsWith("torrent:", ignoreCase = true)
}

/** A stored link is a hit only when it is fresh, named and playable (see [isPlayableCachedUrl]). */
internal fun isUsableCachedLink(
    url: String,
    streamName: String,
    cachedAtMs: Long,
    maxAgeMs: Long,
    nowMs: Long
): Boolean =
    cachedAtMs > 0L && nowMs - cachedAtMs <= maxAgeMs &&
        streamName.isNotBlank() && isPlayableCachedUrl(url)

private fun inlineSubtitlesJson(subtitles: List<Subtitle>): JSONArray = JSONArray().apply {
    subtitles.forEach { subtitle ->
        put(
            JSONObject().apply {
                put("id", subtitle.id)
                put("url", subtitle.url)
                put("lang", subtitle.lang)
                put("addonName", subtitle.addonName)
                subtitle.addonLogo?.let { put("addonLogo", it) }
                subtitle.headers?.let { put("headers", JSONObject(it)) }
                subtitle.label?.let { put("label", it) }
            }
        )
    }
}

/** Empty for an entry saved before inline subtitles were kept. */
private fun parseInlineSubtitles(array: JSONArray?): List<Subtitle> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val json = array.optJSONObject(index) ?: return@mapNotNull null
        val url = json.optString("url", "").ifBlank { null } ?: return@mapNotNull null
        Subtitle(
            id = json.optString("id", "").ifBlank { url },
            url = url,
            lang = json.optString("lang", ""),
            addonName = json.optString("addonName", ""),
            addonLogo = json.optString("addonLogo", "").ifBlank { null },
            isStreamProvided = true,
            headers = json.optJSONObject("headers")?.let { headers ->
                buildMap { headers.keys().forEach { put(it, headers.optString(it, "")) } }
            },
            label = json.optString("label", "").ifBlank { null }
        )
    }
}

/** Reads a stored link entry, or null when it is stale, malformed or not playable. */
private fun parseCachedStreamLink(raw: String, maxAgeMs: Long, nowMs: Long): CachedStreamLink? = runCatching {
    val json = JSONObject(raw)
    val cachedAtMs = json.optLong("cachedAtMs", 0L)

    val headersJson = json.optJSONObject("headers")
    val headers = buildMap {
        headersJson?.keys()?.forEach { headerKey ->
            put(headerKey, headersJson.optString(headerKey, ""))
        }
    }.filterValues { it.isNotEmpty() }

    val url = json.optString("url", "")
    val streamName = json.optString("streamName", "")
    // Only a playable URL is a hit. An entry written for a torrent or Usenet release (infoHash
    // or nzbUrl keys, blank url) has no engine left to open it, so it is a miss.
    if (!isUsableCachedLink(url, streamName, cachedAtMs, maxAgeMs, nowMs)) return@runCatching null

    val sourcesJson = json.optJSONArray("sources")
    val sources = sourcesJson?.let { arr ->
        (0 until arr.length()).mapNotNull { i ->
            arr.optString(i).takeIf { it.isNotEmpty() }
        }
    }?.takeIf { it.isNotEmpty() }

    CachedStreamLink(
        url = url,
        streamName = streamName,
        headers = headers,
        cachedAtMs = cachedAtMs,
        filename = json.optString("filename", "").ifBlank { null },
        videoHash = json.optString("videoHash", "").ifBlank { null },
        videoSize = json.optLong("videoSize", -1L).takeIf { it >= 0L },
        sources = sources,
        bingeGroup = json.optString("bingeGroup", "").ifBlank { null },
        contentLanguage = json.optString("contentLanguage", "").ifBlank { null },
        year = json.optString("year", "").ifBlank { null },
        audioDelayMs = if (json.has("audioDelayMs")) json.optInt("audioDelayMs") else null,
        audioDelayLanguage = json.optString("audioDelayLanguage", "").ifBlank { null },
        clearKeys = json.optString("clearKeys", "").ifBlank { null },
        addonName = json.optString("addonName", "").ifBlank { null },
        addonLogo = json.optString("addonLogo", "").ifBlank { null },
        streamDescription = json.optString("streamDescription", "").ifBlank { null },
        subtitles = parseInlineSubtitles(json.optJSONArray("subtitles"))
    )
}.getOrNull()

@Singleton
class StreamLinkCacheDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "stream_link_cache"
        private const val PREF_PREFIX = "stream_link_"
    }

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    suspend fun save(
        contentKey: String,
        url: String,
        streamName: String,
        headers: Map<String, String>?,
        filename: String? = null,
        videoHash: String? = null,
        videoSize: Long? = null,
        sources: List<String>? = null,
        bingeGroup: String? = null,
        contentLanguage: String? = null,
        year: String? = null,
        audioDelayMs: Int? = null,
        audioDelayLanguage: String? = null,
        clearKeys: String? = null,
        addonName: String? = null,
        addonLogo: String? = null,
        streamDescription: String? = null,
        subtitles: List<Subtitle> = emptyList()
    ) {
        val payload = JSONObject().apply {
            put("url", url)
            put("streamName", streamName)
            put("cachedAtMs", System.currentTimeMillis())
            put("headers", JSONObject(headers ?: emptyMap<String, String>()))
            put("filename", filename)
            put("videoHash", videoHash)
            videoSize?.let { put("videoSize", it) }
            sources?.let { put("sources", JSONArray(it)) }
            bingeGroup?.let { put("bingeGroup", it) }
            contentLanguage?.let { put("contentLanguage", it) }
            year?.let { put("year", it) }
            audioDelayMs?.let { put("audioDelayMs", it) }
            audioDelayLanguage?.let { put("audioDelayLanguage", it) }
            clearKeys?.let { put("clearKeys", it) }
            addonName?.let { put("addonName", it) }
            addonLogo?.let { put("addonLogo", it) }
            streamDescription?.let { put("streamDescription", it) }
            if (subtitles.isNotEmpty()) put("subtitles", inlineSubtitlesJson(subtitles))
        }.toString()

        store().edit { prefs ->
            prefs[cachePrefKey(contentKey)] = payload
        }
    }

    suspend fun remove(contentKey: String) {
        store().edit { prefs ->
            prefs.remove(cachePrefKey(contentKey))
        }
    }

    suspend fun getValid(contentKey: String, maxAgeMs: Long): CachedStreamLink? {
        if (maxAgeMs <= 0L) return null

        val key = cachePrefKey(contentKey)
        val raw = store().data.first()[key] ?: return null
        val parsed = parseCachedStreamLink(raw, maxAgeMs, System.currentTimeMillis())

        if (parsed == null) {
            store().edit { mutablePrefs ->
                mutablePrefs.remove(key)
            }
        }

        return parsed
    }

    private fun cachePrefKey(contentKey: String): Preferences.Key<String> {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(contentKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return stringPreferencesKey("$PREF_PREFIX$digest")
    }
}
