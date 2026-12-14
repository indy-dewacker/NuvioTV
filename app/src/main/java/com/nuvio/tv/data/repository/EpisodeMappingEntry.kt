package com.nuvio.tv.data.repository

internal data class EpisodeMappingEntry(
    val season: Int,
    val episode: Int,
    val title: String? = null,
    val videoId: String? = null,
    val airedAtMs: Long? = null
)

internal fun parseEpisodeAiredAtMs(value: String?): Long? {
    val raw = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
    return runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
        ?: runCatching {
            java.time.LocalDate.parse(raw.take(10)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
}
