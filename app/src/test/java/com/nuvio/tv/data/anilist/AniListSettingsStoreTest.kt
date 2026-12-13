package com.nuvio.tv.data.anilist

import com.nuvio.tv.TestPreferencesStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListSettingsStoreTest {
    private val stores = mutableMapOf<Int, TestPreferencesStore>()
    private val activeProfile = MutableStateFlow(1)

    @Test
    fun `defaults to true and a change applies to one profile only`() = runTest(UnconfinedTestDispatcher()) {
        val store = DataStoreAniListSettingsStore({ stores.getOrPut(it) { TestPreferencesStore() } }, activeProfile, backgroundScope)

        assertTrue(store.useAniListForAnime(1).first())
        assertTrue(store.useAniListForAnime.value)

        store.setUseAniListForAnime(1, false)

        assertFalse(store.useAniListForAnime(1).first())
        assertTrue(store.useAniListForAnime(2).first())
        assertFalse(store.useAniListForAnime.value)

        activeProfile.value = 2
        assertTrue(store.useAniListForAnime.value)
        assertEquals(setOf(1, 2), stores.keys)
    }
}
