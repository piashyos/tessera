package app.tessera.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.settings.components.HiddenSettingsSheet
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
class HiddenSettingsSheetScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, hidden: Boolean = false) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false) {
                HiddenSettingsSheet(
                    coverAttributionHidden = hidden,
                    onSetCoverAttributionHidden = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage("ui/settings/$name.png")
    }

    @Test fun hiddenSheetLight() = capture("settings_hidden_sheet_light", darkTheme = false)

    @Test fun hiddenSheetDark() = capture("settings_hidden_sheet_dark", darkTheme = true, hidden = true)
}
