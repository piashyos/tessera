package app.tessera.data.update

import android.util.Log
import app.tessera.core.util.Clock
import app.tessera.domain.model.AppRelease
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.releaseOrNull
import app.tessera.domain.model.FileVerdict
import app.tessera.domain.model.UpdateFailure
import app.tessera.domain.model.decideFileVerdict
import app.tessera.domain.model.isNewerVersion
import app.tessera.domain.model.toAppRelease
import app.tessera.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

class AppUpdateRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val store: AppUpdateStore,
    private val packageInfo: AppPackageInfo,
    private val clock: Clock,
    private val updatesDir: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + loggingHandler),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val freeSpace: (File) -> Long = { it.usableSpace },
    private val openOutput: (File) -> OutputStream = { FileOutputStream(it) },
) : AppUpdateRepository {
    private val mutableState = MutableStateFlow<AppUpdateState>(AppUpdateState.None)
    override val state: StateFlow<AppUpdateState> = mutableState.asStateFlow()

    private val gate = Any()
    private var sheetOpen = false
    private var downloadJob: Job? = null
    private val checkLock = Mutex()
    private val initJob: Job = scope.launch { initialize() }

    override suspend fun refresh() {
        initJob.join()
        if (isCheckBlocked() || !checkLock.tryLock()) return
        try {
            val last = store.lastAnswerAt()
            val elapsed = last?.let { clock.nowMs() - it }
            if (elapsed != null && elapsed in 0 until THROTTLE_MS) return
            val answer = fetchLatest() ?: return
            withContext(ioDispatcher + NonCancellable) { applyAnswer(answer) }
        } catch (e: IOException) {
            return
        } finally {
            checkLock.unlock()
        }
    }

    override fun startDownload() {
        synchronized(gate) {
            val release =
                when (val current = mutableState.value) {
                    is AppUpdateState.Available -> current.release
                    is AppUpdateState.Failed -> current.release
                    else -> return
                }
            mutableState.value = AppUpdateState.Downloading(release, 0L, release.sizeBytes, verifying = false)
            downloadJob =
                scope.launch { download(release) }.also { job ->
                    job.invokeOnCompletion { cause -> if (cause is CancellationException) abandonDownload(release) }
                }
        }
    }

    override fun cancelDownload() {
        synchronized(gate) {
            if (mutableState.value is AppUpdateState.Downloading) downloadJob?.cancel()
        }
    }

    override fun setSheetOpen(open: Boolean) {
        synchronized(gate) { sheetOpen = open }
    }

    private fun isCheckBlocked(): Boolean =
        synchronized(gate) { sheetOpen || mutableState.value is AppUpdateState.Downloading }

    private suspend fun initialize() {
        try {
            restoreState()
        } catch (e: IOException) {
            return
        }
    }

    private suspend fun restoreState() {
        val installed = packageInfo.installedVersionName()
        val stored = store.release()
        val release = stored?.takeIf { isNewerVersion(it.version, installed) }
        val mismatchVersion = store.signatureMismatchVersion()
        if (stored != null && release == null) store.saveRelease(null)
        if (mismatchVersion != null && mismatchVersion != release?.version) store.saveSignatureMismatchVersion(null)
        if (release == null) {
            withContext(ioDispatcher) { deleteDownloads(keep = null) }
            return
        }
        val restored =
            withContext(ioDispatcher) {
                if (mismatchVersion == release.version) {
                    deleteDownloads(keep = null)
                    AppUpdateState.SignatureMismatch(release)
                } else {
                    restoreDownload(release)
                }
            }
        synchronized(gate) { mutableState.value = restored }
    }

    private fun restoreDownload(release: AppRelease): AppUpdateState {
        val apk = apkFile(release)
        deleteDownloads(keep = apk)
        return if (apk.isFile && apk.length() == release.sizeBytes) {
            AppUpdateState.Ready(release, apk.path)
        } else {
            apk.delete()
            AppUpdateState.Available(release)
        }
    }

    private fun deleteDownloads(keep: File?) {
        updatesDir.listFiles().orEmpty().filter { it != keep }.forEach { it.delete() }
    }

    private fun apkFile(release: AppRelease) = File(updatesDir, "tessera-${release.version}.apk")

    private fun partFile(release: AppRelease) = File(updatesDir, "tessera-${release.version}.apk.part")

    private class LatestAnswer(val code: Int, val body: String?)

    private suspend fun fetchLatest(): LatestAnswer? {
        val url =
            baseUrl.toHttpUrl().newBuilder().addPathSegments(LATEST_RELEASE_PATH).build()
        val request =
            Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) = cont.resume(null)

                    override fun onResponse(call: Call, response: Response) {
                        val answer =
                            try {
                                response.use { LatestAnswer(it.code, it.body?.string()) }
                            } catch (e: IOException) {
                                null
                            }
                        cont.resume(answer)
                    }
                },
            )
        }
    }

    private suspend fun applyAnswer(answer: LatestAnswer) {
        val candidate = if (answer.code == 200) answer.body?.let(::parseGitHubRelease) else null
        val installed = packageInfo.installedVersionName()
        val newRelease = candidate?.toAppRelease()?.takeIf { isNewerVersion(it.version, installed) }
        val outcome =
            synchronized(gate) {
                if (sheetOpen || mutableState.value is AppUpdateState.Downloading) {
                    null
                } else if (candidate == null) {
                    Applied(replaced = false, release = null, keepsMismatch = true)
                } else {
                    val replaced = replaceRelease(newRelease)
                    Applied(replaced, newRelease, keepsMismatch = mutableState.value is AppUpdateState.SignatureMismatch)
                }
            }
        if (outcome == null) return
        store.recordAnswer(clock.nowMs())
        if (outcome.replaced) {
            store.saveRelease(outcome.release)
            if (!outcome.keepsMismatch) store.saveSignatureMismatchVersion(null)
        }
    }

    private class Applied(val replaced: Boolean, val release: AppRelease?, val keepsMismatch: Boolean)

    private fun replaceRelease(newRelease: AppRelease?): Boolean {
        val current = mutableState.value.releaseOrNull()
        if (newRelease == current) return false
        if (newRelease != null && current != null && newRelease.sameAsset(current)) {
            mutableState.value = mutableState.value.withRelease(newRelease)
            return true
        }
        deleteDownloads(keep = null)
        mutableState.value =
            if (newRelease == null) AppUpdateState.None else AppUpdateState.Available(newRelease)
        return true
    }

    private suspend fun download(release: AppRelease) {
        val part = partFile(release)
        val job = coroutineContext.job
        try {
            val outcome = withContext(ioDispatcher) { runDownload(release, part) }
            synchronized(gate) {
                job.ensureActive()
                mutableState.value = outcome
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            part.delete()
            synchronized(gate) {
                job.ensureActive()
                mutableState.value = AppUpdateState.Failed(release, UpdateFailure.Corrupt)
            }
        }
    }

    private fun abandonDownload(release: AppRelease) {
        synchronized(gate) {
            val current = mutableState.value
            if (current is AppUpdateState.Downloading && current.release == release) {
                partFile(release).delete()
                apkFile(release).delete()
                mutableState.value = AppUpdateState.Available(release)
            }
        }
    }

    private suspend fun runDownload(release: AppRelease, part: File): AppUpdateState {
        updatesDir.mkdirs()
        if (freeSpace(updatesDir) < release.sizeBytes) return failed(release, UpdateFailure.Space, part)
        deleteDownloads(keep = null)
        val url = release.apkUrl.toHttpUrlOrNull() ?: return failed(release, UpdateFailure.Network, part)
        val call = client.newCall(Request.Builder().url(url).build())
        val failure =
            coroutineScope {
                val watcher =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            awaitCancellation()
                        } finally {
                            call.cancel()
                        }
                    }
                try {
                    transfer(call, release, part)
                } finally {
                    watcher.cancel()
                }
            }
        if (failure != null) return failed(release, failure, part)
        return verify(release, part)
    }

    private fun failed(release: AppRelease, reason: UpdateFailure, part: File): AppUpdateState {
        part.delete()
        return AppUpdateState.Failed(release, reason)
    }

    private suspend fun transfer(call: Call, release: AppRelease, part: File): UpdateFailure? {
        val response =
            try {
                call.execute()
            } catch (e: IOException) {
                return UpdateFailure.Network
            }
        response.use { reply ->
            val body = reply.body
            if (!reply.isSuccessful || body == null) return UpdateFailure.Network
            val out =
                try {
                    openOutput(part)
                } catch (e: IOException) {
                    return UpdateFailure.Space
                }
            try {
                out.use { sink ->
                    val input = body.byteStream()
                    val buffer = ByteArray(BUFFER_BYTES)
                    var downloaded = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read =
                            try {
                                input.read(buffer)
                            } catch (e: IOException) {
                                return UpdateFailure.Network
                            }
                        if (read < 0) break
                        try {
                            sink.write(buffer, 0, read)
                        } catch (e: IOException) {
                            return UpdateFailure.Space
                        }
                        downloaded += read
                        if (downloaded > release.sizeBytes) return UpdateFailure.Corrupt
                        mutableState.value =
                            AppUpdateState.Downloading(release, downloaded, release.sizeBytes, verifying = false)
                    }
                }
            } catch (e: IOException) {
                return UpdateFailure.Space
            }
        }
        return null
    }

    private suspend fun verify(release: AppRelease, part: File): AppUpdateState {
        mutableState.value =
            AppUpdateState.Downloading(release, release.sizeBytes, release.sizeBytes, verifying = true)
        val actualSize = part.takeIf { it.isFile }?.length()
        val sizeMatches = actualSize == release.sizeBytes
        val actualSha = if (sizeMatches && release.sha256 != null) sha256Of(part) else null
        val verdict =
            decideFileVerdict(
                expectedSizeBytes = release.sizeBytes,
                actualSizeBytes = actualSize,
                expectedSha256 = release.sha256,
                actualSha256 = actualSha,
                archive = if (sizeMatches) packageInfo.archive(part.path) else null,
                installedSigners = packageInfo.installedSigners(),
            )
        return when (verdict) {
            FileVerdict.Corrupt -> failed(release, UpdateFailure.Corrupt, part)
            FileVerdict.DifferentKey -> {
                part.delete()
                store.saveSignatureMismatchVersion(release.version)
                AppUpdateState.SignatureMismatch(release)
            }
            FileVerdict.Install -> {
                val apk = apkFile(release)
                apk.delete()
                if (part.renameTo(apk)) {
                    AppUpdateState.Ready(release, apk.path)
                } else {
                    failed(release, UpdateFailure.Corrupt, part)
                }
            }
        }
    }

    private suspend fun sha256Of(file: File): String? =
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().toHex()
        } catch (e: IOException) {
            null
        }

    private fun AppRelease.sameAsset(other: AppRelease) =
        version == other.version && apkUrl == other.apkUrl && sizeBytes == other.sizeBytes && sha256 == other.sha256

    private fun AppUpdateState.withRelease(release: AppRelease): AppUpdateState =
        when (this) {
            AppUpdateState.None -> this
            is AppUpdateState.Available -> copy(release = release)
            is AppUpdateState.Downloading -> copy(release = release)
            is AppUpdateState.Ready -> copy(release = release)
            is AppUpdateState.Failed -> copy(release = release)
            is AppUpdateState.SignatureMismatch -> copy(release = release)
        }

    private companion object {
        val loggingHandler =
            CoroutineExceptionHandler { _, throwable -> Log.w(TAG, "Update coroutine failed", throwable) }
        const val TAG = "AppUpdate"
        const val THROTTLE_MS = 15 * 60 * 1000L
        const val LATEST_RELEASE_PATH = "repos/piashyos/tessera/releases/latest"
        const val BUFFER_BYTES = 16 * 1024
    }
}
