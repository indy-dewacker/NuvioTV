package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable
import com.nuvio.tv.data.mediaserver.ServerPlaybackTarget
import kotlin.io.encoding.Base64
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Represents a stream source from a Stremio addon
 */
@Immutable
data class Stream(
    val name: String?,
    val title: String?,
    val description: String?,
    val url: String?,
    val ytId: String?,
    val externalUrl: String?,
    val behaviorHints: StreamBehaviorHints?,
    val addonName: String,
    val addonLogo: String?,
    val sources: List<String>? = null,
    val quality: String? = null,
    val qualityValue: Int = -1,
    val badges: List<StreamBadge> = emptyList(),
    val subtitles: List<Subtitle> = emptyList(),
    val servers: List<String>? = null,
    val fileMustInclude: String? = null,
    val serverTarget: ServerPlaybackTarget? = null,
    val declaredType: String? = null,
    val addonGroupNameOverride: String? = null
) {
    val addonGroupName: String get() = addonGroupNameOverride ?: addonName

    /**
     * Returns the primary stream source URL
     */
    fun getStreamUrl(): String? =
        listOfNotNull(url, externalUrl)
            .firstOrNull { !it.isMagnetLink() && !it.isTorrentUrl() }

    private fun String.isTorrentUrl(): Boolean =
        this.trimStart().startsWith("torrent:", ignoreCase = true)

    /**
     * Returns true if this is a YouTube stream
     */
    fun isYouTube(): Boolean = ytId != null

    /**
     * Returns the YouTube video id when [ytId] is the only way to play this stream,
     * so the video has to be resolved on the device before playback.
     */
    fun youTubeIdToResolve(): String? =
        ytId?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.takeIf { getStreamUrl() == null }

    /**
     * Returns true if this is an external URL (opens in browser)
     */
    fun isExternal(): Boolean = externalUrl != null && url == null && !externalUrl.isMagnetLink()

    /**
     * Returns a display name for the stream, or null when no field is usable.
     * UI call sites should substitute a localized fallback (R.string.stream_unknown).
     */
    fun getDisplayNameOrNull(): String? = name ?: title ?: description

    /**
     * Returns a display name for the stream
     */
    fun getDisplayName(): String = getDisplayNameOrNull() ?: "Unknown Stream"

    /**
     * Returns a display description for the stream
     */
    fun getDisplayDescription(): String? = description ?: title

    /**
     * Returns a stable key for use in LazyColumn/LazyRow.
     * Incorporates all content-identifying fields so the key doesn't change
     * when the list recomposes or items shift position. The [occurrence] parameter
     * disambiguates genuine duplicates (same addon+url+name+title).
     */
    fun stableKey(occurrence: Int = 0): String = buildString {
        append(addonName)
        append('\u0000')
        append(url ?: ytId ?: externalUrl ?: serverTarget?.key() ?: "")
        append(fileMustInclude.orEmpty())
        append('\u0000')
        append(name ?: "")
        append('\u0000')
        append(title ?: "")
        append('\u0000')
        append(description ?: "")
        append('\u0000')
        append(quality ?: "")
        append('\u0000')
        append(sources.orEmpty().joinToString("|"))
        append('\u0000')
        append(occurrence)
    }
}

@Immutable
@Serializable
data class StreamBadge(
    val name: String,
    val imageURL: String = "",
    val tagColor: String = "",
    val tagStyle: String = "",
    val textColor: String = "",
    val borderColor: String = ""
) {
    companion object {
        /** A badge a source draws as its name, in its colours, rather than as an image. */
        const val STYLE_LABEL = "label"
    }
}

const val AUDIO_DELAY_MIN_MS = -60000
const val AUDIO_DELAY_MAX_MS = 60000

/** Normalizes a `behaviorHints.audioDelayMs` value: whole ms, NaN/Infinity dropped, clamped to ±60 s. */
fun Number?.toStreamAudioDelayMs(): Int? =
    this?.toDouble()
        ?.takeIf { it.isFinite() }
        ?.roundToInt()
        ?.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)

/** Normalizes a `behaviorHints.audioDelayLanguage` value: trimmed language code, blank or oversized values dropped. */
fun String?.toStreamAudioDelayLanguage(): String? =
    this?.trim()?.takeIf { it.isNotEmpty() && it.length <= 35 }

/**
 * Normalizes `behaviorHints.clearKeys` to `kid:key,kid:key` in lowercase hex. Accepts a `{kid: key}`
 * object, a `[{kid, k}]` array or a `kid:key,kid:key` string; each side is hex (UUID dashes allowed)
 * or base64/base64url and must be 16 bytes. Invalid pairs are dropped, null when none is left.
 */
fun Any?.toStreamClearKeys(): String? {
    val pairs: List<Pair<Any?, Any?>> = when (this) {
        is String -> split(',', ';').map { it.substringBefore(':', "") to it.substringAfter(':', "") }
        is Map<*, *> -> entries.map { it.key to it.value }
        is Iterable<*> -> mapNotNull { entry -> (entry as? Map<*, *>)?.let { it["kid"] to it["k"] } }
        else -> return null
    }
    return pairs
        .mapNotNull { (kid, key) -> clearKeyHex(kid)?.let { k -> clearKeyHex(key)?.let { v -> "$k:$v" } } }
        .distinct()
        .joinToString(",")
        .ifEmpty { null }
}

private val clearKeyBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

private fun clearKeyHex(value: Any?): String? {
    val text = (value as? String)?.trim().orEmpty()
    val hex = text.replace("-", "")
    if (hex.length == 32 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return hex.lowercase()
    val bytes = runCatching { clearKeyBase64.decode(text.replace('+', '-').replace('/', '_')) }.getOrNull()
    return bytes?.takeIf { it.size == 16 }?.joinToString("") { "%02x".format(it) }
}

@Immutable
data class StreamBehaviorHints(
    val notWebReady: Boolean?,
    val bingeGroup: String?,
    val countryWhitelist: List<String>?,
    val proxyHeaders: ProxyHeaders?,
    val videoHash: String? = null,
    val videoSize: Long? = null,
    val filename: String? = null,
    // Extra audio delay for this stream (ms, >0 = audio later), added on top of the user's/device delay.
    val audioDelayMs: Int? = null,
    // When set, audioDelayMs only applies to audio and embedded subtitle tracks in this language.
    val audioDelayLanguage: String? = null,
    // ClearKey DRM pairs as `kid:key,kid:key` (hex), see [toStreamClearKeys]. Secret: never log them.
    val clearKeys: String? = null
)

@Immutable
data class ProxyHeaders(
    val request: Map<String, String>?,
    val response: Map<String, String>?
)

/**
 * Represents streams grouped by addon source
 */
@Immutable
data class AddonStreams(
    val addonName: String,
    val addonLogo: String?,
    val streams: List<Stream>
)

/** The streams of every addon group, in group order. */
internal fun List<AddonStreams>.flattenInSearchOrder(): List<Stream> = flatMap { it.streams }

private fun String?.isMagnetLink(): Boolean =
    this?.trimStart()?.startsWith("magnet:", ignoreCase = true) == true
