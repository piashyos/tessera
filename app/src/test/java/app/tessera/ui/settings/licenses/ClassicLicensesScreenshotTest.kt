package app.tessera.ui.settings.licenses

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicLicensesScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val sample = listOf(
        LicenseEntry("Activity Compose", "Apache License"),
        LicenseEntry("Coil", "Apache License"),
        LicenseEntry("Dagger", "Apache License"),
    )

    private fun capture(name: String, darkTheme: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) { LicensesScreen(licenses = sample) }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/settings/$name.png")
    }

    @Test fun listLight() = capture("classic_licenses_list_light", false)

    @Test fun listDark() = capture("classic_licenses_list_dark", true)
}
