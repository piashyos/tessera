package app.tessera.domain.model

data class NoteCover(
    val photoId: String,
    val imageUrl: String,
    val color: String?,
    val authorName: String,
    val authorUrl: String,
)
