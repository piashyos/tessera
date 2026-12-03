package app.tessera.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.UiTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicSettingsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = composeRule.activity.getString(id)

    private fun showSettings(classic: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
            }
        }
    }

    @Test
    fun classicGroupsHaveASubheadingInTheOriginalCaseAndTilesWithSideMargins() {
        showSettings(classic = true)

        composeRule.onNodeWithText(string(R.string.settings_section_general)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_section_general).uppercase()).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.settings_appearance)).assertExists()
        assertEquals(16.dp, composeRule.onNodeWithTag(UiTestTags.SettingsAppearanceRow).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun notClassicHasTheSameSubheadingAndSideMarginsAsClassic() {
        showSettings(classic = false)

        composeRule.onNodeWithText(string(R.string.settings_section_general)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_section_general).uppercase()).assertDoesNotExist()
        assertEquals(16.dp, composeRule.onNodeWithTag(UiTestTags.SettingsAppearanceRow).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun classicThemeSheetModesAreRadioRows() {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                ThemePickerSheet(
                    selected = ThemeMode.AUTO,
                    dynamicColor = false,
                    selectedPalette = ThemePalette.Default,
                    selectedStyle = ThemeStyle.Default,
                    amoled = false,
                    classic = true,
                    onSelectTheme = {},
                    onToggleDynamic = {},
                    onSelectPalette = {},
                    onSelectStyle = {},
                    onToggleAmoled = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.settings_theme_system)).assertIsSelectable().assertIsSelected()
        composeRule.onNodeWithText(string(R.string.settings_theme_light)).assertIsSelectable().assertIsNotSelected()
        composeRule.onNodeWithText(string(R.string.settings_theme_dark)).assertIsSelectable().assertIsNotSelected()
    }
}
