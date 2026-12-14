package com.nuvio.tv.core.di

import com.nuvio.tv.core.tracking.TrackingLibraryProvider
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.data.local.AndroidTraktLibraryStorage
import com.nuvio.tv.data.local.TraktLibraryStorage
import com.nuvio.tv.data.trakt.AndroidTraktSyncStorage
import com.nuvio.tv.data.trakt.TraktApiSyncRemote
import com.nuvio.tv.data.trakt.TraktRatings
import com.nuvio.tv.data.trakt.TraktSyncRemote
import com.nuvio.tv.data.trakt.TraktSyncStorage
import com.nuvio.tv.data.repository.AndroidTraktEpisodeMappingStorage
import com.nuvio.tv.data.repository.TraktEpisodeMappingStorage
import com.nuvio.tv.data.repository.TraktTrackingLibraryProvider
import com.nuvio.tv.data.repository.TraktTrackingProvider
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingRatingProvider
import com.nuvio.tv.data.repository.TraktTrackingHistoryWriter
import com.nuvio.tv.data.repository.TraktTrackingProgressProvider
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.data.mdblist.MdbListTrackingHistoryWriter
import com.nuvio.tv.data.mdblist.MdbListTrackingProgressProvider
import com.nuvio.tv.data.mdblist.MdbListTrackingProvider
import com.nuvio.tv.data.mdblist.MdbListUserRatings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TrackingModule {
    @Binds
    @IntoSet
    abstract fun bindMdbListLibrary(provider: com.nuvio.tv.data.mdblist.MdbListTrackingLibraryProvider): TrackingLibraryProvider

    @Binds
    @IntoSet
    abstract fun bindMdbListProvider(provider: MdbListTrackingProvider): TrackingProvider

    @Binds
    @IntoSet
    abstract fun bindMdbListProgress(provider: MdbListTrackingProgressProvider): TrackingProgressProvider

    @Binds
    @IntoSet
    abstract fun bindMdbListHistory(writer: MdbListTrackingHistoryWriter): TrackingHistoryWriter

    @Binds
    @IntoSet
    abstract fun bindMdbListRatings(provider: MdbListUserRatings): TrackingRatingProvider

    @Binds
    @IntoSet
    abstract fun bindTraktRatings(provider: TraktRatings): TrackingRatingProvider

    @Binds
    @Singleton
    abstract fun bindTraktLibraryStorage(storage: AndroidTraktLibraryStorage): TraktLibraryStorage

    @Binds
    @Singleton
    abstract fun bindTraktSyncStorage(storage: AndroidTraktSyncStorage): TraktSyncStorage

    @Binds
    @Singleton
    abstract fun bindTraktEpisodeMappingStorage(
        storage: AndroidTraktEpisodeMappingStorage
    ): TraktEpisodeMappingStorage

    @Binds
    @Singleton
    abstract fun bindTraktSyncRemote(remote: TraktApiSyncRemote): TraktSyncRemote

    @Binds
    @IntoSet
    abstract fun bindTraktTrackingLibraryProvider(
        provider: TraktTrackingLibraryProvider
    ): TrackingLibraryProvider

    @Binds
    @IntoSet
    abstract fun bindTraktTrackingProgressProvider(
        provider: TraktTrackingProgressProvider
    ): TrackingProgressProvider

    @Binds
    @IntoSet
    abstract fun bindTraktTrackingHistoryWriter(
        writer: TraktTrackingHistoryWriter
    ): TrackingHistoryWriter

    @Binds
    @IntoSet
    abstract fun bindTraktTrackingProvider(
        provider: TraktTrackingProvider
    ): TrackingProvider

}
