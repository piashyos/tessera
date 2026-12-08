package app.tessera.domain.model

data class CoverPhoto(
    val id: String,
    val thumbUrl: String,
    val imageUrl: String,
    val color: String?,
    val authorName: String,
    val authorUrl: String,
    val downloadLocation: String,
)

sealed interface CoverPhotosResult {
    data class Photos(val photos: List<CoverPhoto>) : CoverPhotosResult

    data object NotConfigured : CoverPhotosResult

    data object RateLimited : CoverPhotosResult

    data object Failed : CoverPhotosResult
}

fun CoverPhoto.toNoteCover(): NoteCover =
    NoteCover(
        photoId = id,
        imageUrl = imageUrl,
        color = color,
        authorName = authorName,
        authorUrl = authorUrl,
    )
