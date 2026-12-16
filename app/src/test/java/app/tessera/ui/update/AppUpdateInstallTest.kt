package app.tessera.ui.update

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.ui.settings.components.UpdateRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppUpdateInstallTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repository = FakeAppUpdateRepository(available())
    private lateinit var viewModel: AppUpdateViewModel
    private lateinit var apk: String

    @Before
    fun setUp() {
        resetFileProviderCache()
        val file = File(rule.activity.applicationContext.filesDir, "updates/tessera-0.18.0.apk")
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(8))
        apk = file.absolutePath
        permission(true)
        viewModel = AppUpdateViewModel(repository)
        rule.setContent { Host() }
        rule.waitForIdle()
        drain()
    }

    @Composable
    private fun Host() {
        TesseraTheme(darkTheme = false, dynamicColor = false) {
            ProvideAppUpdate(viewModel, installedVersion = "0.17.1") {
                Surface(Modifier.fillMaxSize()) { UpdateRow(LocalAppUpdate.current) }
            }
        }
    }

    private fun installerIntent(): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(
                FileProvider.getUriForFile(rule.activity, "${rule.activity.packageName}.fileprovider", File(apk)),
                ApkMimeType,
            )

    private fun registerResolver(intent: Intent) {
        val info = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.packageinstaller"
                name = "app.Screen"
            }
        }
        shadowOf(rule.activity.packageManager).addResolveInfoForIntent(intent, info)
    }

    private fun strictActivities() {
        shadowOf(rule.activity.application).checkActivities(true)
    }

    private fun toast(): String? = ShadowToast.getTextOfLatestToast()

    private fun permission(granted: Boolean) {
        shadowOf(rule.activity.packageManager).setCanRequestPackageInstalls(granted)
    }

    private fun revoke() {
        permission(false)
        moveTo(Lifecycle.State.CREATED)
        moveTo(Lifecycle.State.RESUMED)
        drain()
    }

    private fun drain() {
        while (shadowOf(rule.activity).nextStartedActivity != null) Unit
    }

    private fun next(): Intent? = shadowOf(rule.activity).nextStartedActivity

    private fun ready() = AppUpdateState.Ready(testRelease(), apk)

    private fun finishDownload() {
        repository.set(downloading(percent = 100))
        rule.waitForIdle()
        repository.set(ready())
        rule.waitForIdle()
    }

    private fun moveTo(state: Lifecycle.State) {
        rule.activityRule.scenario.moveToState(state)
        rule.waitForIdle()
    }

    private fun assertInstallerIntent(intent: Intent?) {
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent!!.action)
        assertEquals(ApkMimeType, intent.type)
        assertEquals("${rule.activity.packageName}.fileprovider", intent.data?.authority)
        assertEquals("tessera-0.18.0.apk", intent.data?.lastPathSegment)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test
    fun finishingWithTheSheetOpenAndTheScreenResumedLaunchesTheInstallerOnce() {
        viewModel.openSheet()
        rule.waitForIdle()

        finishDownload()

        assertInstallerIntent(next())
        assertNull(next())
    }

    @Test
    fun finishingWithTheSheetClosedDoesNotLaunchAndTheRowSaysReady() {
        finishDownload()

        assertNull(next())
        rule.onNodeWithText("Ready to install").assertIsDisplayed()
    }

    @Test
    fun finishingInTheBackgroundDoesNotLaunchNowOrOnReturn() {
        viewModel.openSheet()
        repository.set(downloading(percent = 100))
        rule.waitForIdle()
        moveTo(Lifecycle.State.CREATED)

        repository.set(ready())
        rule.waitForIdle()
        assertNull(next())

        moveTo(Lifecycle.State.RESUMED)
        assertNull(next())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
        assertNull(next())
    }

    @Test
    fun afterTheAutoLaunchLeavingAndReturningDoesNotLaunchAgain() {
        viewModel.openSheet()
        rule.waitForIdle()
        finishDownload()
        assertInstallerIntent(next())

        moveTo(Lifecycle.State.STARTED)
        moveTo(Lifecycle.State.RESUMED)
        moveTo(Lifecycle.State.CREATED)
        moveTo(Lifecycle.State.RESUMED)

        assertNull(next())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun aReadyUpdateFoundOnOpenIsNotLaunchedByItself() {
        repository.set(ready())
        rule.waitForIdle()

        viewModel.openSheet()
        rule.waitForIdle()

        assertNull(next())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun theInstallButtonLaunchesTheInstaller() {
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()

        rule.onNodeWithTag(AppUpdateTags.Install).performClick()

        assertInstallerIntent(next())
        assertNull(next())
    }

    @Test
    fun withoutThePermissionFinishingShowsTextAndAllowAndLaunchesNothing() {
        revoke()
        viewModel.openSheet()
        rule.waitForIdle()

        finishDownload()

        assertNull(next())
        rule.onNodeWithText("To install the update, allow Tessera to install apps.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Allow).assertIsDisplayed()
        assertEquals(0, count(AppUpdateTags.Install))
    }

    @Test
    fun allowOpensTheSettingsForThisPackage() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()

        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()

        val intent = next()
        assertNotNull(intent)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent!!.action)
        assertEquals("package:${rule.activity.packageName}", intent.data.toString())
        assertNull(next())
    }

    @Test
    fun returningFromSettingsWithThePermissionLaunchesTheInstaller() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        drain()

        moveTo(Lifecycle.State.CREATED)
        permission(true)
        moveTo(Lifecycle.State.RESUMED)

        assertInstallerIntent(next())
        assertNull(next())

        moveTo(Lifecycle.State.CREATED)
        moveTo(Lifecycle.State.RESUMED)
        assertNull(next())
    }

    @Test
    fun returningFromSettingsWithoutThePermissionKeepsTheText() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        drain()

        moveTo(Lifecycle.State.CREATED)
        moveTo(Lifecycle.State.RESUMED)

        assertNull(next())
        rule.onNodeWithText("To install the update, allow Tessera to install apps.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Allow).assertIsDisplayed()
    }

    @Test
    fun grantingThePermissionWithoutAllowOnlySwapsTheButton() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()

        moveTo(Lifecycle.State.CREATED)
        permission(true)
        moveTo(Lifecycle.State.RESUMED)

        assertNull(next())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun theWaitForTheSettingsReturnSurvivesRecreatingTheActivity() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        drain()

        moveTo(Lifecycle.State.CREATED)
        permission(true)
        rule.activityRule.scenario.recreate()
        rule.runOnUiThread { rule.activity.setContent { Host() } }
        rule.waitForIdle()

        assertInstallerIntent(next())
        assertNull(next())
    }

    @Test
    fun anUpdateThatLeftReadyWhileWaitingForSettingsIsNotInstalledOnReturn() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        drain()

        moveTo(Lifecycle.State.CREATED)
        repository.set(available())
        permission(true)
        moveTo(Lifecycle.State.RESUMED)

        assertNull(next())
    }

    @Test
    fun withoutAnInstallerTheInstallButtonShowsAToastAndStays() {
        strictActivities()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()

        rule.onNodeWithTag(AppUpdateTags.Install).performClick()
        rule.waitForIdle()

        assertEquals("Couldn’t open the Android installer.", toast())
        assertNull(next())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
        rule.onNodeWithText("Ready to install").assertIsDisplayed()
        assertTrue(File(apk).exists())
    }

    @Test
    fun withoutAnInstallerAFinishedDownloadShowsAToastAndTheInstallButton() {
        strictActivities()
        viewModel.openSheet()
        rule.waitForIdle()

        finishDownload()

        assertEquals("Couldn’t open the Android installer.", toast())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
        assertTrue(File(apk).exists())
    }

    @Test
    fun withoutAnInstallerTheReturnFromSettingsShowsAToast() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        strictActivities()
        registerResolver(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${rule.activity.packageName}")))
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        drain()
        ShadowToast.reset()

        moveTo(Lifecycle.State.CREATED)
        permission(true)
        moveTo(Lifecycle.State.RESUMED)

        assertEquals("Couldn’t open the Android installer.", toast())
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun withoutASettingsScreenAllowShowsAToastAndTheReturnDoesNotInstall() {
        revoke()
        repository.set(ready())
        viewModel.openSheet()
        rule.waitForIdle()
        strictActivities()
        registerResolver(installerIntent())

        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        rule.waitForIdle()

        assertEquals("Couldn’t open settings. Allow Tessera to install unknown apps in Android settings.", toast())
        rule.onNodeWithTag(AppUpdateTags.Allow).assertIsDisplayed()
        rule.onNodeWithText("To install the update, allow Tessera to install apps.").assertIsDisplayed()

        moveTo(Lifecycle.State.CREATED)
        permission(true)
        moveTo(Lifecycle.State.RESUMED)

        assertNull(next())
    }
}
