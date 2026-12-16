package app.tessera.ui.update

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApkInstallerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var apk: String

    private class Throwing(base: Context, private val error: RuntimeException) : ContextWrapper(base) {
        var calls = 0

        override fun startActivity(intent: Intent) {
            calls++
            throw error
        }
    }

    @Before
    fun setUp() {
        resetFileProviderCache()
        val file = File(app.filesDir, "updates/tessera-0.18.0.apk")
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(4))
        apk = file.absolutePath
    }

    @Test
    fun aSecurityExceptionMeansNotOpenedAndDoesNotEscapeFromTheInstaller() {
        val context = Throwing(app, SecurityException("denied"))

        assertFalse(launchInstaller(context, apk))
        assertTrue(context.calls == 1)
    }

    @Test
    fun aSecurityExceptionMeansNotOpenedAndDoesNotEscapeFromThePermissionScreen() {
        assertFalse(launchInstallPermissionSettings(Throwing(app, SecurityException("denied"))))
    }

    @Test
    fun aMissingActivityMeansNotOpenedForBoth() {
        val context = Throwing(app, ActivityNotFoundException("none"))

        assertFalse(launchInstaller(context, apk))
        assertFalse(launchInstallPermissionSettings(context))
    }
}
