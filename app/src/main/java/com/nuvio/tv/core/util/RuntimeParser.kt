package com.nuvio.tv.core.util

/** H:MM, with an optional seconds part. */
private val CLOCK_RUNTIME = Regex("^(\\d{1,3}):(\\d{2})(?::\\d{2})?$")

fun parseRuntimeMinutes(runtime: String?): Int? {
    val normalized = runtime?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    CLOCK_RUNTIME.find(normalized)?.destructured?.let { (hours, minutes) ->
        return hours.toInt() * 60 + minutes.toInt()
    }
    val hours = Regex("(\\d+)\\s*h").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val minutes = Regex("(\\d+)\\s*m(?:in)?").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (hours != null || minutes != null) return (hours ?: 0) * 60 + (minutes ?: 0)
    return normalized.filter(Char::isDigit).toIntOrNull()
}
