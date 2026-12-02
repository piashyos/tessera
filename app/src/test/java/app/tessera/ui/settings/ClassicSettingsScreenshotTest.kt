package app.tessera.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.sync.SyncIndicator
import app.tessera.ui.settings.components.ThemePickerSheet
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicSettingsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) { content() }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/settings/$name.png")
    }

    private fun signedIn() =
        SettingsState(
            isSignedIn = true,
            displayName = "Ada Lovelace",
            email = "ada@example.com",
            themeMode = ThemeMode.AUTO,
            syncStatus = SyncIndicator.Ok(),
            trashCount = 3,
        )

    @Test fun signedInLight() = capture("classic_settings_signed_in_light", false) { SettingsScreen(state = signedIn()) }

    @Test fun signedInDark() = capture("classic_settings_signed_in_dark", true) { SettingsScreen(state = signedIn()) }

    @Test fun signedOutLight() = capture("classic_settings_signed_out_light", false) {
        SettingsScreen(state = SettingsState(isSignedIn = false))
    }

    @Test fun signedOutDark() = capture("classic_settings_signed_out_dark", true) {
        SettingsScreen(state = SettingsState(isSignedIn = false))
    }

    @Test fun appearanceLight() = capture("classic_appearance_light", false) {
        AppearanceScreen(state = SettingsState(classicMaterial = true))
    }

    @Test fun appearanceDark() = capture("classic_appearance_dark", true) {
        AppearanceScreen(state = SettingsState(classicMaterial = true))
    }

    @Test fun themeSheetLight() = captureSheet("classic_theme_sheet_light", false)

    @Test fun themeSheetDark() = captureSheet("classic_theme_sheet_dark", true)

    private fun captureSheet(name: String, darkTheme: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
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
        composeRule.waitForIdle()
        captureScreenRoboImage("ui/settings/$name.png")
    }
}
