package app.tessera.core.di

import app.tessera.data.remote.LinkPreviewFetcher
import app.tessera.data.remote.OkHttpLinkPreviewFetcher
import app.tessera.data.remote.newLinkPreviewClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Qualifier
import javax.inject.Singleton

/** The OkHttp client for link-card page fetches — separate from the Drive one. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LinkPreviewHttp

@Module
@InstallIn(SingletonComponent::class)
object LinkPreviewModule {
    @Provides
    @Singleton
    @LinkPreviewHttp
    fun provideLinkPreviewClient(): OkHttpClient = newLinkPreviewClient()

    @Provides
    @Singleton
    fun provideLinkPreviewFetcher(@LinkPreviewHttp client: OkHttpClient): LinkPreviewFetcher =
        OkHttpLinkPreviewFetcher(client)
}
