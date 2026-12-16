package app.tessera.core.di

import app.tessera.data.update.newGitHubClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppUpdateNetworkModule {
    @Provides
    @Singleton
    @GitHubHttp
    fun provideGitHubClient(): OkHttpClient = newGitHubClient()
}
