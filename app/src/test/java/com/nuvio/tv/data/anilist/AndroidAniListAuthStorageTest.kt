package com.nuvio.tv.data.anilist

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidAniListAuthStorageTest {
    private val preferences = FakeSharedPreferences()
    private val cipher = ReversingCipher()

    @Test
    fun `token is stored through the cipher under a per-profile key`() {
        val storage = AndroidAniListAuthStorage(preferences, cipher)

        storage.write(1, AniListStoredAuth("token-one", 42, "neo", 2_000L))
        storage.write(2, AniListStoredAuth("token-two", 77, "trinity", 3_000L))

        assertEquals("enc:eno-nekot", preferences.values["access_token.p1"])
        assertEquals("enc:owt-nekot", preferences.values["access_token.p2"])
        assertFalse(preferences.values.values.any { it == "token-one" || it == "token-two" })
    }

    @Test
    fun `a reload reads each profile apart and keeps needsReconnection`() {
        AndroidAniListAuthStorage(preferences, cipher).apply {
            write(1, AniListStoredAuth("token-one", 42, "neo", 2_000L, needsReconnection = true))
            write(2, AniListStoredAuth("token-two", 77, "trinity", null))
        }

        val reloaded = AndroidAniListAuthStorage(preferences, cipher)

        assertEquals(AniListStoredAuth("token-one", 42, "neo", 2_000L, needsReconnection = true), reloaded.read(1))
        assertEquals(AniListStoredAuth("token-two", 77, "trinity", null), reloaded.read(2))
        assertNull(reloaded.read(3))
    }

    @Test
    fun `delete removes one profile and survives a reload`() {
        AndroidAniListAuthStorage(preferences, cipher).apply {
            write(1, AniListStoredAuth("token-one", 42, "neo", 2_000L))
            write(2, AniListStoredAuth("token-two", 77, "trinity", 3_000L))
            delete(1)
        }

        val reloaded = AndroidAniListAuthStorage(preferences, cipher)

        assertNull(reloaded.read(1))
        assertEquals("token-two", reloaded.read(2)?.accessToken)
    }

    @Test
    fun `a token that no longer decrypts is dropped`() {
        preferences.values["access_token.p1"] = "garbage"
        preferences.values["metadata.p1"] = """{"userId":42,"userName":"neo"}"""

        assertNull(AndroidAniListAuthStorage(preferences, cipher).read(1))
        assertNull(preferences.values["access_token.p1"])
    }

    /** Stands in for the Keystore cipher, which cannot run on the JVM. */
    private class ReversingCipher : AniListTokenCipher {
        override fun encrypt(value: String) = "enc:" + value.reversed()
        override fun decrypt(value: String): String {
            require(value.startsWith("enc:"))
            return value.removePrefix("enc:").reversed()
        }
    }

    private class FakeSharedPreferences : SharedPreferences {
        val values = mutableMapOf<String, String?>()

        override fun getString(key: String, defValue: String?): String? = values[key] ?: defValue
        override fun contains(key: String) = key in values
        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = defValue
        override fun getLong(key: String, defValue: Long) = defValue
        override fun getFloat(key: String, defValue: Float) = defValue
        override fun getBoolean(key: String, defValue: Boolean) = defValue
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = Editor()

        private inner class Editor : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, String?>()
            private val removes = mutableSetOf<String>()
            private var clear = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                puts[key] = value
                return this
            }
            override fun remove(key: String): SharedPreferences.Editor {
                removes += key
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clear = true
                return this
            }
            override fun putStringSet(key: String, values: MutableSet<String>?) = this
            override fun putInt(key: String, value: Int) = this
            override fun putLong(key: String, value: Long) = this
            override fun putFloat(key: String, value: Float) = this
            override fun putBoolean(key: String, value: Boolean) = this
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clear) values.clear()
                removes.forEach(values::remove)
                values.putAll(puts)
            }
        }
    }
}
