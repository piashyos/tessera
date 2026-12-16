package app.tessera.ui.update

import android.content.Intent
import android.os.SystemClock
import app.tessera.R
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@HiltAndroidTest
class AppUpdateDeviceTest : AppUpdateAppTest() {

    @Test
    fun coldStartFindsTheReleaseBeforeSettings() {
        requireFreshState()
        val apk = FakeGitHub.serveOwnApk(ctx)
        d.launch()
        awaitCheck()
        assertEquals("R1: one request on the cold start", 1, FakeGitHub.latestRequests.get())
        d.await("R1: the answer time is saved", 10_000) { runBlocking { store.lastAnswerAt() } }

        openDrawer()
        val item = d.await("R1: «${s(R.string.update_available)}» in the drawer") { drawerUpdateItem() }
        val pill = d.await("R1: the version pill in the drawer") { d.byTag(AppUpdateTags.Pill).firstOrNull { d.onScreen(it) } }
        val settingsItem = d.texts(s(R.string.settings_title)).first { d.onScreen(it) }
        d.log("drawer: item ${item.bounds}, pill «${pill.text}» ${pill.bounds}, settings ${settingsItem.bounds}")
        assertEquals("R1: the pill shows the release", FakeGitHub.Version, pill.text)
        assertTrue("R12: the update item stands above «${s(R.string.settings_title)}»", item.bounds.bottom <= settingsItem.bounds.top)
        shot("r1-drawer")

        d.tap(settingsItem)
        settingsWithTheUpdateRow()
        d.await("R7: the update row in settings") { rowText(availableSubtitle(apk)) }
        d.settle(4_000)
        assertEquals("R1: entering settings right after the cold start sends no request (15 min)", 1, FakeGitHub.latestRequests.get())
        assertEquals("no APK request without a tap", 0, FakeGitHub.assetRequests.get())
        shot("r1-settings")
    }

    @Test
    fun enteringSettingsAsksAgainAfterAColdStartWithoutAnAnswer() {
        requireFreshState()
        FakeGitHub.dropNextLatestRequests(1)
        d.launch()
        awaitCheck()
        d.settle(1_500)
        assertEquals("R1: one request on the cold start", 1, FakeGitHub.latestRequests.get())
        assertNull("R1: an attempt without an answer saves no answer time", runBlocking { store.lastAnswerAt() })
        assertNull("R1: an attempt without an answer saves no release", runBlocking { store.release() })
        val apk = FakeGitHub.serveOwnApk(ctx)

        openDrawer()
        d.settle(1_000)
        assertEquals("R1: no new request before entering settings", 1, FakeGitHub.latestRequests.get())
        assertNull("R1: no release yet, so no «${s(R.string.update_available)}» in the drawer", drawerUpdateItem())
        d.tap(d.texts(s(R.string.settings_title)).first { d.onScreen(it) })

        d.awaitTrue("R1: entering settings sends a releases/latest request (OnEnter)", 15_000) { FakeGitHub.latestRequests.get() >= 2 }
        settingsWithTheUpdateRow()
        d.await("R1: the update row after entering settings") { rowText(availableSubtitle(apk)) }
        d.await("R1: the answer time is saved after entering settings", 10_000) { runBlocking { store.lastAnswerAt() } }
        d.settle(2_000)
        assertEquals("R1: exactly one request on entering settings", 2, FakeGitHub.latestRequests.get())
        assertEquals("no APK request without a tap", 0, FakeGitHub.assetRequests.get())
        shot("r1-enter-settings")
    }

