package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.NextToWatch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetaDetailsSessionState @Inject constructor() {
    private data class CacheKey(
        val profileId: Int,
        val contentId: String,
        val contentType: String
    )

    private val nextToWatchCache = ConcurrentHashMap<CacheKey, NextToWatch>()

    fun getNextToWatch(
        profileId: Int,
        contentId: String,
        contentType: String
    ): NextToWatch? = nextToWatchCache[cacheKey(
        profileId = profileId,
        contentId = contentId,
        contentType = contentType
    )]

    fun putNextToWatch(
        profileId: Int,
        contentId: String,
        contentType: String,
        nextToWatch: NextToWatch
    ) {
        nextToWatchCache[cacheKey(
            profileId = profileId,
                contentId = contentId,
            contentType = contentType
        )] = nextToWatch
    }

    private fun cacheKey(
        profileId: Int,
        contentId: String,
        contentType: String
    ) = CacheKey(
        profileId = profileId,
        contentId = contentId.trim().lowercase(),
        contentType = contentType.trim().lowercase()
    )
}
