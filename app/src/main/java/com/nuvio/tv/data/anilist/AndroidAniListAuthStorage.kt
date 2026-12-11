package com.nuvio.tv.data.anilist

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Keeps each profile's AniList account in SharedPreferences, keys suffixed `.p<profileId>`.
 * The access token is AES/GCM encrypted with an Android Keystore key, as Simkl does.
 */
@Singleton
class AndroidAniListAuthStorage internal constructor(
    private val preferences: SharedPreferences,
    private val cipher: AniListTokenCipher
) : AniListAuthStorage {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
        KeystoreAniListTokenCipher()
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val cache = ConcurrentHashMap<Int, CachedAuth>()
    private val lock = Any()

    override fun read(profileId: Int): AniListStoredAuth? =
        cache.getOrPut(profileId) { CachedAuth(load(profileId)) }.auth

    override fun write(profileId: Int, auth: AniListStoredAuth) = synchronized(lock) {
        val metadata = StoredMetadata(
            userId = auth.userId,
            userName = auth.userName,
            expiresAtEpochMs = auth.expiresAtEpochMs,
            needsReconnection = auth.needsReconnection
        )
        preferences.edit()
            .putString(profileKey(TOKEN_KEY, profileId), cipher.encrypt(auth.accessToken))
            .putString(profileKey(METADATA_KEY, profileId), json.encodeToString(metadata))
            .apply()
        cache[profileId] = CachedAuth(auth)
    }

    override fun delete(profileId: Int) = synchronized(lock) {
        preferences.edit()
            .remove(profileKey(TOKEN_KEY, profileId))
            .remove(profileKey(METADATA_KEY, profileId))
            .apply()
        cache[profileId] = CachedAuth(null)
    }

    override fun deleteAll() = synchronized(lock) {
        preferences.edit().clear().apply()
        cache.clear()
    }

    private fun load(profileId: Int): AniListStoredAuth? = synchronized(lock) {
        val tokenKey = profileKey(TOKEN_KEY, profileId)
        val encrypted = preferences.getString(tokenKey, null) ?: return null
        val token = runCatching { cipher.decrypt(encrypted) }
            .onFailure { preferences.edit().remove(tokenKey).apply() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: return null
        val metadata = preferences.getString(profileKey(METADATA_KEY, profileId), null)
            ?.let { runCatching { json.decodeFromString<StoredMetadata>(it) }.getOrNull() }
            ?: return null
        AniListStoredAuth(
            accessToken = token,
            userId = metadata.userId,
            userName = metadata.userName,
            expiresAtEpochMs = metadata.expiresAtEpochMs,
            needsReconnection = metadata.needsReconnection
        )
    }

    private fun profileKey(key: String, profileId: Int): String = "$key.p$profileId"

    private class CachedAuth(val auth: AniListStoredAuth?)

    @Serializable
    private data class StoredMetadata(
        val userId: Long,
        val userName: String,
        val expiresAtEpochMs: Long? = null,
        val needsReconnection: Boolean = false
    )

    internal companion object {
        const val PREFERENCES_NAME = "nuvio_anilist_auth"
        const val METADATA_KEY = "metadata"
        const val TOKEN_KEY = "access_token"
    }
}

/** Turns the access token into the string kept on disk and back. */
internal interface AniListTokenCipher {
    fun encrypt(value: String): String
    fun decrypt(value: String): String
}

/** AES/GCM with an Android Keystore key, the same scheme as AndroidSimklAuthStorage. */
internal class KeystoreAniListTokenCipher : AniListTokenCipher {
    override fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        return "${cipher.iv.toBase64()}.${cipher.doFinal(value.toByteArray()).toBase64()}"
    }

    override fun decrypt(value: String): String {
        val separator = value.indexOf('.')
        require(separator > 0 && separator < value.lastIndex)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(),
            GCMParameterSpec(GCM_TAG_BITS, value.substring(0, separator).fromBase64())
        )
        return cipher.doFinal(value.substring(separator + 1).fromBase64()).toString(Charsets.UTF_8)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    private fun ByteArray.toBase64(): String = Base64.encodeToString(this, Base64.NO_WRAP)

    private fun String.fromBase64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "com.nuvio.tv.anilist.credentials.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
