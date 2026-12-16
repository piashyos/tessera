package app.tessera.ui.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

const val ApkMimeType = "application/vnd.android.package-archive"

fun canInstallApks(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

fun launchInstaller(context: Context, apkPath: String): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(apkPath))
    val intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, ApkMimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return start(context, intent)
}

fun launchInstallPermissionSettings(context: Context): Boolean =
    start(context, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))

private fun start(context: Context, intent: Intent): Boolean {
    if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
