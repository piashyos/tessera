package app.tessera.core.di

import android.content.Context
import app.tessera.core.util.Clock
import app.tessera.data.update.AndroidAppPackageInfo
import app.tessera.data.update.AppPackageInfo
import app.tessera.data.update.AppUpdateRepositoryImpl
import app.tessera.data.update.AppUpdateStore
import app.tessera.data.update.appUpdateStore
import app.tessera.domain.repository.AppUpdateRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitHubHttp

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitHubApiBaseUrl

@Module
@InstallIn(SingletonComponent::class)
object AppUpdateModule {
    @Provides
    @GitHubApiBaseUrl
    fun provideGitHubApiBaseUrl(): String = "https://api.github.com/"

    @Provides
    @Singleton
    fun provideAppUpdateStore(
        @ApplicationContext context: Context,
    ): AppUpdateStore = context.appUpdateStore()

    @Provides
    @Singleton
    fun provideAppPackageInfo(
        @ApplicationContext context: Context,
    ): AppPackageInfo = AndroidAppPackageInfo(context)

    @Provides
    @Singleton
    fun provideAppUpdateRepository(
        @ApplicationContext context: Context,
        @GitHubHttp client: OkHttpClient,
        @GitHubApiBaseUrl baseUrl: String,
        store: AppUpdateStore,
        packageInfo: AppPackageInfo,
        clock: Clock,
    ): AppUpdateRepository =
        AppUpdateRepositoryImpl(
            client = client,
            baseUrl = baseUrl,
            store = store,
            packageInfo = packageInfo,
            clock = clock,
            updatesDir = File(context.filesDir, "updates"),
        )
}
