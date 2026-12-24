package com.nuvio.tv.core.image

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import java.lang.ref.WeakReference

/**
 * Emits URLs of images that were refreshed by background revalidation.
 * Composables observe this to reload visible posters in-place.
 */
object ImageInvalidationBus {
    private const val PRUNE_THRESHOLD = 512

    private val counterLock = Any()
    private val urlCounters = HashMap<String, WeakReference<MutableIntState>>()

    internal fun counterFor(url: String): MutableIntState {
        synchronized(counterLock) {
            urlCounters[url]?.get()?.let { return it }
            if (urlCounters.size >= PRUNE_THRESHOLD) {
                val iterator = urlCounters.entries.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().value.get() == null) {
                        iterator.remove()
                    }
                }
            }
            return mutableIntStateOf(0).also { state ->
                urlCounters[url] = WeakReference(state)
            }
        }
    }

    fun notifyInvalidated(url: String) {
        val counter = synchronized(counterLock) { urlCounters[url]?.get() }
        if (counter != null) {
            Snapshot.withMutableSnapshot {
                counter.intValue += 1
            }
        }
    }
}
