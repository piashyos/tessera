package app.tessera.data.remote

import app.tessera.domain.model.CoverPhoto
import org.json.JSONException
import org.json.JSONObject

internal fun parseCoverPhotos(json: String): List<CoverPhoto>? {
    val results =
        try {
            JSONObject(json).optJSONArray("results")
        } catch (e: JSONException) {
            null
        } ?: return null
    return (0 until results.length()).mapNotNull { results.optJSONObject(it)?.let(::parseCoverPhoto) }
}

private fun parseCoverPhoto(item: JSONObject): CoverPhoto? {
    val id = item.text("id")?.takeIf { it.isNotEmpty() } ?: return null
    if (item.optInt("width") <= item.optInt("height")) return null
    val urls = item.optJSONObject("urls") ?: return null
    val imageUrl = urls.text("regular")?.takeIf(::isUnsplashImageUrl) ?: return null
    val thumbUrl = urls.text("small")?.takeIf(::isUnsplashImageUrl) ?: return null
    val user = item.optJSONObject("user")
    return CoverPhoto(
        id = id,
        thumbUrl = thumbUrl,
        imageUrl = imageUrl,
        color = item.text("color")?.takeIf(::isCoverHexColor),
        authorName = user?.text("name").orEmpty(),
        authorUrl = user?.optJSONObject("links")?.text("html")?.takeIf(::isUnsplashProfileUrl).orEmpty(),
        downloadLocation = item.optJSONObject("links")?.text("download_location").orEmpty(),
    )
}

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name)
