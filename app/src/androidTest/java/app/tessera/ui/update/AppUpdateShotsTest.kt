package app.tessera.ui.update

import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.UiTestTags
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class AppUpdateShotsTest : AppUpdateAppTest() {
    private val args = InstrumentationRegistry.getArguments()
    private val mode = if (args.getString("mode") == "dark") ThemeMode.DARK else ThemeMode.LIGHT
    private val classic = args.getString("classic") == "on"
    private val prefix = args.getString("prefix") ?: "${mode.name.lowercase()}-${if (classic) "classic" else "default"}"

    @Before
    fun skin() {
        theme(mode)
        runBlocking { prefs.setClassicMaterial(classic) }
    }

    @After
    fun plainSkin() {
        runBlocking { prefs.setClassicMaterial(false) }
    }

    @Test
    fun availableDownloadingReadyPermissionInstall() {
        requireFreshState()
        FakeGitHub.serveOwnApk(ctx, downloadMs = 40_000)
        d.launch()
        awaitCheck()
        openDrawer()
        d.await("the update item") { drawerUpdateItem() }
        snap("drawer")
        d.tap(d.texts(s(R.string.settings_title)).first { d.onScreen(it) })
        settingsWithTheUpdateRow()
        snap("settings-available")

        d.tap(updateRow())
        awaitSheet()
        snap("sheet-available")
        tapNow(AppUpdateTags.Download)
        d.await("a third downloaded", 30_000) { if ((d.progressFraction() ?: 0f) >= 0.33f) Unit else null }
        Thread.sleep(500)
        shotNow("$prefix-sheet-downloading")
        closeSheetNow()
        d.await("the row while downloading") { d.byTag(AppUpdateTags.Row).firstOrNull { d.onScreen(it) } }
        Thread.sleep(800)
        shotNow("$prefix-settings-downloading")
        d.await("«${s(R.string.update_row_ready)}»", FakeGitHub.downloadMs + 60_000) { rowText(s(R.string.update_row_ready)) }
        snap("settings-ready")

        d.shell("appops set ${ctx.packageName} REQUEST_INSTALL_PACKAGES deny")
        resumeAgain()
        d.tap(updateRow())
        awaitSheet()
        d.await("the permission phase") { d.byTag(AppUpdateTags.Allow).firstOrNull() }
        snap("sheet-permission")

        d.shell("appops set ${ctx.packageName} REQUEST_INSTALL_PACKAGES allow")
        resumeAgain()
        d.await("the install phase") { d.byTag(AppUpdateTags.Install).firstOrNull() }
        snap("sheet-install")
    }

    @Test
    fun networkError() {
        requireFreshState()
        FakeGitHub.serveOwnApk(ctx, downloadMs = 10_000)
        FakeGitHub.breakAtFraction = 0.4f
        d.launch()
        openSheetFromDrawer()
        tapNow(AppUpdateTags.Download)
        d.await("the network error", 40_000) { message(R.string.update_error_network) }
        snap("sheet-network-error")
        closeSheet()
        openSettingsAtTheUpdateRow()
        d.await("«${s(R.string.update_row_failed)}»") { rowText(s(R.string.update_row_failed)) }
        snap("settings-failed")
    }

    @Test
    fun differentKey() {
        requireFreshState()
        FakeGitHub.serve(foreignApk(ctx), downloadMs = 5_000)
        d.launch()
        openSheetFromDrawer()
        tapNow(AppUpdateTags.Download)
        d.await("the key text", 40_000) { message(R.string.update_error_signature) }
        snap("sheet-key")
        closeSheet()
        openSettingsAtTheUpdateRow()
        d.await("«${s(R.string.update_row_signature)}»") { rowText(s(R.string.update_row_signature)) }
        snap("settings-key")
    }

    private fun snap(name: String) = shot("$prefix-$name")

    private fun resumeAgain() {
        d.shell("am start -W -a android.settings.SETTINGS")
        d.awaitTrue("Tessera in the background", 10_000) { d.activity() == null }
        d.back()
        val back = runCatching { d.await("Tessera resumed after Back", 5_000) { d.activity() } }
        if (back.isFailure) d.shell("am start -W -n ${ctx.packageName}/app.tessera.MainActivity -f 0x10020000")
        d.await("Tessera resumed", 15_000) { d.activity() }
        d.await("the settings under the sheet", 15_000) { d.byTag(UiTestTags.SettingsRoot).firstOrNull() }
        d.settle(800)
    }
}
