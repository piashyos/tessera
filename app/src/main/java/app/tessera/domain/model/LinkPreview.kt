package app.tessera.domain.model

/** Page metadata for a link card. [url] is the address that was asked for, not the final one after redirects. */
data class LinkPreview(
    val url: String,
    val title: String?,
    val siteName: String?,
    val imageUrl: String?,
)