    @Test
    fun downloadShowsGrowingProgressThenOpensTheInstaller() {
        requireFreshState()
        requireInstallAllowed()
        val apk = FakeGitHub.serveOwnApk(ctx)
        d.launch()
        openSheetFromDrawer()
        assertTrue("R14: the sheet's title", d.texts(ctx.getString(R.string.update_sheet_title, FakeGitHub.Version)).isNotEmpty())

        d.watchingInstallerStarts { starts ->
            tapNow(AppUpdateTags.Download)
            val texts = LinkedHashSet<String>()
            val fractions = mutableListOf<Float>()
            val until = SystemClock.uptimeMillis() + FakeGitHub.downloadMs + 60_000
            while (starts.intents.isEmpty() && SystemClock.uptimeMillis() < until) {
                d.byTag(AppUpdateTags.ProgressText).firstOrNull()?.text?.let(texts::add)
                d.progressFraction()?.let(fractions::add)
                Thread.sleep(250)
            }
            d.log("R18: progress texts $texts")
            d.log("R18: ${fractions.size} bar samples, ${fractions.take(3)} … ${fractions.takeLast(3)}")
            assertTrue("R18: the progress text changed at least twice: $texts", texts.size >= 3)
            assertTrue("R18: the bar grew: ${fractions.take(3)} … ${fractions.takeLast(3)}", fractions.size >= 3 && fractions.last() > fractions.first())
            val backwards = fractions.zipWithNext().filter { (a, b) -> b < a - 0.02f }
            assertTrue("R18: the bar never went back: $backwards", backwards.isEmpty())

            val intent = d.await("R22: Tessera starts the installer by itself", 5_000) { starts.intents.firstOrNull() }
            d.await("R22: the system installer's window", 20_000) { if (d.installerShown()) Unit else null }
            d.shell("screencap -p $UpdateShotDir/r22-installer.png")
            d.settle(2_000)
            assertEquals("R22: one installer start", 1, starts.intents.size)
            assertEquals("R22: a content URI of the FileProvider", "${ctx.packageName}.fileprovider", intent.data?.authority)
            assertTrue("R22: read access granted", (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        }
        assertEquals("R19: one download", 1, FakeGitHub.assetRequests.get())
        assertTrue("D5: the checked APK is in files/updates", downloadedApk.isFile && downloadedApk.length() == apk.length())
        assertFalse("D5: no .part left", partFile.exists())
    }

    @Test
    fun foreignKeyShowsTheKeyTextWithoutInstaller() {
        requireFreshState()
        requireInstallAllowed()
        FakeGitHub.serve(foreignApk(ctx), downloadMs = 8_000)
        d.launch()
        openSheetFromDrawer()

        d.watchingInstallerStarts { starts ->
            tapNow(AppUpdateTags.Download)
            d.await("R25: the key text in the sheet", FakeGitHub.downloadMs + 60_000) { message(R.string.update_error_signature) }
            d.settle(3_000)
            shot("r25-key")
            assertTrue("R25: no installer start: ${starts.intents}", starts.intents.isEmpty())
            assertFalse("R25: no installer window", d.installerShown())
        }
        val buttons = listOf(AppUpdateTags.Download, AppUpdateTags.Install, AppUpdateTags.Allow, AppUpdateTags.Retry, AppUpdateTags.Cancel)
            .filter { d.byTag(it).isNotEmpty() }
        assertTrue("R25: no buttons in the sheet: $buttons", buttons.isEmpty())
        assertTrue("R25/R34: the file is deleted: ${updatesDir.list()?.toList()}", updatesDir.list().isNullOrEmpty())

        closeSheet()
        openSettingsAtTheUpdateRow()
        val row = d.await("R27: «${s(R.string.update_row_signature)}» in settings") { rowText(s(R.string.update_row_signature)) }
        shot("r27-settings")
        d.tap(row)
        d.await("R27: the reopened sheet shows the key text", 3_000) { message(R.string.update_error_signature) }
        assertTrue("R27: no download button", d.byTag(AppUpdateTags.Download).isEmpty())
        assertEquals("R27: no second download", 1, FakeGitHub.assetRequests.get())
    }

    @Test
    fun downloadWithTheSheetClosedEndsReady() {
        requireFreshState()
        val apk = FakeGitHub.serveOwnApk(ctx)
        d.launch()
        openSheetFromDrawer()

        d.watchingInstallerStarts { starts ->
            tapNow(AppUpdateTags.Download)
            d.await("the progress in the sheet") { d.byTag(AppUpdateTags.ProgressText).firstOrNull() }
            val servedAtClose = closeSheetNow()
            assertTrue(
                "§4: the sheet closed before the download ended ($servedAtClose of ${apk.length()})",
                servedAtClose < apk.length(),
            )
            openSettingsAtTheUpdateRow()
            d.await("R10: «${s(R.string.update_row_ready)}» in settings", FakeGitHub.downloadMs + 60_000) { rowText(s(R.string.update_row_ready)) }
            d.settle(3_000)
            shot("ready-settings")
            assertTrue("R23: no installer start with the sheet closed: ${starts.intents}", starts.intents.isEmpty())
            assertFalse("R23: no installer window", d.installerShown())
        }
        assertEquals("one download", 1, FakeGitHub.assetRequests.get())
        assertTrue("R28: the checked APK is in files/updates", downloadedApk.isFile && downloadedApk.length() == apk.length())
        d.log("$ReadyMarker ${downloadedApk.path} ${downloadedApk.length()}")
    }

    @Test
    fun processKilledMidDownload() {
        requireFreshState()
        val apk = FakeGitHub.serveOwnApk(ctx, downloadMs = 90_000)
        d.launch()
        openSheetFromDrawer()
        tapNow(AppUpdateTags.Download)
        d.await("a third of the APK in the .part file", 60_000) { partFile.takeIf { it.length() >= apk.length() / 3 } }
        assertFalse("mid-download: no finished APK yet", downloadedApk.exists())
        shotNow("r33-before-kill")
        d.log("$KillMarker ${partFile.path} ${partFile.length()} of ${apk.length()}")
        d.shell("am force-stop ${ctx.packageName}")
        Thread.sleep(15_000)
        fail("am force-stop ${ctx.packageName} did not end the process")
    }
}
