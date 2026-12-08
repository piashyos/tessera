package app.tessera.test.fakes

import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.repository.CoverPhotoRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

class FakeCoverPhotoRepository(
    var result: CoverPhotosResult = CoverPhotosResult.Photos(emptyList()),
) : CoverPhotoRepository {
    val resultsByQuery: MutableMap<String, CoverPhotosResult> = mutableMapOf()
    var delayMs: Long = 0
    var gate: CompletableDeferred<Unit>? = null
    val searches = mutableListOf<String>()
    val downloads = mutableListOf<CoverPhoto>()

    val searchCount: Int get() = searches.size

    override suspend fun search(query: String): CoverPhotosResult {
        searches += query
        if (delayMs > 0) delay(delayMs)
        gate?.await()
        return resultsByQuery[query] ?: result
    }

    override suspend fun trackDownload(photo: CoverPhoto) {
        downloads += photo
    }
}
