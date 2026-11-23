package app.tessera.data.mapper

import app.tessera.data.local.entity.LinkPreviewEntity
import app.tessera.domain.model.LinkPreview

internal fun LinkPreviewEntity.toDomain() = LinkPreview(url, title, siteName, imageUrl)

internal fun LinkPreview.toEntity(fetchedAt: Long) = LinkPreviewEntity(url, title, siteName, imageUrl, fetchedAt)
