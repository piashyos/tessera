package app.tessera.ui.editor.cover

import app.tessera.core.di.UnsplashModule
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.repository.CoverPhotoRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [UnsplashModule::class])
object FakeUnsplashModule {
    @Provides
    fun provideCoverPhotoRepository(): CoverPhotoRepository = FakeCovers
}

object FakeCovers : CoverPhotoRepository {
    @Volatile var answer: (String) -> CoverPhotosResult = { CoverPhotosResult.NotConfigured }
    @Volatile var latencyMs: Long = 0
    val queries = CopyOnWriteArrayList<String>()
    val tracked = CopyOnWriteArrayList<String>()

    override suspend fun search(query: String): CoverPhotosResult {
        queries += query
        if (latencyMs > 0) delay(latencyMs)
        return answer(query)
    }

    override suspend fun trackDownload(photo: CoverPhoto) {
        tracked += photo.id
    }

    fun reset() {
        answer = { CoverPhotosResult.NotConfigured }
        latencyMs = 0
        queries.clear()
        tracked.clear()
    }
}
