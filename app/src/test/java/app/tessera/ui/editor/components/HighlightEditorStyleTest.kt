package app.tessera.ui.editor.components

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.ui.theme.accentRoles
import app.tessera.ui.editor.engine.EditorStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HighlightEditorStyleTest {
    @get:Rule val rule = createComposeRule()

    private val accents = listOf(AccentColor.Purple, AccentColor.Pink, AccentColor.Orange, AccentColor.Teal, AccentColor.Blue)

    private fun check(classic: Boolean, dark: Boolean) {
        lateinit var style: EditorStyle
        var containers = emptyList<Int>()
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                style = rememberEditorStyle()
                containers = accents.map { accentRoles(it).container.toArgb() }
            }
        }
        rule.waitForIdle()
        assertEquals(HighlightColor.entries.size, style.highlightColors.size)
        assertEquals(containers, style.highlightColors)
    }

    @Test fun theEditorColorsAreTheContainersOfTheAccentsInTesseraLight() = check(classic = false, dark = false)

    @Test fun theEditorColorsAreTheContainersOfTheAccentsInTesseraDark() = check(classic = false, dark = true)

    @Test fun theEditorColorsAreTheContainersOfTheAccentsInClassicLight() = check(classic = true, dark = false)

    @Test fun theEditorColorsAreTheContainersOfTheAccentsInClassicDark() = check(classic = true, dark = true)

    @Test fun theMapOrderMatchesTheEnum() {
        assertEquals(accents, HighlightColor.entries.map { it.accent() })
    }

    @androidx.compose.runtime.Composable
    private fun expected() = accents.map { accentRoles(it).container.toArgb() }

    @Test fun aNewPaletteInClassicGivesTheColorsOfThatPalette() {
        val palette = androidx.compose.runtime.mutableStateOf(ThemePalette.WARM)
        val seen = mutableListOf<Pair<List<Int>, List<Int>>>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true, palette = palette.value) {
                seen += rememberEditorStyle().highlightColors to expected()
            }
        }
        rule.waitForIdle()
        assertEquals(seen.last().second, seen.last().first)
        palette.value = ThemePalette.SAGE
        rule.waitForIdle()
        val second = seen.last()
        assertEquals(second.second, second.first)
    }

    @Test fun aNewSkinGivesTheColorsOfThatSkin() {
        val classic = androidx.compose.runtime.mutableStateOf(false)
        val seen = mutableListOf<Pair<List<Int>, List<Int>>>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic.value) {
                seen += rememberEditorStyle().highlightColors to expected()
            }
        }
        rule.waitForIdle()
        assertEquals(seen.last().second, seen.last().first)
        classic.value = true
        rule.waitForIdle()
        assertEquals(seen.last().second, seen.last().first)
    }

    @Test fun aNewThemeGivesNewColors() {
        val dark = androidx.compose.runtime.mutableStateOf(false)
        val seen = mutableListOf<List<Int>>()
        rule.setContent {
            TesseraTheme(darkTheme = dark.value, dynamicColor = false) {
                seen += rememberEditorStyle().highlightColors
            }
        }
        rule.waitForIdle()
        val light = seen.last()
        dark.value = true
        rule.waitForIdle()
        assertEquals(false, light == seen.last())
    }
}
