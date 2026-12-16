package app.tessera.ui.update

import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure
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
class AppUpdatePhasesScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun capture(
        name: String,
        state: AppUpdateState,
        darkTheme: Boolean,
        canInstall: Boolean = true,
        classic: Boolean = false,
    ) {
        rule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = classic) {
                AppUpdateSheet(
                    state = state,
                    installedVersion = "0.17.1",
                    onDismiss = {},
                    onDownload = {},
                    canInstall = canInstall,
                )
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("ui/update/$name.png")
    }

    private fun ready() = AppUpdateState.Ready(testRelease(), "/x/tessera.apk")

    @Test fun downloadingLight() = capture("update_sheet_downloading_light", downloading(percent = 42), darkTheme = false)

    @Test fun downloadingDark() = capture("update_sheet_downloading_dark", downloading(percent = 42), darkTheme = true)

    @Test
    fun networkErrorLight() =
        capture("update_sheet_error_light", AppUpdateState.Failed(testRelease(), UpdateFailure.Network), darkTheme = false)

    @Test fun installLight() = capture("update_sheet_install_light", ready(), darkTheme = false)

    @Test fun permissionLight() = capture("update_sheet_permission_light", ready(), darkTheme = false, canInstall = false)

    @Test
    fun otherKeyLight() =
        capture("update_sheet_key_light", AppUpdateState.SignatureMismatch(testRelease()), darkTheme = false)

    @Test
    fun otherKeyDark() =
        capture("update_sheet_key_dark", AppUpdateState.SignatureMismatch(testRelease()), darkTheme = true)

    @Test fun permissionDark() = capture("update_sheet_permission_dark", ready(), darkTheme = true, canInstall = false)

    @Test
    fun classicPermissionLight() =
        capture("classic_update_sheet_permission_light", ready(), darkTheme = false, canInstall = false, classic = true)

    @Test
    fun classicPermissionDark() =
        capture("classic_update_sheet_permission_dark", ready(), darkTheme = true, canInstall = false, classic = true)

    @Test
    fun networkErrorDark() =
        capture("update_sheet_error_dark", AppUpdateState.Failed(testRelease(), UpdateFailure.Network), darkTheme = true)

    @Test
    fun classicNetworkErrorLight() =
        capture(
            "classic_update_sheet_error_light",
            AppUpdateState.Failed(testRelease(), UpdateFailure.Network),
            darkTheme = false,
            classic = true,
        )

    @Test
    fun classicNetworkErrorDark() =
        capture(
            "classic_update_sheet_error_dark",
            AppUpdateState.Failed(testRelease(), UpdateFailure.Network),
            darkTheme = true,
            classic = true,
        )

    @Test
    fun classicOtherKeyLight() =
        capture("classic_update_sheet_key_light", AppUpdateState.SignatureMismatch(testRelease()), darkTheme = false, classic = true)

    @Test
    fun classicOtherKeyDark() =
        capture("classic_update_sheet_key_dark", AppUpdateState.SignatureMismatch(testRelease()), darkTheme = true, classic = true)
}
