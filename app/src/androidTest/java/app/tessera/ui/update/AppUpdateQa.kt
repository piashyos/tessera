package app.tessera.ui.update

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.ui.notes.AppearanceDevice
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assume.assumeTrue

internal const val UpdateShotDir = "/data/local/tmp/app-updates-qa"
internal const val ForeignApkOnDevice = "/data/local/tmp/tessera-0.17.1.apk"
internal const val ForeignApkSize = 25_104_869L
internal const val UpdateQaTag = "AppUpdateQa"
internal const val ReadyMarker = "QA-APP-UPDATES-READY"
internal const val KillMarker = "QA-APP-UPDATES-KILL"
internal val InstallerPackages = setOf("com.google.android.packageinstaller", "com.android.packageinstaller")

internal fun requireHostDrivenRun() {
    assumeTrue(
        "host-driven app-updates scenario: run it with -e appUpdates device after the host steps of run-device.sh",
        InstrumentationRegistry.getArguments().getString("appUpdates") == "device",
    )
}

internal fun copyFromDevice(context: Context, devicePath: String, name: String): File {
    val dir = File(context.filesDir, "qa-fixture").apply { mkdirs() }
    val target = File(dir, name)
    val pipe = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat $devicePath")
    ParcelFileDescriptor.AutoCloseInputStream(pipe).use { input -> target.outputStream().use { input.copyTo(it) } }
    return target
}

internal fun foreignApk(context: Context, name: String = "tessera-0.17.1.apk"): File {
    val file = copyFromDevice(context, ForeignApkOnDevice, name)
    check(file.length() == ForeignApkSize) {
        "$ForeignApkOnDevice: ${file.length()} bytes, expected $ForeignApkSize. " +
            "adb push tessera-0.17.1.apk from gh release v0.17.1 to $ForeignApkOnDevice first"
    }
    return file
}

internal class InstallerStarts : Instrumentation.ActivityMonitor() {
    val intents = CopyOnWriteArrayList<Intent>()

    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
        if (intent.action == Intent.ACTION_VIEW && intent.type == ApkMimeType) intents += Intent(intent)
        return null
    }
}

internal inline fun <T> AppearanceDevice.watchingInstallerStarts(block: (InstallerStarts) -> T): T {
    val monitor = InstallerStarts()
    instrumentation.addMonitor(monitor)
    try {
        return block(monitor)
    } finally {
        instrumentation.removeMonitor(monitor)
    }
}

internal fun AppearanceDevice.focusedWindow(): String =
    shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus" in it }?.trim().orEmpty()

internal fun AppearanceDevice.windowPackages(): List<String> =
    ua.windows.mapNotNull { it.root?.packageName?.toString() }

internal fun AppearanceDevice.installerShown(): Boolean {
    val focus = focusedWindow()
    val packages = windowPackages()
    log("installer probe: focus [$focus], windows $packages")
    return InstallerPackages.any { it in focus } || packages.any { it in InstallerPackages }
}

internal fun AppearanceDevice.progressFraction(): Float? = ui {
    var found: Float? = null
    fun walk(node: SemanticsNode, insideBar: Boolean) {
        val bar = insideBar || node.config.getOrNull(SemanticsProperties.TestTag) == AppUpdateTags.Progress
        if (bar && found == null) found = node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current
        node.children.forEach { walk(it, bar) }
    }
    composeRoots().forEach { walk(it.semanticsOwner.unmergedRootSemanticsNode, false) }
    found
}

private fun composeRoots(): List<ViewRootForTest> {
    val roots = mutableListOf<ViewRootForTest>()
    fun collect(view: View) {
        if (view is ViewRootForTest) roots += view else if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i))
    }
    WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.isShown }.forEach(::collect)
    return roots
}
