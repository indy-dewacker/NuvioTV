package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.BehaviorHintsDto
import com.nuvio.tv.data.remote.dto.ProxyHeadersDto
import com.nuvio.tv.data.remote.dto.StreamDto
import com.nuvio.tv.domain.model.ProxyHeaders
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.domain.model.toStreamAudioDelayLanguage
import com.nuvio.tv.domain.model.toStreamAudioDelayMs
import com.nuvio.tv.domain.model.toStreamClearKeys

fun StreamDto.toDomain(addonName: String, addonLogo: String?): Stream = Stream(
    name = name,
    title = title,
    description = description,
    url = url,
    servers = servers,
    fileMustInclude = fileMustInclude,
    ytId = ytId,
    externalUrl = externalUrl,
    behaviorHints = behaviorHints?.toDomain(),
    addonName = addonName,
    addonLogo = addonLogo,
    sources = sources,
    subtitles = subtitles.orEmpty().mapNotNull { dto ->
        val url = dto.url.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        Subtitle(
            id = dto.id?.takeIf { it.isNotBlank() } ?: url,
            url = url,
            lang = dto.lang.ifBlank { "Unknown" },
            addonName = addonName,
            addonLogo = addonLogo,
            isStreamProvided = true,
            headers = dto.headers,
            label = dto.label?.trim()?.takeIf { it.isNotBlank() }
        )
    }
)

fun BehaviorHintsDto.toDomain(): StreamBehaviorHints = StreamBehaviorHints(
    notWebReady = notWebReady,
    bingeGroup = bingeGroup,
    countryWhitelist = countryWhitelist,
    proxyHeaders = proxyHeaders?.toDomain(),
    videoHash = videoHash,
    videoSize = videoSize,
    filename = filename,
    audioDelayMs = audioDelayMs.toStreamAudioDelayMs(),
    audioDelayLanguage = audioDelayLanguage.toStreamAudioDelayLanguage(),
    clearKeys = clearKeys.toStreamClearKeys()
)

fun ProxyHeadersDto.toDomain(): ProxyHeaders = ProxyHeaders(
    request = sanitizeHeaderMap(request),
    response = sanitizeHeaderMap(response)
)

private fun sanitizeHeaderMap(headers: Map<String, String>?): Map<String, String>? {
    if (headers == null) return null
    val raw: Map<*, *> = headers
    if (raw.isEmpty()) return null

    val sanitized = LinkedHashMap<String, String>(raw.size)
    raw.forEach { (rawKey, rawValue) ->
        val key = (rawKey as? String)?.trim().orEmpty()
        val value = (rawValue as? String)?.trim().orEmpty()
        if (key.isEmpty() || value.isEmpty()) return@forEach
        if (key.equals("Range", ignoreCase = true)) return@forEach
        sanitized[key] = value
    }
    return sanitized.takeIf { it.isNotEmpty() }
}
