package app.tessera.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val UNSPLASH_IMAGE_HOST = "images.unsplash.com"
internal const val UNSPLASH_PROFILE_HOST = "unsplash.com"

private val HEX_COLOR = Regex("#[0-9A-Fa-f]{6}")

internal fun isCoverHexColor(color: String): Boolean = HEX_COLOR.matches(color)

internal fun isUnsplashImageUrl(url: String): Boolean = isHttpsUrlOnHost(url, UNSPLASH_IMAGE_HOST)

internal fun isUnsplashProfileUrl(url: String): Boolean = isHttpsUrlOnHost(url, UNSPLASH_PROFILE_HOST)

private fun isHttpsUrlOnHost(url: String, host: String): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    return parsed.scheme == "https" &&
        parsed.host == host &&
        parsed.port == 443 &&
        parsed.username.isEmpty() &&
        parsed.password.isEmpty()
}
