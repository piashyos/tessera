package app.tessera.ui.update

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.data.update.AppUpdateRepositoryImpl
import app.tessera.data.update.AppUpdateStore
import app.tessera.data.update.newGitHubClient
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.repository.AppUpdateRepository
import app.tessera.test.fakes.FakeAppPackageInfo
import app.tessera.test.fakes.ReleaseFixtures
import app.tessera.ui.settings.SettingsScreen
import app.tessera.ui.settings.SettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppUpdateTriggersTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val clock = TestClock()
    private lateinit var scope: CoroutineScope
    private val finished = AtomicInteger()
    private lateinit var viewModel: AppUpdateViewModel
    private lateinit var store: AppUpdateStore
    private var inSettings by mutableStateOf(false)

    private class TestClock(var now: Long = 1_000_000L) : Clock {
        override fun nowMs() = now

        fun advanceMinutes(minutes: Long) {
            now += minutes * 60_000L
        }
    }

    @Before
    fun setUp() {
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = AppUpdateStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "app_update.preferences_pb") })
        val repository =
            AppUpdateRepositoryImpl(
                client = newGitHubClient("test"),
                baseUrl = server.url("/").toString(),
                store = store,
                packageInfo = FakeAppPackageInfo(),
                clock = clock,
                updatesDir = File(tmp.root, "updates"),
                scope = scope,
            )
        val counting =
            object : AppUpdateRepository by repository {
                override suspend fun refresh() {
                    try {
                        repository.refresh()
                    } finally {
                        finished.incrementAndGet()
                    }
                }
            }
        viewModel = AppUpdateViewModel(counting)
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.shutdown()
    }

    private fun release0180() =
        MockResponse().setBody(
            ReleaseFixtures.releaseJson(
                tag = "v0.18.0",
                body = "- one",
                assets = listOf(
                    ReleaseFixtures.assetJson(
                        "tessera-0.18.0.apk",
                        "https://github.com/piashyos/tessera/releases/download/v0.18.0/tessera-0.18.0.apk",
                        SIZE_25_MB,
                    ),
                ),
            ),
        )

    private fun host() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                OnForeground(viewModel::refresh)
                if (inSettings) OnEnter(viewModel::refresh)
                ProvideAppUpdate(viewModel, installedVersion = "0.17.1") {
                    Surface(Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
                }
            }
        }
    }

    private fun await(condition: () -> Boolean) =
        rule.waitUntil(15_000) {
            ShadowLooper.idleMainLooper()
            condition()
        }

    private fun awaitRequests(count: Int) = await { server.requestCount >= count }

    private fun awaitRefreshesFinished(count: Int) {
        await { finished.get() >= count }
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun comingToTheForegroundAsksOnceAndEnteringSettingsAfterSixteenMinutesAsksAgain() {
        server.enqueue(release0180())
        server.enqueue(release0180())
        host()

        awaitRequests(1)
        awaitRefreshesFinished(1)
        assertEquals(1, server.requestCount)

        clock.advanceMinutes(16)
        rule.runOnIdle { inSettings = true }
        awaitRequests(2)

        assertEquals(2, server.requestCount)
    }

    @Test
    fun theForegroundObserverFiresAgainOnEveryStart() {
        server.enqueue(release0180())
        server.enqueue(release0180())
        host()
        awaitRequests(1)
        awaitRefreshesFinished(1)
        clock.advanceMinutes(16)

        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        awaitRequests(2)

        assertEquals(2, server.requestCount)
    }

    @Test
    fun aRateLimitAnswerKeepsTheRowAndShowsNoToast() {
        server.enqueue(release0180())
        server.enqueue(MockResponse().setResponseCode(403).setBody("{\"message\":\"API rate limit exceeded\"}"))
        host()
        awaitRequests(1)
        awaitRefreshesFinished(1)
        clock.advanceMinutes(16)

        rule.runOnIdle { inSettings = true }
        awaitRequests(2)
        awaitRefreshesFinished(2)
        rule.waitForIdle()

        assertTrue(viewModel.state.value is AppUpdateState.Available)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
        rule.onNodeWithTag(AppUpdateTags.Row).assertExists()
        assertNull(ShadowToast.getLatestToast())
    }
}
