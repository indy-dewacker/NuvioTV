package com.nuvio.tv.data.remote.dto.trakt

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class TraktSearchResultDto(
    @Json(name = "type") val type: String? = null,
    @Json(name = "score") val score: Double? = null,
    @Json(name = "movie") val movie: TraktMovieDto? = null,
    @Json(name = "show") val show: TraktShowDto? = null,
    @Json(name = "list") val list: TraktListSummaryDto? = null
)
