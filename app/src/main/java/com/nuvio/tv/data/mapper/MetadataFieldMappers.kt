package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.AppExtrasCastMemberDto
import com.nuvio.tv.data.remote.dto.MetaBehaviorHintsDto
import com.nuvio.tv.data.remote.dto.MetaReleaseDateCountryDto
import com.nuvio.tv.data.remote.dto.MetaReleaseDatesEnvelopeDto
import com.nuvio.tv.domain.model.MetaBehaviorHints
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.MetaReleaseDate
import com.nuvio.tv.domain.model.MetaReleaseDateCountry

internal fun coerceStringList(value: Any?): List<String> {
    return when (value) {
        null -> emptyList()
        is String -> listOf(value)
        is List<*> -> value.mapNotNull { entry ->
            when (entry) {
                is String -> entry
                is Map<*, *> -> entry["name"] as? String
                else -> null
            }
        }
        is Map<*, *> -> {
            val name = value["name"] as? String
            if (!name.isNullOrBlank()) listOf(name) else emptyList()
        }
        else -> emptyList()
    }.mapNotNull { it.trim().takeIf(String::isNotBlank) }
}

internal fun mapPeople(
    people: List<AppExtrasCastMemberDto>?,
    roleFallback: String? = null,
    forceRole: Boolean = false
): List<MetaCastMember> {
    return people.orEmpty().mapNotNull { person ->
        val name = person.name.trim()
        if (name.isBlank()) return@mapNotNull null
        MetaCastMember(
            name = name,
            character = if (forceRole) roleFallback else person.character?.takeIf { it.isNotBlank() } ?: roleFallback,
            photo = person.photo?.takeIf { it.isNotBlank() },
            tmdbId = person.tmdbId
        )
    }
}

internal fun mapBehaviorHints(dto: MetaBehaviorHintsDto?): MetaBehaviorHints? {
    if (dto == null) return null
    return MetaBehaviorHints(
        defaultVideoId = dto.defaultVideoId?.takeIf { it.isNotBlank() },
        hasScheduledVideos = dto.hasScheduledVideos
    )
}

internal fun mapReleaseDates(
    envelope: MetaReleaseDatesEnvelopeDto?
): List<MetaReleaseDateCountry> {
    return envelope?.results.orEmpty().mapNotNull(::mapReleaseDateCountry)
}

private fun mapReleaseDateCountry(dto: MetaReleaseDateCountryDto): MetaReleaseDateCountry? {
    val countryCode = dto.iso31661.trim()
    if (countryCode.isBlank()) return null
    return MetaReleaseDateCountry(
        countryCode = countryCode,
        releaseDates = dto.releaseDates.orEmpty().map {
            MetaReleaseDate(
                certification = it.certification?.takeIf(String::isNotBlank),
                descriptors = it.descriptors.orEmpty(),
                languageCode = it.iso6391?.takeIf(String::isNotBlank),
                note = it.note?.takeIf(String::isNotBlank),
                releaseDate = it.releaseDate?.takeIf(String::isNotBlank),
                type = it.type
            )
        }
    )
}
