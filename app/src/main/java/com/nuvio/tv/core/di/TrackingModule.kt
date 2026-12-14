package com.nuvio.tv.core.di

import com.nuvio.tv.core.tracking.TrackingLibraryProvider
import com.nuvio.tv.core.tracking.TrackingRatingProvider
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
abstract class TrackingModule {
    // No rating provider is bound now; the port keeps its (empty) set (ADR-0011).
    @Multibinds
    abstract fun ratingProviders(): Set<@JvmSuppressWildcards TrackingRatingProvider>

    // Same for the library and list ports: AniList and local bind none of them.
    @Multibinds
    abstract fun libraryProviders(): Set<@JvmSuppressWildcards TrackingLibraryProvider>
}
