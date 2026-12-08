package app.tessera.data.mapper

import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.remote.RemoteNoteCover
import app.tessera.data.remote.isCoverHexColor
import app.tessera.data.remote.isUnsplashImageUrl
import app.tessera.data.remote.isUnsplashProfileUrl
import app.tessera.domain.model.NoteCover

internal fun NoteEntity.cover(): NoteCover? {
    val photoId = coverPhotoId?.takeIf { it.isNotEmpty() } ?: return null
    val imageUrl = coverImageUrl?.takeIf { it.isNotEmpty() } ?: return null
    return NoteCover(
        photoId = photoId,
        imageUrl = imageUrl,
        color = coverColor,
        authorName = coverAuthorName.orEmpty(),
        authorUrl = coverAuthorUrl.orEmpty(),
    )
}

internal fun NoteEntity.withCover(cover: NoteCover?): NoteEntity =
    copy(
        coverPhotoId = cover?.photoId,
        coverImageUrl = cover?.imageUrl,
        coverColor = cover?.color,
        coverAuthorName = cover?.authorName,
        coverAuthorUrl = cover?.authorUrl,
    )

internal fun NoteEntity.remoteCover(): RemoteNoteCover? =
    cover()?.let {
        RemoteNoteCover(
            photoId = it.photoId,
            imageUrl = it.imageUrl,
            color = it.color,
            authorName = it.authorName,
            authorUrl = it.authorUrl,
        )
    }

internal fun RemoteNoteCover?.trusted(): NoteCover? {
    if (this == null || photoId.isEmpty() || !isUnsplashImageUrl(imageUrl)) return null
    return NoteCover(
        photoId = photoId,
        imageUrl = imageUrl,
        color = color?.takeIf(::isCoverHexColor),
        authorName = authorName,
        authorUrl = authorUrl.takeIf(::isUnsplashProfileUrl).orEmpty(),
    )
}
