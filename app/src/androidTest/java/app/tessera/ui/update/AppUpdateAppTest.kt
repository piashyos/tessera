package app.tessera.ui.update

import android.os.SystemClock
import android.text.format.Formatter
import android.view.MotionEvent
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.data.update.AppUpdateStore
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.reveal
import app.tessera.ui.sleepUntil
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before

abstract class AppUpdateAppTest : AppearanceAppTest() {
    @Inject lateinit var store: AppUpdateStore

    protected val updatesDir get() = File(ctx.filesDir, "updates")
    protected val downloadedApk get() = File(updatesDir, "tessera-${FakeGitHub.Version}.apk")
    protected val partFile get() = File(updatesDir, "tessera-${FakeGitHub.Version}.apk.part")

    @Before
    fun hostDrivenOnly() {
        requireHostDrivenRun()
        d.shell("mkdir -p $UpdateShotDir")
    }

    @After
    fun resetFixture() {
        FakeGitHub.reset()
        File(ctx.filesDir, "qa-fixture").deleteRecursively()
    }

    protected fun requireFreshState() = runBlocking {
        assertNull("adb shell pm clear app.tessera first: a saved answer time blocks the check for 15 min", store.lastAnswerAt())
        assertNull("adb shell pm clear app.tessera first: a release is already saved", store.release())
        assertTrue("adb shell pm clear app.tessera first: files/updates is not empty", updatesDir.list().isNullOrEmpty())
    }

    protected fun requireInstallAllowed() {
        assertTrue(
            "adb shell appops set app.tessera REQUEST_INSTALL_PACKAGES allow first, else the run goes the R29 way",
            ctx.packageManager.canRequestPackageInstalls(),
        )
    }

    protected fun awaitCheck() {
        d.awaitTrue("R1: a releases/latest request after the cold start", 20_000) { FakeGitHub.latestRequests.get() >= 1 }
    }

    internal fun drawerUpdateItem(): UiNode? =
        d.texts(s(R.string.update_available)).firstOrNull { d.onScreen(it) && AppUpdateTags.Row !in it.tags }

    protected fun openSheetFromDrawer() {
        openDrawer()
        d.tap(d.await("«${s(R.string.update_available)}» in the drawer") { drawerUpdateItem() })
        awaitSheet()
    }

    protected fun awaitSheet() {
        d.await("the update sheet") { d.byTag(AppUpdateTags.Sheet).firstOrNull() }
        d.settle(800)
    }

    protected fun closeSheet() {
        d.back()
        d.awaitTrue("the sheet closed") { d.byTag(AppUpdateTags.Sheet).isEmpty() }
    }

    protected fun settingsWithTheUpdateRow() {
        d.await("the settings", 15_000) { d.byTag(UiTestTags.SettingsRoot).firstOrNull() }
        d.settle(800)
        d.reveal(s(R.string.update_available))
        d.settle(400)
    }

    protected fun openSettingsAtTheUpdateRow() {
        openSettings()
        settingsWithTheUpdateRow()
    }

    internal fun rowText(text: String): UiNode? =
        d.nodes().firstOrNull { AppUpdateTags.Row in it.tags && it.text == text && d.onScreen(it) }

    internal fun updateRow(): UiNode =
        d.await("the update row") { d.byTag(AppUpdateTags.Row).firstOrNull { d.onScreen(it) } }

    internal fun message(res: Int): UiNode? = d.byTag(AppUpdateTags.Message).firstOrNull { it.text == s(res) }

    internal fun tapNow(tag: String) {
        val node = d.await("«$tag»") { d.byTag(tag).firstOrNull { d.onScreen(it) } }
        val down = SystemClock.uptimeMillis()
        d.inject(down, MotionEvent.ACTION_DOWN, node.bounds.centerX(), node.bounds.centerY())
        sleepUntil(down + 60)
        d.lift(down, node.bounds.centerX(), node.bounds.centerY())
    }

    protected fun closeSheetNow(): Long {
        d.shell("input keyevent KEYCODE_BACK")
        d.await("the sheet closed") { if (d.byTag(AppUpdateTags.Sheet).isEmpty()) Unit else null }
        return FakeGitHub.servedBytes.get()
    }

    protected fun shotNow(name: String) {
        d.shell("screencap -p $UpdateShotDir/$name.png")
        d.log("shot $name")
    }

    internal fun tapTag(tag: String) = d.tap(d.await("«$tag»") { d.byTag(tag).firstOrNull { d.onScreen(it) } })

    protected fun availableSubtitle(apk: File): String =
        ctx.getString(R.string.update_row_subtitle, FakeGitHub.Version, Formatter.formatShortFileSize(ctx, apk.length()))

    protected fun shot(name: String) {
        d.settle(600)
        d.shell("screencap -p $UpdateShotDir/$name.png")
        d.log("shot $name")
    }
}
