package app.tessera.ui.update

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.data.update.AppUpdateRepositoryImpl
import app.tessera.data.update.AppUpdateStore
import app.tessera.data.update.newGitHubClient
import app.tessera.data.update.sha256Hex
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure
import app.tessera.test.fakes.FakeAppPackageInfo
import app.tessera.test.fakes.ReleaseFixtures
import app.tessera.ui.settings.components.UpdateRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppUpdateDownloadFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val packageInfo = FakeAppPackageInfo()
    private val apk = ByteArray(240_000) { (it * 31).toByte() }
    private lateinit var scope: CoroutineScope
    private lateinit var viewModel: AppUpdateViewModel

    private object FixedClock : Clock {
        override fun nowMs() = 1_000_000L
    }

    @Before
    fun setUp() {
        resetFileProviderCache()
        server.start()
        shadowOf(rule.activity.packageManager).setCanRequestPackageInstalls(true)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = AppUpdateStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "app_update.preferences_pb") })
        val client =
            newGitHubClient("test")
                .newBuilder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    if (request.url.host == "github.com") {
                        chain.proceed(request.newBuilder().url(server.url(request.url.encodedPath)).build())
                    } else {
                        chain.proceed(request)
                    }
                }.build()
        val repository =
            AppUpdateRepositoryImpl(
                client = client,
                baseUrl = server.url("/").toString(),
                store = store,
                packageInfo = packageInfo,
                clock = FixedClock,
                updatesDir = File(rule.activity.applicationContext.filesDir, "updates"),
                scope = scope,
            )
        viewModel = AppUpdateViewModel(repository)
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                ProvideAppUpdate(viewModel, installedVersion = "0.17.1") {
                    Surface(Modifier.fillMaxSize()) { UpdateRow(LocalAppUpdate.current) }
                }
            }
        }
        rule.waitForIdle()
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.shutdown()
    }

    private fun await(timeoutMs: Long = 20_000, predicate: (AppUpdateState) -> Boolean) {
        rule.waitUntil(timeoutMs) {
            ShadowLooper.idleMainLooper()
            predicate(viewModel.state.value)
        }
        rule.waitForIdle()
    }

    private fun enqueueRelease() {
        server.enqueue(
            MockResponse().setBody(
                ReleaseFixtures.releaseJson(
                    tag = "v0.18.0",
                    body = "- one",
                    assets =
                        listOf(
                            ReleaseFixtures.assetJson(
                                "tessera-0.18.0.apk",
                                "https://github.com/piashyos/tessera/releases/download/v0.18.0/tessera-0.18.0.apk",
                                apk.size.toLong(),
                                "sha256:${sha256Hex(apk)}",
                            ),
                        ),
                ),
            ),
        )
    }

    private fun enqueueSlowApk() {
        server.enqueue(MockResponse().setBody(Buffer().write(apk)).throttleBody(16_384, 150, TimeUnit.MILLISECONDS))
    }

    private fun enqueueApk() {
        server.enqueue(MockResponse().setBody(Buffer().write(apk)))
    }

    private fun discoverAndOpen() {
        enqueueRelease()
        viewModel.refresh()
        await { it is AppUpdateState.Available }
        viewModel.openSheet()
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun downloaded() = (viewModel.state.value as? AppUpdateState.Downloading)?.downloadedBytes ?: -1L

    private fun barFraction(): Float =
        rule.onNodeWithTag(AppUpdateTags.Progress).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test
    fun progressTextAndBarGrowWhileTheFileDownloads() {
        discoverAndOpen()
        enqueueSlowApk()

        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }
        val texts = linkedSetOf<String>()
        val fractions = mutableListOf<Float>()
        rule.waitUntil(20_000) {
            ShadowLooper.idleMainLooper()
            val state = viewModel.state.value
            val textNode = rule.onAllNodes(hasTestTag(AppUpdateTags.ProgressText)).fetchSemanticsNodes().singleOrNull()
            val barNode = rule.onAllNodes(hasTestTag(AppUpdateTags.Progress)).fetchSemanticsNodes().singleOrNull()
            if (state is AppUpdateState.Downloading && textNode != null && barNode != null) {
                texts += textNode.config[SemanticsProperties.Text].joinToString { it.text }
                fractions += barNode.config[SemanticsProperties.ProgressBarRangeInfo].current
            }
            state !is AppUpdateState.Downloading
        }

        assertTrue("texts: $texts", texts.size >= 2)
        assertTrue("fractions: $fractions", fractions.max() > fractions.min())
        assertTrue(fractions.all { it in 0f..1f })
    }

    @Test
    fun verifyingHoldsTheBarFullUntilTheFileIsChecked() {
        discoverAndOpen()
        val gate = CountDownLatch(1)
        packageInfo.archiveGate = gate
        enqueueApk()

        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Downloading && it.verifying }

        rule.waitUntil(10_000) { count(AppUpdateTags.Progress) == 1 }
        rule.waitUntil(10_000) { barFraction() == 1f }
        assertEquals(1f, barFraction(), 0f)
        rule.onNodeWithTag(AppUpdateTags.Cancel).assertIsDisplayed()

        gate.countDown()
        await { it is AppUpdateState.Ready }
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun closingTheSheetMidDownloadKeepsItGoingAndReopeningShowsTheBar() {
        discoverAndOpen()
        server.enqueue(MockResponse().setBody(Buffer().write(apk)).throttleBody(8_192, 300, TimeUnit.MILLISECONDS))
        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }

        viewModel.closeSheet()
        rule.waitForIdle()
        assertEquals(0, count(AppUpdateTags.Sheet))
        val before = downloaded()
        rule.onNodeWithTag(AppUpdateTags.Row).assertIsDisplayed()
        rule.onNodeWithText("Downloading", substring = true).assertIsDisplayed()

        await { (it as AppUpdateState.Downloading).downloadedBytes > before }
        assertTrue(downloaded() > before)

        viewModel.openSheet()
        rule.waitForIdle()
        assertTrue(viewModel.state.value is AppUpdateState.Downloading)
        rule.onNodeWithTag(AppUpdateTags.Progress).assertIsDisplayed()
        assertEquals(1, count(AppUpdateTags.Sheet))

        await(timeoutMs = 40_000) { it is AppUpdateState.Ready }
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun cancelReturnsToTheDownloadButton() {
        discoverAndOpen()
        enqueueSlowApk()
        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Downloading && it.downloadedBytes > 0 }

        tap(AppUpdateTags.Cancel)
        await { it is AppUpdateState.Available }

        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()
        rule.onNodeWithText("Download and install").assertIsDisplayed()
        assertEquals(0, count(AppUpdateTags.Progress))
    }

    @Test
    fun aFailedDownloadShowsTheErrorAndRetrySucceeds() {
        discoverAndOpen()
        server.enqueue(MockResponse().setResponseCode(404))

        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Failed }

        rule.onNodeWithText("Couldn’t download the update. Check your connection and try again.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).assertIsDisplayed()
        assertEquals(UpdateFailure.Network, (viewModel.state.value as AppUpdateState.Failed).reason)

        enqueueApk()
        tap(AppUpdateTags.Retry)
        await { it is AppUpdateState.Ready }

        assertEquals(0, count(AppUpdateTags.Retry))
        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
    }

    @Test
    fun theErrorSurvivesClosingAndOpeningTheSheet() {
        discoverAndOpen()
        server.enqueue(MockResponse().setResponseCode(404))
        tap(AppUpdateTags.Download)
        await { it is AppUpdateState.Failed }
        val text = "Couldn’t download the update. Check your connection and try again."
        rule.onNodeWithText(text).assertIsDisplayed()

        viewModel.closeSheet()
        rule.waitForIdle()
        assertEquals(0, count(AppUpdateTags.Sheet))
        rule.onNodeWithText("Download failed").assertIsDisplayed()

        viewModel.openSheet()
        rule.waitForIdle()

        rule.onNodeWithText(text).assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).assertIsDisplayed()
    }
}
