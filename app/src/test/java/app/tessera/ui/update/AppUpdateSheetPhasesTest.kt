package app.tessera.ui.update

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppUpdateSheetPhasesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var phase by mutableStateOf<AppUpdateState>(available())
    private var canInstall by mutableStateOf(true)
    private var downloads = 0
    private var cancels = 0
    private var installs = 0
    private var allows = 0

    private fun show(initial: AppUpdateState = available(), permission: Boolean = true) {
        phase = initial
        canInstall = permission
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                AppUpdateSheet(
                    state = phase,
                    installedVersion = "0.17.1",
                    onDismiss = {},
                    onDownload = { downloads++ },
                    onCancel = { cancels++ },
                    onInstall = { installs++ },
                    onAllow = { allows++ },
                    canInstall = canInstall,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    private fun size(bytes: Long) = Formatter.formatShortFileSize(rule.activity, bytes)

    private fun failed(reason: UpdateFailure) = AppUpdateState.Failed(testRelease(), reason)

    @Test
    fun downloadingShowsBarProgressTextAndCancelButNoDownloadButton() {
        show(downloading(percent = 40))

        rule.onNodeWithTag(AppUpdateTags.Progress).assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Cancel).assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("${size(SIZE_25_MB * 40 / 100)} of ${size(SIZE_25_MB)}").assertIsDisplayed()
        assertEquals(0, count(AppUpdateTags.Download))
    }

    @Test
    fun progressBarExposesRangeInfoWithTheFraction() {
        show(downloading(percent = 40))

        rule.onNodeWithTag(AppUpdateTags.Progress)
            .assertRangeInfoEquals(ProgressBarRangeInfo((SIZE_25_MB * 40 / 100).toFloat() / SIZE_25_MB, 0f..1f))
    }

    @Test
    fun verifyingHoldsTheBarFull() {
        show(downloading(percent = 100, verifying = true))

        rule.onNodeWithTag(AppUpdateTags.Progress).assertRangeInfoEquals(ProgressBarRangeInfo(1f, 0f..1f))
        rule.onNodeWithText("${size(SIZE_25_MB)} of ${size(SIZE_25_MB)}").assertIsDisplayed()
    }

    @Test
    fun progressChangesInPlaceWithoutRebuildingTheButton() {
        show(downloading(percent = 10))
        rule.onNodeWithText("${size(SIZE_25_MB * 10 / 100)} of ${size(SIZE_25_MB)}").assertIsDisplayed()
        rule.mainClock.autoAdvance = false

        phase = downloading(percent = 60)
        rule.mainClock.advanceTimeByFrame()

        assertEquals(1, count(AppUpdateTags.Progress))
        assertEquals(1, count(AppUpdateTags.Cancel))
        assertEquals(1, count(AppUpdateTags.ProgressText))

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("${size(SIZE_25_MB * 60 / 100)} of ${size(SIZE_25_MB)}").assertIsDisplayed()
    }

    @Test
    fun theBarIsBetweenTheOldAndTheNewFractionOnAnIntermediateFrame() {
        show(downloading(percent = 10))
        val from = (SIZE_25_MB * 10 / 100).toFloat() / SIZE_25_MB
        val to = (SIZE_25_MB * 60 / 100).toFloat() / SIZE_25_MB
        rule.mainClock.autoAdvance = false

        phase = downloading(percent = 60)
        val samples = mutableListOf<Float>()
        repeat(8) {
            rule.mainClock.advanceTimeByFrame()
            samples += rule.onNodeWithTag(AppUpdateTags.Progress).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        }
        val current = samples.firstOrNull { kotlin.math.abs(it - from) > 0.001f } ?: error("bar never moved: $samples")
        assertTrue("current=$current", current > from && current < to)

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithTag(AppUpdateTags.Progress).assertRangeInfoEquals(ProgressBarRangeInfo(to, 0f..1f))
    }

    @Test
    fun cancelButtonCancels() {
        show(downloading())

        rule.onNodeWithTag(AppUpdateTags.Cancel).performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun downloadButtonDownloads() {
        show(available())

        rule.onNodeWithTag(AppUpdateTags.Download).performClick()

        assertEquals(1, downloads)
    }

    @Test
    fun readyWithPermissionShowsInstallOnly() {
        show(AppUpdateState.Ready(testRelease(), "/x/a.apk"))

        rule.onNodeWithTag(AppUpdateTags.Install).assertIsDisplayed()
        rule.onNodeWithText("Install").assertIsDisplayed()
        assertEquals(0, count(AppUpdateTags.Allow))
        assertEquals(0, count(AppUpdateTags.Progress))
        rule.onNodeWithTag(AppUpdateTags.Install).performClick()
        assertEquals(1, installs)
    }

    @Test
    fun readyWithoutPermissionShowsTextAndAllow() {
        show(AppUpdateState.Ready(testRelease(), "/x/a.apk"), permission = false)

        rule.onNodeWithText("To install the update, allow Tessera to install apps.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Allow).assertIsDisplayed()
        rule.onNodeWithText("Allow").assertIsDisplayed()
        assertEquals(0, count(AppUpdateTags.Install))
        rule.onNodeWithTag(AppUpdateTags.Allow).performClick()
        assertEquals(1, allows)
    }

    @Test
    fun networkFailureShowsTextAndRetry() {
        show(failed(UpdateFailure.Network))

        rule.onNodeWithText("Couldn’t download the update. Check your connection and try again.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).assertIsDisplayed()
        rule.onNodeWithText("Retry").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).performClick()
        assertEquals(1, downloads)
    }

    @Test
    fun spaceFailureNamesTheAssetSize() {
        show(failed(UpdateFailure.Space))

        rule.onNodeWithText("Not enough storage. Free up ${size(SIZE_25_MB)} and try again.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).assertIsDisplayed()
    }

    @Test
    fun corruptFailureShowsTextAndRetry() {
        show(failed(UpdateFailure.Corrupt))

        rule.onNodeWithText("The downloaded file is damaged. Try again.").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Retry).assertIsDisplayed()
    }

    @Test
    fun signatureMismatchHasTextAndNoButtons() {
        show(AppUpdateState.SignatureMismatch(testRelease()))

        rule.onNodeWithText("This copy of Tessera is signed with a different key, so the update can’t be installed over it.")
            .assertIsDisplayed()
        listOf(
            AppUpdateTags.Download,
            AppUpdateTags.Cancel,
            AppUpdateTags.Install,
            AppUpdateTags.Allow,
            AppUpdateTags.Retry,
            AppUpdateTags.Progress,
        ).forEach { assertEquals(it, 0, count(it)) }
    }

    @Test
    fun phaseChangeSwapsTheContent() {
        show(available())
        phase = downloading()
        rule.waitForIdle()
        assertEquals(0, count(AppUpdateTags.Download))
        assertEquals(1, count(AppUpdateTags.Cancel))

        phase = AppUpdateState.Ready(testRelease(), "/x/a.apk")
        rule.waitForIdle()
        assertEquals(0, count(AppUpdateTags.Cancel))
        assertEquals(1, count(AppUpdateTags.Install))
    }

    @Test
    fun permissionFlipSwapsInstallForAllow() {
        show(AppUpdateState.Ready(testRelease(), "/x/a.apk"), permission = false)
        assertEquals(1, count(AppUpdateTags.Allow))

        canInstall = true
        rule.waitForIdle()

        assertEquals(0, count(AppUpdateTags.Allow))
        assertEquals(1, count(AppUpdateTags.Install))
    }

    @Test
    fun downloadToProgressCrossfadesBothPresentOnAnIntermediateFrame() {
        rule.mainClock.autoAdvance = false
        show(available())

        phase = downloading(percent = 5)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()

        assertEquals(1, count(AppUpdateTags.Download))
        assertEquals(1, count(AppUpdateTags.Progress))

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(0, count(AppUpdateTags.Download))
        assertEquals(1, count(AppUpdateTags.Progress))
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
    fun russianTexts() {
        show(downloading(percent = 40))
        rule.onNodeWithText("Отменить").assertIsDisplayed()
        rule.onNodeWithText("${size(SIZE_25_MB * 40 / 100)} из ${size(SIZE_25_MB)}").assertIsDisplayed()

        phase = AppUpdateState.Ready(testRelease(), "/x/a.apk")
        rule.waitForIdle()
        rule.onNodeWithText("Установить").assertIsDisplayed()

        canInstall = false
        rule.waitForIdle()
        rule.onNodeWithText("Чтобы установить обновление, разрешите Tessera устанавливать приложения.").assertIsDisplayed()
        rule.onNodeWithText("Разрешить").assertIsDisplayed()

        phase = failed(UpdateFailure.Network)
        rule.waitForIdle()
        rule.onNodeWithText("Не удалось скачать обновление. Проверьте интернет и попробуйте снова.").assertIsDisplayed()
        rule.onNodeWithText("Повторить").assertIsDisplayed()

        phase = failed(UpdateFailure.Space)
        rule.waitForIdle()
        rule.onNodeWithText("Не хватает места. Освободите ${size(SIZE_25_MB)} и попробуйте снова.").assertIsDisplayed()

        phase = failed(UpdateFailure.Corrupt)
        rule.waitForIdle()
        rule.onNodeWithText("Скачанный файл повреждён. Попробуйте снова.").assertIsDisplayed()

        phase = AppUpdateState.SignatureMismatch(testRelease())
        rule.waitForIdle()
        rule.onNodeWithText("Эта сборка Tessera подписана другим ключом, поэтому обновление не встанет поверх неё.").assertIsDisplayed()
    }
}
