package app.tessera.ui.settings

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.settings.components.ThemePickerSheet
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ThemePickerSheetRevealTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val dynamicColor = mutableStateOf(true)
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val styleSection = context.getString(R.string.settings_style_section)
    private val paletteSwatch = context.getString(R.string.settings_palette_warm)

    private fun showSheet() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                ThemePickerSheet(
                    selected = ThemeMode.AUTO,
                    dynamicColor = dynamicColor.value,
                    selectedPalette = ThemePalette.Default,
                    selectedStyle = ThemeStyle.Default,
                    amoled = false,
                    classic = false,
                    onSelectTheme = {},
                    onToggleDynamic = {},
                    onSelectPalette = {},
                    onSelectStyle = {},
                    onToggleAmoled = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun setDynamic(value: Boolean) {
        composeRule.runOnIdle { dynamicColor.value = value }
    }

    private fun frames(count: Int) = repeat(count) {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    @Test
    fun styleAndPaletteCrossFadeWhenDynamicColorIsToggled() {
        showSheet()
        composeRule.onNodeWithText(styleSection).assertExists()
        composeRule.onNodeWithContentDescription(paletteSwatch).assertDoesNotExist()

        setDynamic(false)
        frames(3)
        composeRule.onNodeWithText(styleSection).assertExists()
        composeRule.onNodeWithContentDescription(paletteSwatch).assertExists()

        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(styleSection).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(paletteSwatch).assertExists()

        setDynamic(true)
        frames(3)
        composeRule.onNodeWithText(styleSection).assertExists()
        composeRule.onNodeWithContentDescription(paletteSwatch).assertExists()

        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(styleSection).assertExists()
        composeRule.onNodeWithContentDescription(paletteSwatch).assertDoesNotExist()
    }
}
