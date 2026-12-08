package app.tessera.domain.repository

import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult

interface CoverPhotoRepository {
    suspend fun search(query: String): CoverPhotosResult

    suspend fun trackDownload(photo: CoverPhoto)
}
