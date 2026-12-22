package com.nuvio.tv.core.profile

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Deletes the titles the removed local library saved, for every profile (ADR-20261222-0910).
 *
 * The files themselves are the condition: there is no done flag, so an interrupted or failed pass
 * is finished by the next app start, and nothing is created on a device that never saved a title.
 */
@Singleton
class SavedLibraryPurge internal constructor(
    private val dataStoreDir: () -> File,
    private val delete: (File) -> Boolean = File::delete
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this({ File(context.filesDir, "datastore") })

    private val ownScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    /** Entry point for app start: runs [purge] off the calling thread, never throwing. */
    fun start(scope: CoroutineScope = ownScope): Job = scope.launch { purge() }

    fun purge() {
        val files = try {
            dataStoreDir().listFiles().orEmpty().filter { LIBRARY_FILE.matches(it.name) }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot list saved library files", e)
            return
        }
        for (file in files) {
            try {
                if (!delete(file)) Log.w(TAG, "Could not delete ${file.name}")
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete ${file.name}", e)
            }
        }
    }

    private companion object {
        const val TAG = "SavedLibraryPurge"

        // Profile 1 has no suffix; the trailing group covers the shadow and temporary copies.
        val LIBRARY_FILE = Regex("""library_preferences(_p\d+)?\.preferences_pb(\..+)?""")
    }
}
