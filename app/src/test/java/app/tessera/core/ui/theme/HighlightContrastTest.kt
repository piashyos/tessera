package app.tessera.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightContrastTest {
  private val markerAccents = listOf(AccentColor.Purple, AccentColor.Pink, AccentColor.Orange, AccentColor.Teal, AccentColor.Blue)
  private val materialYouSeeds = listOf(0xFFD32F2F.toInt(), 0xFF388E3C.toInt(), 0xFF1976D2.toInt())

  private class Scheme(
    val name: String,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val fill: (AccentColor) -> Color,
    val tick: (AccentColor) -> Color,
    val outline: Color? = null,
    val card: Color? = null,
  )

  private fun ratio(a: Color, b: Color): Double {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
  }

  private fun tessera(name: String, dark: Boolean, onSurface: Color, onSurfaceVariant: Color) = Scheme(
    name = name,
    onSurface = onSurface,
    onSurfaceVariant = onSurfaceVariant,
    fill = { it.container(dark) },
    tick = { it.content(dark) },
  )

  private fun classic(name: String, dark: Boolean, scheme: ColorScheme) = Scheme(
    name = name,
    onSurface = scheme.onSurface,
    onSurfaceVariant = scheme.onSurfaceVariant,
    fill = { classicAccentRoles(it.seed, scheme.primary, dark).container },
    tick = { classicAccentRoles(it.seed, scheme.primary, dark).content },
    outline = scheme.outline,
    card = scheme.surfaceContainerLow,
  )

  private fun allSchemes(): List<Scheme> = buildList {
    for (dark in listOf(false, true)) {
      val mode = if (dark) "dark" else "light"
      for (p in ThemePalette.entries) {
        val c = paletteColors(p, dark)
        add(tessera("tessera $p $mode", dark, c.onSurface, c.onSurfaceVariant))
      }
      for (seed in materialYouSeeds) for (style in ThemeStyle.entries) {
        val s = schemeForSeed(seed, style, dark)
        add(tessera("tessera material-you %08X $style $mode".format(seed), dark, s.onSurface, s.onSurfaceVariant))
      }
      add(classic("classic base $mode", dark, if (dark) darkColorScheme() else lightColorScheme()))
      for (seed in materialYouSeeds) for (style in ThemeStyle.entries) {
        add(classic("classic material-you %08X $style $mode".format(seed), dark, schemeForSeed(seed, style, dark)))
      }
    }
  }

  private fun forAll(min: Double, measure: (Scheme, AccentColor) -> Double) {
    val failures = buildList {
      for (scheme in allSchemes()) for (accent in markerAccents) {
        val actual = measure(scheme, accent)
        if (actual < min) add("${scheme.name} ${accent.key}: %.2f < $min".format(actual))
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test fun schemeSetCoversEveryPaletteAndSeedInBothSkins() {
    assertEquals(2 * (ThemePalette.entries.size + materialYouSeeds.size * ThemeStyle.entries.size + 1 + materialYouSeeds.size * ThemeStyle.entries.size), allSchemes().size)
  }

  @Test fun onSurfaceOnMarker_atLeast4_5() = forAll(4.5) { s, a -> ratio(s.onSurface, s.fill(a)) }

  @Test fun onSurfaceVariantOnMarker_atLeast3() = forAll(3.0) { s, a -> ratio(s.onSurfaceVariant, s.fill(a)) }

  @Test fun checkmarkOnMarkerDot_atLeast3() = forAll(3.0) { s, a -> ratio(s.tick(a), s.fill(a)) }

  @Test fun outlineOfAClassicMarkerDotOnTheCard_atLeast3() {
    val classicSchemes = allSchemes().filter { it.outline != null }
    assertTrue(classicSchemes.isNotEmpty())
    val failures = classicSchemes.mapNotNull { s ->
      val actual = ratio(s.outline!!, s.card!!)
      if (actual < 3.0) "${s.name}: %.2f < 3.0".format(actual) else null
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }
}
