package app.tessera.ui.update

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.test.fakes.ReleaseFixtures
import app.tessera.ui.settings.SettingsScreen
import app.tessera.ui.settings.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppUpdateSheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val lastBulletOfV0171 = "the image selection frame stays inside the editor."

    private fun showSheet(
        state: AppUpdateState = available(),
        classic: Boolean = false,
        fontScale: Float? = null,
        onDownload: () -> Unit = {},
    ) {
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(LocalDensity provides provided) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                    AppUpdateSheet(state = state, installedVersion = "0.17.1", onDismiss = {}, onDownload = onDownload)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun showSettingsWithHost(repository: FakeAppUpdateRepository): AppUpdateViewModel {
        val viewModel = AppUpdateViewModel(repository)
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                ProvideAppUpdate(viewModel, installedVersion = "0.17.1") {
                    Surface(Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
                }
            }
        }
        rule.waitForIdle()
        return viewModel
    }

    private fun sheetCount() = rule.onAllNodes(hasTestTag(AppUpdateTags.Sheet)).fetchSemanticsNodes().size

    private fun size() = Formatter.formatShortFileSize(rule.activity, SIZE_25_MB)

    private fun scrollToUpdateRow() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
    }

    @Test
    fun sheetShowsTitleInstalledLineNotesAndTheButton() {
        showSheet()

        rule.onNodeWithText("Tessera 0.18.0").assertIsDisplayed()
        rule.onNodeWithText("Installed 0.17.1 · Size ${size()}").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Notes).assertIsDisplayed()
        rule.onNodeWithText("What's new").assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()
        rule.onNodeWithText("Download and install").assertIsDisplayed()
    }

    @Test
    fun sheetShowsNoRawMarkdownAndNoInstallSection() {
        showSheet()

        rule.onAllNodesWithText("**", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("## ", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("`", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("below and open it", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("Install").assertCountEquals(0)
    }

    @Test
    fun sheetMarksEveryBulletOfTheRelease() {
        showSheet()

        rule.onAllNodesWithText("•").assertCountEquals(9)
    }

    @Test
    fun emptyBodyKeepsTheButtonAndDropsTheList() {
        showSheet(available(notes = ""))

        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()
        assertEquals(0, rule.onAllNodes(hasTestTag(AppUpdateTags.Notes)).fetchSemanticsNodes().size)
    }

    @Test
    fun bodyOfOnlyTheInstallSectionKeepsTheButtonAndDropsTheList() {
        showSheet(available(notes = "## Install\nDownload it\n- one\n- two\n"))

        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()
        assertEquals(0, rule.onAllNodes(hasTestTag(AppUpdateTags.Notes)).fetchSemanticsNodes().size)
    }

    private fun longBody() = List(5) { ReleaseFixtures.V0_17_1_BODY }.joinToString("\n\n")

    private fun assertButtonStaysAndListScrolls() {
        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()

        rule.onAllNodes(hasText(lastBulletOfV0171, substring = true)).onLast().performScrollTo()
        rule.waitForIdle()

        rule.onAllNodes(hasText(lastBulletOfV0171, substring = true)).onLast().assertIsDisplayed()
        rule.onNodeWithTag(AppUpdateTags.Download).assertIsDisplayed()
    }

    @Test
    fun buttonStaysVisibleAndLongListScrollsToItsLastItem() {
        showSheet(available(notes = longBody()))

        assertButtonStaysAndListScrolls()
    }

    @Test
    fun buttonStaysVisibleAndLongListScrollsToItsLastItemInTheClassicDesign() {
        showSheet(available(notes = longBody()), classic = true)

        assertButtonStaysAndListScrolls()
    }

    @Test
    fun buttonStaysVisibleAndLongListScrollsToItsLastItemAtLargeFont() {
        showSheet(available(notes = longBody()), fontScale = 1.3f)

        assertButtonStaysAndListScrolls()
    }

    @Test
    fun downloadButtonCallsStartDownload() {
        var calls = 0
        showSheet(onDownload = { calls++ })

        rule.onNodeWithTag(AppUpdateTags.Download).performClick()

        assertEquals(1, calls)
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
    fun russianTextsFollowTheLocaleWhileNotesStayEnglish() {
        showSheet()

        rule.onNodeWithText("Tessera 0.18.0").assertIsDisplayed()
        rule.onNodeWithText("Установлена 0.17.1 · Размер ${size()}").assertIsDisplayed()
        rule.onNodeWithText("Скачать и установить").assertIsDisplayed()
        rule.onNodeWithText("What's new").assertIsDisplayed()
    }

    @Test
    fun tapOnTheSettingsRowOpensTheSheet() {
        val repository = FakeAppUpdateRepository(available())
        showSettingsWithHost(repository)
        scrollToUpdateRow()

        rule.onNodeWithTag(AppUpdateTags.Row).performClick()
        rule.waitForIdle()

        assertEquals(1, sheetCount())
        rule.onNodeWithText("Download and install").assertIsDisplayed()
    }

    @Test
    fun twoQuickTapsOnTheSettingsRowOpenOneSheet() {
        val repository = FakeAppUpdateRepository(available())
        showSettingsWithHost(repository)
        scrollToUpdateRow()

        rule.onNodeWithTag(AppUpdateTags.Row).performClick()
        rule.onNodeWithTag(AppUpdateTags.Row).performClick()
        rule.waitForIdle()

        assertEquals(1, sheetCount())
        assertEquals(listOf(true), repository.sheetCalls)
    }

    @Test
    fun sheetStaysClosedWithoutATap() {
        showSettingsWithHost(FakeAppUpdateRepository(available()))

        assertEquals(0, sheetCount())
    }
}
