package com.nuvio.tv.core.di

import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.core.network.NoDelaySocketFactory
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.server.AniListConnectServerHost
import com.nuvio.tv.core.server.LocalAniListConnectServerHost
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.data.anilist.AndroidAniListCollectionStorage
import com.nuvio.tv.data.anilist.AndroidAniListAuthStorage
import com.nuvio.tv.data.anilist.AniListApi
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListBookmark
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.AniListScrobbler
import com.nuvio.tv.data.anilist.AniListTrackingProgressProvider
import com.nuvio.tv.data.anilist.AniListTrackingProvider
import com.nuvio.tv.data.anilist.AniListWriteQueue
import com.nuvio.tv.data.anilist.AniListTrackingHistoryWriter
import com.nuvio.tv.data.anilist.DataStoreAniListWriteQueueStorage
import com.nuvio.tv.data.anilist.DefaultAniListAuthRepository
import com.nuvio.tv.data.anilist.DefaultAniListBookmark
import com.nuvio.tv.data.anilist.DefaultAniListOwnership
import com.nuvio.tv.data.anilist.DefaultAniListScrobbler
import com.nuvio.tv.data.anilist.DefaultAniListWriteQueue
import com.nuvio.tv.data.anilist.OkHttpAniListApi
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressPreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object AniListModule {
    @Provides
    @Singleton
    @Named("anilist")
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .dns(IPv4FirstDns())
        .socketFactory(NoDelaySocketFactory)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun api(@Named("anilist") client: OkHttpClient): AniListApi = OkHttpAniListApi(client)

    @Provides
    @Singleton
    fun defaultAuthRepository(
        api: AniListApi,
        storage: AndroidAniListAuthStorage,
        profileDataStore: ProfileDataStore
    ): DefaultAniListAuthRepository {
        // Not ProfileManager: it injects every ProfileScopedCredentialStore, this one included.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val activeProfileId = profileDataStore.activeProfileId.stateIn(scope, SharingStarted.Eagerly, 1)
        return DefaultAniListAuthRepository(api, storage, activeProfileId, scope)
    }

    @Provides
    fun authRepository(repository: DefaultAniListAuthRepository): AniListAuthRepository = repository

    @Provides
    @IntoSet
    fun credentialStore(repository: DefaultAniListAuthRepository): ProfileScopedCredentialStore = repository

    @Provides
    @Singleton
    fun ownership(auth: AniListAuthRepository): AniListOwnership =
        DefaultAniListOwnership(auth, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @Singleton
    fun scrobbler(queue: DefaultAniListWriteQueue, profiles: ProfileManager): AniListScrobbler =
        DefaultAniListScrobbler(queue, profiles.activeProfileId)

    @Provides
    @Singleton
    fun defaultWriteQueue(
        api: AniListApi,
        auth: AniListAuthRepository,
        factory: ProfileDataStoreFactory,
        profiles: ProfileManager
    ): DefaultAniListWriteQueue = DefaultAniListWriteQueue(
        api = api,
        auth = auth,
        storage = DataStoreAniListWriteQueueStorage { profileId ->
            factory.get(profileId, DataStoreAniListWriteQueueStorage.FEATURE_NAME)
        },
        activeProfileId = profiles.activeProfileId,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    @Provides
    fun writeQueue(queue: DefaultAniListWriteQueue): AniListWriteQueue = queue

    @Provides
    @Singleton
    fun bookmark(
        auth: AniListAuthRepository,
        provider: AniListTrackingProgressProvider,
        queue: DefaultAniListWriteQueue,
        profiles: ProfileManager,
        watchProgress: WatchProgressPreferences
    ): AniListBookmark = DefaultAniListBookmark(
        auth = auth,
        provider = provider,
        submit = queue::submit,
        clearPositions = { profileId, contentId -> watchProgress.removeProgress(contentId, profileId = profileId) },
        activeProfileId = profiles.activeProfileId,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    @Provides
    @IntoSet
    fun historyWriter(queue: DefaultAniListWriteQueue): TrackingHistoryWriter = AniListTrackingHistoryWriter(queue)

    @Provides
    @Singleton
    fun trackingProvider(auth: AniListAuthRepository, scrobbler: AniListScrobbler): AniListTrackingProvider =
        AniListTrackingProvider(auth, scrobbler, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @IntoSet
    fun bindTrackingProvider(provider: AniListTrackingProvider): TrackingProvider = provider

    @Provides
    fun connectServerHost(host: LocalAniListConnectServerHost): AniListConnectServerHost = host

    @Provides
    @Singleton
    fun progressProvider(
        api: AniListApi,
        auth: AniListAuthRepository,
        writeQueue: AniListWriteQueue,
        factory: ProfileDataStoreFactory,
        profiles: ProfileManager
    ): AniListTrackingProgressProvider = AniListTrackingProgressProvider(
        api = api,
        auth = auth,
        writeQueue = writeQueue,
        storage = AndroidAniListCollectionStorage(factory),
        activeProfileId = profiles.activeProfileId,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    @Provides
    @IntoSet
    fun bindProgressProvider(provider: AniListTrackingProgressProvider): TrackingProgressProvider = provider
}
