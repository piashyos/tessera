package app.tessera.core.di

import app.tessera.BuildConfig
import app.tessera.data.remote.newUnsplashClient
import app.tessera.data.repository.CoverPhotoRepositoryImpl
import app.tessera.domain.repository.CoverPhotoRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UnsplashHttp

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UnsplashBaseUrl

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UnsplashAccessKey

@Module
@InstallIn(SingletonComponent::class)
object UnsplashModule {
    @Provides
    @Singleton
    @UnsplashHttp
    fun provideUnsplashClient(): OkHttpClient = newUnsplashClient()

    @Provides
    @UnsplashBaseUrl
    fun provideUnsplashBaseUrl(): String = "https://api.unsplash.com"

    @Provides
    @UnsplashAccessKey
    fun provideUnsplashAccessKey(): String = BuildConfig.UNSPLASH_ACCESS_KEY

    @Provides
    @Singleton
    fun provideCoverPhotoRepository(
        @UnsplashHttp client: OkHttpClient,
        @UnsplashBaseUrl baseUrl: String,
        @UnsplashAccessKey accessKey: String,
    ): CoverPhotoRepository = CoverPhotoRepositoryImpl(client, baseUrl, accessKey)
}
