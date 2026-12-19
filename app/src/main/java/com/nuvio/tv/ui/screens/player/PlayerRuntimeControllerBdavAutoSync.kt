package com.nuvio.tv.ui.screens.player

/**
 * Blu-ray clips (BDAV) are read by their own extractors, not by the factory that
 * [autoSyncExtractorsFactory] wraps. Record the clip's URL, so AutoSync skips waiting for embedded
 * lines: a clip has no subtitle index, and decoding every PGS image on the loading thread would only
 * cost time.
 */
internal fun PlayerRuntimeController.configureBdavAutoSync() {
    mediaSourceFactory.configureBdavExtractorsWrapper { delegate, url ->
        BdavAutoSyncSources.add(url)
        delegate
    }
}

/** Streams played as Blu-ray clips, for AutoSync, which then skips waiting for embedded lines. */
internal object BdavAutoSyncSources {
    private const val MAX_SOURCES = 8
    private val sources = LinkedHashSet<String>()

    @Synchronized
    fun add(url: String) {
        sources.remove(url)
        sources.add(url)
        while (sources.size > MAX_SOURCES) sources.remove(sources.first())
    }

    @Synchronized
    fun contains(url: String): Boolean = url in sources
}
