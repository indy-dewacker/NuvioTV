package com.nuvio.tv.data.repository

internal data class ParsedContentIds(
    val imdb: String? = null,
    val tmdb: Int? = null
)

/** A content id that is only a source prefix names no title, so it cannot seed Next Up. */
internal fun isMalformedNextUpSeedContentId(contentId: String?): Boolean =
    when (contentId?.trim().orEmpty().lowercase()) {
        "", "tmdb", "imdb", "tmdb:", "imdb:" -> true
        else -> false
    }

internal fun parseContentIds(contentId: String?): ParsedContentIds {
    if (contentId.isNullOrBlank()) return ParsedContentIds()
    val raw = contentId.trim()

    if (raw.startsWith("tt")) {
        return ParsedContentIds(imdb = raw.substringBefore(':'))
    }

    if (raw.startsWith("tmdb:", ignoreCase = true)) {
        return ParsedContentIds(tmdb = raw.substringAfter(':').toIntOrNull())
    }

    return ParsedContentIds()
}
