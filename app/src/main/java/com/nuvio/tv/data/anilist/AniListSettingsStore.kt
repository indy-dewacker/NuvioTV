package com.nuvio.tv.data.anilist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

interface AniListSettingsStore {
    fun useAniListForAnime(profileId: Int): Flow<Boolean>

    /** The active profile's "Use AniList for anime" preference. */
    val useAniListForAnime: StateFlow<Boolean>

    suspend fun setUseAniListForAnime(profileId: Int, enabled: Boolean)
}

/** Keeps "Use AniList for anime" per profile in that profile's DataStore, on by default. */
class DataStoreAniListSettingsStore(
    private val storeFor: (profileId: Int) -> DataStore<Preferences>,
    activeProfileId: StateFlow<Int>,
    scope: CoroutineScope
) : AniListSettingsStore {
    override fun useAniListForAnime(profileId: Int): Flow<Boolean> =
        storeFor(profileId).data
            .map { preferences -> preferences[USE_FOR_ANIME_KEY] ?: DEFAULT_USE_FOR_ANIME }
            .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    override val useAniListForAnime: StateFlow<Boolean> = activeProfileId
        .flatMapLatest(::useAniListForAnime)
        .stateIn(scope, SharingStarted.Eagerly, DEFAULT_USE_FOR_ANIME)

    override suspend fun setUseAniListForAnime(profileId: Int, enabled: Boolean) {
        storeFor(profileId).edit { preferences -> preferences[USE_FOR_ANIME_KEY] = enabled }
    }

    companion object {
        const val FEATURE_NAME = "anilist_settings"
        const val DEFAULT_USE_FOR_ANIME = true
        private val USE_FOR_ANIME_KEY = booleanPreferencesKey("use_anilist_for_anime")
    }
}
