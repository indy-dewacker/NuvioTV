package com.nuvio.tv.core.device

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

private const val CLIENT_ID_LENGTH = 32
private const val CLIENT_ID_PREFIX = "nuvio-tv-"
private const val CLIENT_ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

/**
 * This device's ID as media servers (Plex, Jellyfin, Emby) see it. The preferences file and key
 * keep their old sync-era names so an installed app keeps the ID it already registered.
 */
@Singleton
class SyncClientIdentity @Inject constructor(
    @ApplicationContext context: Context
) {
    private val preferences = context.getSharedPreferences(
        "nuvio_sync_client_identity",
        Context.MODE_PRIVATE
    )
    private var cachedClientId: String? = null

    @Synchronized
    fun currentClientId(): String {
        cachedClientId?.let { return it }

        val stored = preferences.getString("client_instance_id", null)
            ?.trim()
            ?.takeIf { it.isValidSyncClientId() }
        if (stored != null) {
            cachedClientId = stored
            return stored
        }

        val generated = generateClientId()
        preferences.edit().putString("client_instance_id", generated).apply()
        cachedClientId = generated
        return generated
    }

    private fun generateClientId(): String =
        CLIENT_ID_PREFIX + buildString(CLIENT_ID_LENGTH) {
            repeat(CLIENT_ID_LENGTH) {
                append(CLIENT_ID_ALPHABET[Random.nextInt(CLIENT_ID_ALPHABET.length)])
            }
        }

    private fun String.isValidSyncClientId(): Boolean =
        length in 1..96 && all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
