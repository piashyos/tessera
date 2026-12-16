package app.tessera.domain.model

data class AppRelease(
    val version: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
    val notes: String,
)

enum class UpdateFailure { Network, Space, Corrupt }

sealed interface AppUpdateState {
    data object None : AppUpdateState

    data class Available(val release: AppRelease) : AppUpdateState

    data class Downloading(
        val release: AppRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val verifying: Boolean,
    ) : AppUpdateState

    data class Ready(val release: AppRelease, val apkPath: String) : AppUpdateState

    data class Failed(val release: AppRelease, val reason: UpdateFailure) : AppUpdateState

    data class SignatureMismatch(val release: AppRelease) : AppUpdateState
}

fun AppUpdateState.releaseOrNull(): AppRelease? =
    when (this) {
        AppUpdateState.None -> null
        is AppUpdateState.Available -> release
        is AppUpdateState.Downloading -> release
        is AppUpdateState.Ready -> release
        is AppUpdateState.Failed -> release
        is AppUpdateState.SignatureMismatch -> release
    }

data class ReleaseAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val digest: String?,
)

data class ReleaseCandidate(
    val tag: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val notes: String,
    val assets: List<ReleaseAsset>,
)

data class ArchiveInfo(
    val packageName: String,
    val signers: Set<String>?,
)

sealed interface FileVerdict {
    data object Install : FileVerdict

    data object Corrupt : FileVerdict

    data object DifferentKey : FileVerdict
}
