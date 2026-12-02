package app.tessera.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.tessera.TagChipColors
import app.tessera.core.ui.tessera.rememberTagChipColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AccentRolesTest {
  @get:Rule
  val composeRule = createComposeRule()

  private fun ratio(a: Color, b: Color): Double {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
  }

  private fun <T> resolve(
    classic: Boolean,
    items: List<T>,
    pick: @androidx.compose.runtime.Composable (T) -> AccentRoles,
  ): Map<Boolean, List<AccentRoles>> {
    val out = mutableMapOf<Boolean, List<AccentRoles>>()
    composeRule.setContent {
      for (dark in listOf(false, true)) {
        TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
          out[dark] = items.map { pick(it) }
        }
      }
    }
    composeRule.waitForIdle()
    return out
  }

  private fun primaryOf(dark: Boolean) = if (dark) darkColorScheme().primary else lightColorScheme().primary

  @Test fun `outside classic every accent keeps its current tones`() {
    val result = resolve(classic = false, items = AccentColor.entries) { accentRoles(it) }
    for (dark in listOf(false, true)) AccentColor.entries.forEachIndexed { i, c ->
      val r = result.getValue(dark)[i]
      assertEquals("${c.key} dark=$dark container", c.container(dark), r.container)
      assertEquals("${c.key} dark=$dark content", c.content(dark), r.content)
      assertEquals("${c.key} dark=$dark cardTint", c.cardTint(dark), r.cardTint)
      assertEquals("${c.key} dark=$dark accent", c.content(dark), r.accent)
      assertEquals("${c.key} dark=$dark onAccent", c.container(dark), r.onAccent)
    }
  }

  @Test fun `outside classic hash tag colors keep the previous formulas`() {
    val tags = listOf("work", "idea", "todo", "личное", "")
    val actual = mutableMapOf<Boolean, List<TagChipColors>>()
    composeRule.setContent {
      for (dark in listOf(false, true)) {
        TesseraTheme(darkTheme = dark, dynamicColor = false) { actual[dark] = tags.map { rememberTagChipColors(it) } }
      }
    }
    composeRule.waitForIdle()
    for (dark in listOf(false, true)) tags.forEachIndexed { i, tag ->
      val hue = (((tag.hashCode() % 360) + 360) % 360).toFloat()
      val (container, content) = if (dark) {
        Color.hsl(hue, 0.30f, 0.30f) to Color.hsl(hue, 0.45f, 0.82f)
      } else {
        Color.hsl(hue, 0.52f, 0.86f) to Color.hsl(hue, 0.55f, 0.30f)
      }
      assertEquals("$tag dark=$dark container", container, actual.getValue(dark)[i].container)
      assertEquals("$tag dark=$dark content", content, actual.getValue(dark)[i].content)
    }
  }

  @Test fun `classic composable matches the pure function`() {
    val result = resolve(classic = true, items = AccentColor.entries) { accentRoles(it) }
    for (dark in listOf(false, true)) AccentColor.entries.forEachIndexed { i, c ->
      assertEquals("${c.key} dark=$dark", classicAccentRoles(c.seed, primaryOf(dark), dark), result.getValue(dark)[i])
    }
  }

  @Test fun `classic seed overload matches the pure function`() {
    val seeds = UserColors.palette
    val result = resolve(classic = true, items = seeds) { accentRoles(it) }
    for (dark in listOf(false, true)) seeds.forEachIndexed { i, seed ->
      assertEquals(classicAccentRoles(seed, primaryOf(dark), dark), result.getValue(dark)[i])
    }
  }

  @Test fun `classic roles keep 4_5 contrast for accents, user colors and hash tags`() {
    val hashSeeds = listOf("work", "idea", "todo", "личное", "reading").map {
      hashSeed((((it.hashCode() % 360) + 360) % 360).toFloat())
    }
    val seeds = AccentColor.entries.map { it.key to it.seed } +
      UserColors.palette.mapIndexed { i, c -> "user$i" to c } +
      hashSeeds.mapIndexed { i, c -> "hash$i" to c }
    val failures = buildList {
      for (dark in listOf(false, true)) {
        val primary = if (dark) darkColorScheme().primary else lightColorScheme().primary
        for ((name, seed) in seeds) {
          val r = classicAccentRoles(seed, primary, dark)
          val a = ratio(r.content, r.container)
          val b = ratio(r.onAccent, r.accent)
          if (a < 4.5) add("$name dark=$dark content/container %.2f".format(a))
          if (b < 4.5) add("$name dark=$dark onAccent/accent %.2f".format(b))
        }
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }
}
