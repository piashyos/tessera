package app.tessera.ui.editor.cover

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal const val UnsplashHomeUrl = "https://unsplash.com/?utm_source=tessera&utm_medium=referral"

private const val UnsplashUtm = "utm_source=tessera&utm_medium=referral"
private val HexColor = Regex("#[0-9A-Fa-f]{6}")

internal fun withUnsplashUtm(url: String): String {
    val separator = if ('?' in url) '&' else '?'
    return "$url$separator$UnsplashUtm"
}

internal fun coverColorOrNull(hex: String?): Color? {
    if (hex == null || !HexColor.matches(hex)) return null
    return Color(
        red = hex.substring(1, 3).toInt(16),
        green = hex.substring(3, 5).toInt(16),
        blue = hex.substring(5, 7).toInt(16),
    )
}

@Composable
internal fun coverFillColor(hex: String?): Color =
    coverColorOrNull(hex) ?: MaterialTheme.colorScheme.surfaceContainerHigh
