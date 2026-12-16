package app.tessera.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import app.tessera.domain.model.ArchiveInfo
import java.security.MessageDigest

interface AppPackageInfo {
    fun installedVersionName(): String?

    fun installedSigners(): Set<String>?

    fun archive(path: String): ArchiveInfo?
}

class AndroidAppPackageInfo(private val context: Context) : AppPackageInfo {
    private val signatureFlag: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    override fun installedVersionName(): String? =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()

    override fun installedSigners(): Set<String>? =
        runCatching { signersOf(context.packageManager.getPackageInfo(context.packageName, signatureFlag)) }.getOrNull()

    override fun archive(path: String): ArchiveInfo? =
        runCatching {
            context.packageManager.getPackageArchiveInfo(path, signatureFlag)?.let { info ->
                ArchiveInfo(packageName = info.packageName, signers = signersOf(info))
            }
        }.getOrNull()

    private fun signersOf(info: PackageInfo): Set<String>? {
        val raw =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners
            } else {
                info.signatures
            }
        val hashes = raw?.map { sha256Hex(it.toByteArray()) }?.toSet()
        return hashes?.takeIf { it.isNotEmpty() }
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
