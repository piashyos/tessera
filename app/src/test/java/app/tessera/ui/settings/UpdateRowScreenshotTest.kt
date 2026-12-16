package app.tessera.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.available
import app.tessera.ui.update.downloading
import app.tessera.ui.update.testRelease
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
class UpdateRowScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(
        name: String,
        darkTheme: Boolean,
        classic: Boolean = false,
        update: AppUpdateState = available(),
        fontScale: Float? = null,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(
                LocalDensity provides provided,
                LocalAppUpdate provides AppUpdateUi(update) {},
            ) {
                TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = classic) {
                    Surface(Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
                }
            }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("ui/update/$name.png")
    }

    @Test fun rowLight() = capture("update_row_light", darkTheme = false)

    @Test fun rowDark() = capture("update_row_dark", darkTheme = true)

    @Test fun classicRowLight() = capture("classic_update_row_light", darkTheme = false, classic = true)

    @Test fun classicRowDark() = capture("classic_update_row_dark", darkTheme = true, classic = true)

    @Test fun rowDownloadingLight() = capture("update_row_downloading_light", darkTheme = false, update = downloading(42))

    @Test fun rowDownloadingDark() = capture("update_row_downloading_dark", darkTheme = true, update = downloading(42))

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun rowLargeFontLight() = capture("update_row_font13_light", darkTheme = false, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun classicRowLargeFontLight() =
        capture("classic_update_row_font13_light", darkTheme = false, classic = true, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun rowSignatureMismatchLargeFontLight() =
        capture(
            "update_row_key_font13_w360_light",
            darkTheme = false,
            update = AppUpdateState.SignatureMismatch(testRelease()),
            fontScale = 1.3f,
        )

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun rowSignatureMismatchLargeFontRuLight() =
        capture(
            "update_row_key_font13_ru_w360_light",
            darkTheme = false,
            update = AppUpdateState.SignatureMismatch(testRelease()),
            fontScale = 1.3f,
        )

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun rowVerifyingLargeFontLight() =
        capture(
            "update_row_verifying_font13_w360_light",
            darkTheme = false,
            update = downloading(100, verifying = true),
            fontScale = 1.3f,
        )

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun rowVerifyingLargeFontRuLight() =
        capture(
            "update_row_verifying_font13_ru_w360_light",
            darkTheme = false,
            update = downloading(100, verifying = true),
            fontScale = 1.3f,
        )
}
