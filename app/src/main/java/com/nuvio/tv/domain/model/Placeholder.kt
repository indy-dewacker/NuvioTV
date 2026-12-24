package com.nuvio.tv.domain.model

/** URL used by shimmer/skeleton placeholder cards before real catalog data arrives. */
const val PLACEHOLDER_IMAGE_URL = "placeholder://empty"

/** Returns true if this URL is a placeholder (not a real image). */
fun String?.isPlaceholder(): Boolean = this == PLACEHOLDER_IMAGE_URL

/** Shimmer items that stand in for a catalog row while it loads. */
fun placeholderItems(
    idPrefix: String,
    rawType: String,
    type: ContentType = ContentType.fromString(rawType)
): List<MetaPreview> = List(PLACEHOLDER_ITEM_COUNT) { i ->
    MetaPreview(
        id = "__placeholder_${idPrefix}_$i",
        type = type,
        rawType = rawType,
        name = " ",
        poster = PLACEHOLDER_IMAGE_URL,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = " ",
        genres = emptyList()
    )
}

private const val PLACEHOLDER_ITEM_COUNT = 8
