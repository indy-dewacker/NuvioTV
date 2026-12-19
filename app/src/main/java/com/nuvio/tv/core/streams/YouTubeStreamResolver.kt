package com.nuvio.tv.core.streams

import com.nuvio.tv.domain.model.Stream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Makes streams that only carry a YouTube id ([Stream.ytId]) openable: the stream becomes an
 * external link to the video's watch page. The app has no YouTube extractor, so such a stream
 * is never played in the app.
 */
@Singleton
class YouTubeStreamResolver @Inject constructor() {
    /**
     * Returns [stream] unchanged when it doesn't need resolving, or a copy that opens the
     * watch page when it does.
     */
    suspend fun resolve(stream: Stream): Stream? {
        val videoId = stream.youTubeIdToResolve() ?: return stream
        return stream.copy(externalUrl = watchUrl(videoId))
    }

    companion object {
        fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"
    }
}
