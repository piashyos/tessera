package app.tessera.ui.update

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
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
class AppUpdateSheetScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, classic: Boolean = false, fontScale: Float? = null) {
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(LocalDensity provides provided) {
                TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = classic) {
                    AppUpdateSheet(state = available(), installedVersion = "0.17.1", onDismiss = {}, onDownload = {})
                }
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("ui/update/$name.png")
    }

    @Test fun sheetLight() = capture("update_sheet_light", darkTheme = false)

    @Test fun sheetDark() = capture("update_sheet_dark", darkTheme = true)

    @Test fun classicSheetLight() = capture("classic_update_sheet_light", darkTheme = false, classic = true)

    @Test fun classicSheetDark() = capture("classic_update_sheet_dark", darkTheme = true, classic = true)

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun sheetLargeFontLight() = capture("update_sheet_font13_light", darkTheme = false, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun classicSheetLargeFontLight() =
        capture("classic_update_sheet_font13_light", darkTheme = false, classic = true, fontScale = 1.3f)
}
