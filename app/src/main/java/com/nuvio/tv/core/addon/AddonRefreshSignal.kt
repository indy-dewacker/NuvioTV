package com.nuvio.tv.core.addon

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The user pressed refresh in addon settings. Screens holding catalogs (Home) collect
 * [refreshes] and re-request them. Local-only: nothing is pulled from a remote account.
 */
@Singleton
class AddonRefreshSignal @Inject constructor() {

    private val _refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val refreshes: SharedFlow<Unit> = _refreshes.asSharedFlow()

    /** Never suspends: a second press while one refresh is still buffered is dropped. */
    fun requestRefresh() {
        _refreshes.tryEmit(Unit)
    }
}
