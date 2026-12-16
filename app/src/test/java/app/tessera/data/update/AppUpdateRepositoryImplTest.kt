package app.tessera.data.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.tessera.core.util.Clock
import app.tessera.domain.model.AppRelease
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.ArchiveInfo
import app.tessera.domain.model.UpdateFailure
import app.tessera.test.fakes.FakeAppPackageInfo
import app.tessera.test.fakes.ReleaseFixtures
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AppUpdateRepositoryImplTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val clock = TestClock()
    private val pkg = FakeAppPackageInfo()
    private lateinit var dir: File
    private lateinit var store: AppUpdateStore
    private lateinit var storeScope: CoroutineScope
    private lateinit var repoScope: CoroutineScope
    private val apkBytes = ByteArray(20_000) { (it * 31).toByte() }
    private val bigApk = ByteArray(64 * 1024) { (it * 17).toByte() }

    private class TestClock(var now: Long = 1_000_000L) : Clock {
        override fun nowMs() = now

        fun advanceMinutes(minutes: Long) {
            now += minutes * 60_000L
        }
    }

    @Before
    fun setUp() {
        server.start()
        dir = File(tmp.root, "updates")
        newScopes()
    }

    @After
    fun tearDown() {
        runBlocking {
            repoScope.coroutineContext.job.cancelAndJoin()
            storeScope.coroutineContext.job.cancelAndJoin()
        }
        server.shutdown()
    }

    private fun newScopes() {
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store =
            AppUpdateStore(
                PreferenceDataStoreFactory.create(scope = storeScope) { File(tmp.root, "app_update.preferences_pb") },
            )
    }

    private fun restart() {
        runBlocking {
            repoScope.coroutineContext.job.cancelAndJoin()
            storeScope.coroutineContext.job.cancelAndJoin()
        }
        newScopes()
    }

    private fun testClient(): OkHttpClient =
        newGitHubClient("test")
            .newBuilder()
            .readTimeout(1, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.host == "github.com") {
                    val target = server.url(request.url.encodedPath)
                    chain.proceed(request.newBuilder().url(target).build())
                } else {
                    chain.proceed(request)
                }
            }
            .build()

    private fun newRepo(
        freeSpace: (File) -> Long = { Long.MAX_VALUE },
        openOutput: (File) -> OutputStream = { FileOutputStream(it) },
        scope: CoroutineScope = repoScope,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        store: AppUpdateStore = this.store,
    ): AppUpdateRepositoryImpl =
        AppUpdateRepositoryImpl(
            client = testClient(),
            baseUrl = server.url("/").toString(),
            store = store,
            packageInfo = pkg,
            clock = clock,
            updatesDir = dir,
            scope = scope,
            ioDispatcher = ioDispatcher,
            freeSpace = freeSpace,
            openOutput = openOutput,
        )

    private fun settle() {
        runBlocking { repoScope.coroutineContext.job.children.toList().joinAll() }
    }

    private fun digestOf(bytes: ByteArray) = "sha256:${sha256Hex(bytes)}"

    private fun releaseOf(
        version: String,
        bytes: ByteArray = apkBytes,
        withDigest: Boolean = true,
    ) = AppRelease(
        version = version,
        apkUrl = "https://github.com/piashyos/tessera/releases/download/v$version/tessera-$version.apk",
        sizeBytes = bytes.size.toLong(),
        sha256 = if (withDigest) sha256Hex(bytes) else null,
        notes = "notes of $version",
    )

    private fun apiJson(
        version: String,
        bytes: ByteArray = apkBytes,
        withDigest: Boolean = true,
    ): String {
        val release = releaseOf(version, bytes, withDigest)
        return ReleaseFixtures.releaseJson(
            tag = "v$version",
            body = release.notes,
            assets =
                listOf(
                    ReleaseFixtures.assetJson(
                        "tessera-$version.apk",
                        release.apkUrl,
                        release.sizeBytes,
                        if (withDigest) digestOf(bytes) else null,
                    ),
                ),
        )
    }

    private fun enqueueApi(version: String = "0.18.0", bytes: ByteArray = apkBytes) {
        server.enqueue(MockResponse().setBody(apiJson(version, bytes)))
    }

    private fun enqueueApk(bytes: ByteArray = apkBytes) {
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
    }

    private fun enqueueSlowApk(bytes: ByteArray = bigApk) {
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)).throttleBody(4096, 100, TimeUnit.MILLISECONDS))
    }

    private fun refresh(repo: AppUpdateRepositoryImpl) = runBlocking { repo.refresh() }

    private fun AppUpdateRepositoryImpl.await(predicate: (AppUpdateState) -> Boolean): AppUpdateState =
        runBlocking { withTimeout(15_000) { state.first(predicate) } }

    private fun discover(repo: AppUpdateRepositoryImpl, version: String = "0.18.0", bytes: ByteArray = apkBytes) {
        enqueueApi(version, bytes)
        refresh(repo)
        assertEquals(AppUpdateState.Available(releaseOf(version, bytes)), repo.state.value)
    }

    private fun downloadReady(repo: AppUpdateRepositoryImpl, version: String = "0.18.0"): AppUpdateState.Ready {
        discover(repo, version)
        enqueueApk()
        repo.startDownload()
        return repo.await { it is AppUpdateState.Ready } as AppUpdateState.Ready
    }

    private fun seedStored(release: AppRelease, apkBytes: ByteArray? = null) {
        runBlocking { store.saveRelease(release) }
        if (apkBytes != null) {
            dir.mkdirs()
            File(dir, "tessera-${release.version}.apk").writeBytes(apkBytes)
        }
    }

    private fun files(): List<String> = dir.listFiles().orEmpty().map { it.name }.sorted()

    @Test
    fun `R1 two triggers within ten minutes send one request and a third after sixteen send another`() {
        val repo = newRepo()
        enqueueApi()
        refresh(repo)
        clock.advanceMinutes(10)
        refresh(repo)
        assertEquals(1, server.requestCount)
        clock.advanceMinutes(6)
        enqueueApi()
        refresh(repo)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `R1 a 403 answer starts the throttle`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setResponseCode(403))
        refresh(repo)
        clock.advanceMinutes(5)
        refresh(repo)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `R1 an attempt without an answer does not start the throttle`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        refresh(repo)
        val afterSilence = server.requestCount
        enqueueApi()
        refresh(repo)
        assertEquals(afterSilence + 1, server.requestCount)
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.state.value)
    }

    @Test
    fun `R1 the throttle survives a new repository and a new store`() {
        val first = newRepo()
        enqueueApi()
        refresh(first)
        restart()
        val second = newRepo()
        clock.advanceMinutes(5)
        refresh(second)
        assertEquals(1, server.requestCount)
        clock.advanceMinutes(11)
        enqueueApi()
        refresh(second)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `R1 the request goes to the latest release endpoint with the github accept header`() {
        val repo = newRepo()
        enqueueApi()
        refresh(repo)
        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/repos/piashyos/tessera/releases/latest", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertEquals("Tessera/test", request.getHeader("User-Agent"))
    }

    private fun assertFailureKeepsSaved(failure: () -> Unit) {
        val repo = newRepo()
        discover(repo)
        val saved = runBlocking { store.release() }
        clock.advanceMinutes(16)
        failure()
        refresh(repo)
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.state.value)
        assertEquals(saved, runBlocking { store.release() })
    }

    @Test
    fun `R2 offline keeps the saved release`() =
        assertFailureKeepsSaved { server.shutdown() }

    @Test
    fun `R2 a timeout keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }

    @Test
    fun `R2 a 403 keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setResponseCode(403)) }

    @Test
    fun `R2 a 429 keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setResponseCode(429)) }

    @Test
    fun `R2 a 500 keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setResponseCode(500)) }

    @Test
    fun `R2 a 503 keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setResponseCode(503)) }

    @Test
    fun `R2 a 404 with no releases keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}""")) }

    @Test
    fun `R2 broken json keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setBody("{not json")) }

    @Test
    fun `R2 a 200 with an object that is not a release keeps the saved release`() =
        assertFailureKeepsSaved { server.enqueue(MockResponse().setBody("""{"message":"hi"}""")) }

    @Test
    fun `R2 a failed first check leaves no update`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setResponseCode(500))
        refresh(repo)
        assertEquals(AppUpdateState.None, repo.state.value)
        assertNull(runBlocking { store.release() })
    }

    @Test
    fun `R3 a newer release is saved and offered`() {
        val repo = newRepo()
        discover(repo)
        assertEquals(releaseOf("0.18.0"), runBlocking { store.release() })
    }

    @Test
    fun `R3 a prerelease is not offered`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setBody(ReleaseFixtures.releaseJson("v0.18.0", prerelease = true)))
        refresh(repo)
        assertEquals(AppUpdateState.None, repo.state.value)
    }

    @Test
    fun `R3 the real v0_17_1 release is not newer than installed 0_17_1`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setBody(ReleaseFixtures.v0_17_1Json()))
        refresh(repo)
        assertEquals(AppUpdateState.None, repo.state.value)
    }

    @Test
    fun `R3 an unparsable installed version offers nothing`() {
        pkg.installedVersion = "abc"
        val repo = newRepo()
        enqueueApi()
        refresh(repo)
        assertEquals(AppUpdateState.None, repo.state.value)
    }

    @Test
    fun `R4 a saved release newer than installed is restored without a network`() {
        seedStored(releaseOf("0.18.0"))
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.state.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `R4 a saved release equal to installed is dropped on start`() {
        pkg.installedVersion = "0.18.0"
        seedStored(releaseOf("0.18.0"))
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.None, repo.state.value)
        assertNull(runBlocking { store.release() })
    }

    @Test
    fun `R4 the saved release survives a new store with notes size digest and url`() {
        val repo = newRepo()
        discover(repo)
        restart()
        val again = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), again.state.value)
    }

    @Test
    fun `R5 an answer with no update forgets the saved release and deletes the downloaded file`() {
        seedStored(releaseOf("0.18.0"), apkBytes)
        val repo = newRepo()
        settle()
        assertTrue(repo.state.value is AppUpdateState.Ready)
        server.enqueue(MockResponse().setBody(ReleaseFixtures.v0_17_1Json()))
        refresh(repo)
        assertEquals(AppUpdateState.None, repo.state.value)
        assertNull(runBlocking { store.release() })
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R6 no check while a download runs`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        enqueueSlowApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }
        clock.advanceMinutes(16)
        val before = server.requestCount
        refresh(repo)
        assertEquals(before, server.requestCount)
        repo.cancelDownload()
        repo.await { it is AppUpdateState.Available }
    }

    @Test
    fun `R6 no check while the sheet is open and a check after it closes`() {
        val repo = newRepo()
        repo.setSheetOpen(true)
        refresh(repo)
        assertEquals(0, server.requestCount)
        repo.setSheetOpen(false)
        enqueueApi()
        refresh(repo)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `R6 a downloaded X with the sheet closed and a newer Y deletes X and offers Y`() {
        seedStored(releaseOf("0.18.0"), apkBytes)
        val repo = newRepo()
        settle()
        assertTrue(repo.state.value is AppUpdateState.Ready)
        enqueueApi("0.18.1")
        refresh(repo)
        assertEquals(AppUpdateState.Available(releaseOf("0.18.1")), repo.state.value)
        assertEquals(emptyList<String>(), files())
        assertEquals(releaseOf("0.18.1"), runBlocking { store.release() })
    }

    @Test
    fun `R6 an answer with the same release keeps the downloaded file ready`() {
        seedStored(releaseOf("0.18.0"), apkBytes)
        val repo = newRepo()
        settle()
        val ready = repo.state.value
        enqueueApi("0.18.0")
        refresh(repo)
        assertEquals(ready, repo.state.value)
        assertEquals(listOf("tessera-0.18.0.apk"), files())
    }

    @Test
    fun `R6 edited release notes keep the downloaded file ready with the new notes`() {
        seedStored(releaseOf("0.18.0"), apkBytes)
        val repo = newRepo()
        settle()
        val edited = apiJson("0.18.0").replace("notes of 0.18.0", "edited notes")
        server.enqueue(MockResponse().setBody(edited))
        refresh(repo)
        val ready = repo.state.value as AppUpdateState.Ready
        assertEquals("edited notes", ready.release.notes)
        assertEquals(listOf("tessera-0.18.0.apk"), files())
    }

    @Test
    fun `R18 progress grows while downloading`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        val seen = CopyOnWriteArrayList<AppUpdateState.Downloading>()
        val collector =
            CoroutineScope(Dispatchers.Default).launch {
                repo.state.collect { if (it is AppUpdateState.Downloading) seen += it }
            }
        enqueueSlowApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Ready }
        collector.cancel()
        val bytes = seen.filter { !it.verifying }.map { it.downloadedBytes }
        assertTrue("saw $bytes", bytes.distinct().size >= 3)
        assertEquals(bytes.sorted(), bytes)
        assertTrue(seen.all { it.totalBytes == bigApk.size.toLong() })
    }

    @Test
    fun `R18 the file check shows a full bar and verifying`() {
        val repo = newRepo()
        discover(repo)
        val gate = java.util.concurrent.CountDownLatch(1)
        pkg.archiveGate = gate
        enqueueApk()
        repo.startDownload()
        val verifying = repo.await { it is AppUpdateState.Downloading && it.verifying } as AppUpdateState.Downloading
        assertEquals(apkBytes.size.toLong(), verifying.downloadedBytes)
        assertEquals(verifying.totalBytes, verifying.downloadedBytes)
        gate.countDown()
        repo.await { it is AppUpdateState.Ready }
    }

    @Test
    fun `R19 two starts in a row make one apk request`() {
        val repo = newRepo()
        discover(repo)
        val api = server.requestCount
        enqueueApk()
        enqueueApk()
        repo.startDownload()
        repo.startDownload()
        repo.await { it is AppUpdateState.Ready }
        settle()
        assertEquals(api + 1, server.requestCount)
    }

    @Test
    fun `R20 cancel in the middle returns to available and leaves an empty directory`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        enqueueSlowApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }
        repo.cancelDownload()
        val state = repo.await { it is AppUpdateState.Available }
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0", bigApk)), state)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R20 a download can start again after a cancel`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        enqueueSlowApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }
        repo.cancelDownload()
        repo.await { it is AppUpdateState.Available }
        enqueueApk(bigApk)
        repo.startDownload()
        repo.await { it is AppUpdateState.Ready }
        assertEquals(listOf("tessera-0.18.0.apk"), files())
    }

    @Test
    fun `R21 closing the sheet does not cancel the download`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        repo.setSheetOpen(true)
        enqueueSlowApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }
        repo.setSheetOpen(false)
        val ready = repo.await { it is AppUpdateState.Ready }
        assertTrue(ready is AppUpdateState.Ready)
    }

    @Test
    fun `R25 different keys mean signature mismatch with no file and a remembered version`() {
        pkg.archiveInfo = ArchiveInfo("app.tessera", setOf("foreign"))
        val repo = newRepo()
        discover(repo)
        enqueueApk()
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.SignatureMismatch }
        assertEquals(AppUpdateState.SignatureMismatch(releaseOf("0.18.0")), state)
        assertEquals(emptyList<String>(), files())
        assertEquals("0.18.0", runBlocking { store.signatureMismatchVersion() })
    }

    @Test
    fun `R25 an unreadable archive signature still allows install`() {
        pkg.archiveInfo = ArchiveInfo("app.tessera", null)
        val repo = newRepo()
        assertTrue(downloadReady(repo).apkPath.endsWith("tessera-0.18.0.apk"))
    }

    @Test
    fun `R25 an unreadable installed signature still allows install`() {
        pkg.installedSigners = null
        pkg.archiveInfo = ArchiveInfo("app.tessera", setOf("foreign"))
        val repo = newRepo()
        assertTrue(downloadReady(repo).apkPath.endsWith("tessera-0.18.0.apk"))
    }

    @Test
    fun `R26 a different size is corrupt and the file is removed`() {
        val repo = newRepo()
        discover(repo)
        enqueueApk(apkBytes.copyOf(apkBytes.size - 1))
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Corrupt, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R26 a different digest is corrupt and the file is removed`() {
        val repo = newRepo()
        discover(repo)
        enqueueApk(ByteArray(apkBytes.size) { 7 })
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Corrupt, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R26 a foreign package is corrupt`() {
        pkg.archiveInfo = ArchiveInfo("com.other", setOf("own-key"))
        val repo = newRepo()
        discover(repo)
        enqueueApk()
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Corrupt, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R26 a file that is not an apk is corrupt`() {
        pkg.archiveInfo = null
        val repo = newRepo()
        discover(repo)
        enqueueApk()
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Corrupt, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R26 a release without a digest skips the digest check`() {
        val repo = newRepo()
        server.enqueue(MockResponse().setBody(apiJson("0.18.0", withDigest = false)))
        refresh(repo)
        enqueueApk(ByteArray(apkBytes.size) { 7 })
        repo.startDownload()
        assertTrue(repo.await { it is AppUpdateState.Ready } is AppUpdateState.Ready)
    }

    @Test
    fun `R26 a good download ends as ready under the final name with no part file`() {
        val repo = newRepo()
        val ready = downloadReady(repo)
        assertEquals(File(dir, "tessera-0.18.0.apk").path, ready.apkPath)
        assertEquals(listOf("tessera-0.18.0.apk"), files())
        assertTrue(File(ready.apkPath).readBytes().contentEquals(apkBytes))
        assertEquals(listOf(File(dir, "tessera-0.18.0.apk.part").path), pkg.archivePaths)
    }

    @Test
    fun `R27 a remembered mismatch survives a restart and a newer release resets it`() {
        pkg.archiveInfo = ArchiveInfo("app.tessera", setOf("foreign"))
        val repo = newRepo()
        discover(repo)
        enqueueApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.SignatureMismatch }
        val requests = server.requestCount
        restart()
        val again = newRepo()
        settle()
        assertEquals(AppUpdateState.SignatureMismatch(releaseOf("0.18.0")), again.state.value)
        assertEquals(requests, server.requestCount)
        clock.advanceMinutes(16)
        enqueueApi("0.18.1")
        refresh(again)
        assertEquals(AppUpdateState.Available(releaseOf("0.18.1")), again.state.value)
        assertNull(runBlocking { store.signatureMismatchVersion() })
    }

    @Test
    fun `R27 the same release answer keeps the mismatch`() {
        pkg.archiveInfo = ArchiveInfo("app.tessera", setOf("foreign"))
        val repo = newRepo()
        discover(repo)
        enqueueApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.SignatureMismatch }
        clock.advanceMinutes(16)
        enqueueApi("0.18.0")
        refresh(repo)
        assertEquals(AppUpdateState.SignatureMismatch(releaseOf("0.18.0")), repo.state.value)
    }

    @Test
    fun `R28 a verified file survives a restart as ready without a download`() {
        val repo = newRepo()
        val ready = downloadReady(repo)
        val requests = server.requestCount
        restart()
        val again = newRepo()
        settle()
        assertEquals(ready, again.state.value)
        assertEquals(requests, server.requestCount)
    }

    @Test
    fun `R28 a saved file with the wrong size is removed on start`() {
        seedStored(releaseOf("0.18.0"), apkBytes.copyOf(100))
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R30 a connection cut in the middle is a network failure with no file`() {
        val repo = newRepo()
        discover(repo, bytes = bigApk)
        server.enqueue(
            MockResponse().setBody(Buffer().write(bigApk)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY),
        )
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Network, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R30 a 404 on the apk is a network failure`() {
        val repo = newRepo()
        discover(repo)
        server.enqueue(MockResponse().setResponseCode(404))
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Network, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R30 retry downloads from scratch`() {
        val repo = newRepo()
        discover(repo)
        server.enqueue(MockResponse().setResponseCode(500))
        repo.startDownload()
        repo.await { it is AppUpdateState.Failed }
        val before = server.requestCount
        enqueueApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Ready }
        assertEquals(before + 1, server.requestCount)
        val request = generateSequence { server.takeRequest(10, TimeUnit.MILLISECONDS) }.last()
        assertNull(request.getHeader("Range"))
    }

    @Test
    fun `R31 not enough free space fails before any request`() {
        val repo = newRepo(freeSpace = { apkBytes.size - 1L })
        discover(repo)
        val before = server.requestCount
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Space, state.reason)
        assertEquals(before, server.requestCount)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R31 a write that runs out of space in the middle fails as space with no file`() {
        val repo =
            newRepo(openOutput = { file ->
                object : OutputStream() {
                    private val real = FileOutputStream(file)
                    private var written = 0

                    override fun write(b: Int) = real.write(b)

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        if (written + len > 8192) throw IOException("No space left on device")
                        written += len
                        real.write(b, off, len)
                    }

                    override fun close() = real.close()
                }
            })
        discover(repo, bytes = bigApk)
        enqueueApk(bigApk)
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Space, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R32 after a failure the state is failed and a new repository offers it again`() {
        val repo = newRepo()
        discover(repo)
        server.enqueue(MockResponse().setResponseCode(500))
        repo.startDownload()
        repo.await { it is AppUpdateState.Failed }
        restart()
        val again = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), again.state.value)
    }

    @Test
    fun `R33 a part file on start is deleted and the release is available`() {
        seedStored(releaseOf("0.18.0"))
        dir.mkdirs()
        File(dir, "tessera-0.18.0.apk.part").writeBytes(ByteArray(500))
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R34 a file of a release no newer than installed is deleted on start`() {
        pkg.installedVersion = "0.18.0"
        seedStored(releaseOf("0.18.0"), apkBytes)
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.None, repo.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `R34 a file of the saved newer release stays on start`() {
        seedStored(releaseOf("99.0.0"), apkBytes)
        val repo = newRepo()
        settle()
        assertEquals(listOf("tessera-99.0.0.apk"), files())
        assertTrue(repo.state.value is AppUpdateState.Ready)
    }

    @Test
    fun `R34 a file that is not the saved release is deleted on start`() {
        seedStored(releaseOf("0.18.1"))
        dir.mkdirs()
        File(dir, "tessera-0.18.0.apk").writeBytes(apkBytes)
        val repo = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.1")), repo.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `an early cancel on a lagging dispatcher still ends as available with an empty directory`() {
        val lagging = Executors.newSingleThreadExecutor()
        try {
            val laggingDispatcher = lagging.asCoroutineDispatcher()
            val repo = newRepo(scope = CoroutineScope(SupervisorJob() + laggingDispatcher), ioDispatcher = laggingDispatcher)
            discover(repo)
            val hold = java.util.concurrent.CountDownLatch(1)
            lagging.execute { hold.await() }
            repo.startDownload()
            repo.cancelDownload()
            hold.countDown()
            assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.await { it is AppUpdateState.Available })
            assertEquals(emptyList<String>(), files())
            assertEquals(listOf("/repos/piashyos/tessera/releases/latest"), generateSequence { server.takeRequest(10, TimeUnit.MILLISECONDS) }.map { it.path }.toList())
        } finally {
            lagging.shutdownNow()
        }
    }

    @Test
    fun `cancel during the file check leaves no apk and ends as available`() {
        val repo = newRepo()
        discover(repo)
        val gate = java.util.concurrent.CountDownLatch(1)
        pkg.archiveGate = gate
        enqueueApk()
        repo.startDownload()
        repo.await { it is AppUpdateState.Downloading && it.verifying }
        repo.cancelDownload()
        gate.countDown()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), repo.await { it is AppUpdateState.Available })
        assertEquals(emptyList<String>(), files())
        restart()
        val again = newRepo()
        settle()
        assertEquals(AppUpdateState.Available(releaseOf("0.18.0")), again.state.value)
    }

    @Test
    fun `a store that throws io errors does not crash and refresh stays quiet`() {
        val broken =
            AppUpdateStore(
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> = flow { throw IOException("corrupt") }

                    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                        throw IOException("corrupt")
                },
            )
        val repo = newRepo(store = broken)
        refresh(repo)
        settle()
        assertEquals(AppUpdateState.None, repo.state.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a body one byte over the asset size is corrupt and removed`() {
        val repo = newRepo()
        discover(repo)
        enqueueApk(apkBytes + 1)
        repo.startDownload()
        val state = repo.await { it is AppUpdateState.Failed } as AppUpdateState.Failed
        assertEquals(UpdateFailure.Corrupt, state.reason)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `an answer that arrives after the sheet opened is dropped without moving the throttle`() {
        val repo = newRepo()
        settle()
        server.enqueue(MockResponse().setBody(apiJson("0.18.0")).setBodyDelay(800, TimeUnit.MILLISECONDS))
        val pending = CoroutineScope(Dispatchers.Default).launch { repo.refresh() }
        assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
        repo.setSheetOpen(true)
        runBlocking { withTimeout(10_000) { pending.join() } }
        assertEquals(AppUpdateState.None, repo.state.value)
        assertNull(runBlocking { store.release() })
        assertNull(runBlocking { store.lastAnswerAt() })
    }

    @Test
    fun `starting a download with nothing to download does nothing`() {
        val repo = newRepo()
        settle()
        repo.startDownload()
        assertEquals(AppUpdateState.None, repo.state.value)
        assertEquals(0, server.requestCount)
    }
}
