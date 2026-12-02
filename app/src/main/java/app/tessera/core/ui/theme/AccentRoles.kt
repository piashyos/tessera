@file:SuppressLint("RestrictedApi")

package app.tessera.core.ui.theme

import android.annotation.SuppressLint
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import com.google.android.material.color.utilities.TonalPalette

@Immutable
data class AccentRoles(
  val accent: Color,
  val onAccent: Color,
  val container: Color,
  val content: Color,
  val cardTint: Color,
)

fun classicAccentRoles(seed: Color, primary: Color, dark: Boolean): AccentRoles {
  val palette = TonalPalette.fromInt(MaterialColors.harmonize(seed.toArgb(), primary.toArgb()))
  fun tone(t: Int) = Color(palette.tone(t))
  return if (dark) {
    AccentRoles(accent = tone(80), onAccent = tone(20), container = tone(30), content = tone(90), cardTint = tone(20))
  } else {
    AccentRoles(accent = tone(40), onAccent = tone(100), container = tone(90), content = tone(10), cardTint = tone(95))
  }
}

internal fun hueAccentRoles(hue: Float, dark: Boolean): AccentRoles {
  val container = if (dark) Color.hsl(hue, 0.30f, 0.30f) else Color.hsl(hue, 0.52f, 0.86f)
  val content = if (dark) Color.hsl(hue, 0.45f, 0.82f) else Color.hsl(hue, 0.55f, 0.30f)
  val cardTint = if (dark) Color.hsl(hue, 0.20f, 0.19f) else Color.hsl(hue, 0.45f, 0.94f)
  return AccentRoles(accent = content, onAccent = container, container = container, content = content, cardTint = cardTint)
}

internal fun hueOf(seed: Color): Float {
  val hsl = FloatArray(3)
  ColorUtils.colorToHSL(seed.toArgb(), hsl)
  return hsl[0]
}

internal fun hashSeed(hue: Float): Color = Color.hsl(hue, 0.65f, 0.5f)

@Composable
private fun isDarkScheme() = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun accentRoles(color: AccentColor): AccentRoles {
  val dark = isDarkScheme()
  val classic = LocalClassicMaterial.current
  val primary = MaterialTheme.colorScheme.primary
  return remember(color, dark, classic, primary) {
    if (classic) {
      classicAccentRoles(color.seed, primary, dark)
    } else {
      AccentRoles(
        accent = color.content(dark),
        onAccent = color.container(dark),
        container = color.container(dark),
        content = color.content(dark),
        cardTint = color.cardTint(dark),
      )
    }
  }
}

@Composable
fun accentRoles(seed: Color): AccentRoles {
  val dark = isDarkScheme()
  val classic = LocalClassicMaterial.current
  val primary = MaterialTheme.colorScheme.primary
  return remember(seed, dark, classic, primary) {
    if (classic) classicAccentRoles(seed, primary, dark) else hueAccentRoles(hueOf(seed), dark)
  }
}

@Composable
internal fun hashAccentRoles(hue: Float): AccentRoles {
  val dark = isDarkScheme()
  val classic = LocalClassicMaterial.current
  val primary = MaterialTheme.colorScheme.primary
  return remember(hue, dark, classic, primary) {
    if (classic) classicAccentRoles(hashSeed(hue), primary, dark) else hueAccentRoles(hue, dark)
  }
}
