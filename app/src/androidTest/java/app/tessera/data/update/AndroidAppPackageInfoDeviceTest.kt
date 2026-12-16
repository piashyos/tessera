package app.tessera.data.update

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.BuildConfig
import app.tessera.domain.model.ArchiveInfo
import app.tessera.domain.model.FileVerdict
import app.tessera.domain.model.UPDATE_PACKAGE_NAME
import app.tessera.domain.model.decideFileVerdict
import app.tessera.ui.update.foreignApk
import app.tessera.ui.update.requireHostDrivenRun
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidAppPackageInfoDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageInfo = AndroidAppPackageInfo(context)
    private val dir = File(context.filesDir, "qa-package-info")
    private val api = "API ${Build.VERSION.SDK_INT}"

    @Before
    fun freshDir() {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun removeCopies() {
        dir.deleteRecursively()
        File(context.filesDir, "qa-fixture").deleteRecursively()
    }

    @Test
    fun installedVersionIsTheBuildsVersionName() {
        val version = packageInfo.installedVersionName()
        Log.i(TAG, "$api installedVersionName = $version")
        assertEquals("$api: installedVersionName()", BuildConfig.VERSION_NAME, version)
    }

    @Test
    fun installedSignersAreRead() {
        val signers = packageInfo.installedSigners()
        Log.i(TAG, "$api installedSigners = $signers")
        assertNotNull("$api: installedSigners() is null, so R25 «другой ключ» can never fire", signers)
        assertTrue("$api: installedSigners() is empty", signers!!.isNotEmpty())
    }

    @Test
    fun ownApkReadsAsThisPackageWithTheInstalledSigners() = assertSameKey(ownCopy("tessera-own.apk"))

    @Test
    fun ownApkNamedAsThePartFileReadsTheSame() = assertSameKey(ownCopy("tessera-99.0.0.apk.part"))

    @Test
    fun foreignReleaseApkReadsWithOtherSigners() {
        requireHostDrivenRun()
        assertOtherKey(foreignApk(context))
    }

    @Test
    fun foreignReleaseApkNamedAsThePartFileReadsWithOtherSigners() {
        requireHostDrivenRun()
        assertOtherKey(foreignApk(context, "tessera-99.0.0.apk.part"))
    }

    private fun ownCopy(name: String): File {
        val installed = File(context.applicationInfo.sourceDir)
        Log.i(TAG, "$api own APK ${installed.path}, ${installed.length()} bytes, splits ${context.applicationInfo.splitSourceDirs?.toList()}")
        return installed.copyTo(File(dir, name), overwrite = true)
    }

    private fun assertSameKey(apk: File) {
        val installed = packageInfo.installedSigners()
        val archive = packageInfo.archive(apk.path)
        Log.i(TAG, "$api archive(${apk.name}) = $archive; installed $installed")
        assertNotNull("$api: archive(${apk.name}) is null, so the repository calls the own APK corrupt (R26)", archive)
        assertEquals("$api: package of ${apk.name}", UPDATE_PACKAGE_NAME, archive!!.packageName)
        assertNotNull("$api: signers of ${apk.name} are null: R25 would let any key through to the installer", archive.signers)
        assertEquals("$api: signers of ${apk.name} = installed signers", installed, archive.signers)
        assertEquals("$api: verdict for ${apk.name}", FileVerdict.Install, verdict(apk, archive, installed))
    }

    private fun assertOtherKey(apk: File) {
        val installed = packageInfo.installedSigners()
        val archive = packageInfo.archive(apk.path)
        Log.i(TAG, "$api archive(${apk.name}) = $archive; installed $installed")
        assertNotNull("$api: archive(${apk.name}) of the release APK is null: the repository would call it corrupt, not «другой ключ»", archive)
        assertEquals("$api: package of ${apk.name}", UPDATE_PACKAGE_NAME, archive!!.packageName)
        assertNotNull("$api: signers of the release APK are null: R25 «другой ключ» does not fire, the installer opens", archive.signers)
        assertNotNull("$api: installed signers are null: R25 «другой ключ» does not fire", installed)
        assertFalse("$api: the release key is also the installed key", archive.signers!!.any { it in installed!! })
        assertEquals("$api: verdict for ${apk.name}", FileVerdict.DifferentKey, verdict(apk, archive, installed))
    }

    private fun verdict(apk: File, archive: ArchiveInfo, installed: Set<String>?): FileVerdict =
        decideFileVerdict(
            expectedSizeBytes = apk.length(),
            actualSizeBytes = apk.length(),
            expectedSha256 = null,
            actualSha256 = null,
            archive = archive,
            installedSigners = installed,
        )

    private companion object {
        const val TAG = "AppUpdateQa"
    }
}
