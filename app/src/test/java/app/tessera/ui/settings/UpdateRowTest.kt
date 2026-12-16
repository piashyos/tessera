package app.tessera.ui.settings

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure
import app.tessera.ui.settings.components.SettingsGroup
import app.tessera.ui.settings.components.UpdateRow
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.SIZE_25_MB
import app.tessera.ui.update.available
import app.tessera.ui.update.downloading
import app.tessera.ui.update.testRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MarkerTag = "marker"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class UpdateRowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf<AppUpdateState>(AppUpdateState.None)

    private fun show(
        initial: AppUpdateState,
        classic: Boolean = false,
        fontScale: Float? = null,
        onOpen: () -> Unit = {},
    ) {
        state.value = initial
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(
                LocalDensity provides provided,
                LocalAppUpdate provides AppUpdateUi(state.value, onOpen),
            ) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                    Surface(Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
                }
            }
        }
    }

    private fun scrollToRow() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
    }

    private fun sizeText() = Formatter.formatShortFileSize(rule.activity, SIZE_25_MB)

    private fun subtitleAvailable() = "Tessera 0.18.0 · ${sizeText()}"

    private fun ringCount() =
        rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and hasAnyAncestor(hasTestTag(AppUpdateTags.Row)),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().size

    private fun ringRange() =
        rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and hasAnyAncestor(hasTestTag(AppUpdateTags.Row)),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().single().config[SemanticsProperties.ProgressBarRangeInfo]

    private fun frames(count: Int) = repeat(count) {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    private fun rowHeight(): Int {
        scrollToRow()
        return rule.onNodeWithTag(AppUpdateTags.Row).fetchSemanticsNode().size.height
    }

    private fun appearanceHeight(): Int {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(UiTestTags.SettingsAppearanceRow))
        return rule.onNodeWithTag(UiTestTags.SettingsAppearanceRow).fetchSemanticsNode().size.height
    }

    @Test
    fun rowShowsTitleAndSubtitleOfTheAvailableRelease() {
        show(available())
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row).assert(hasText("Update available")).assert(hasText(subtitleAvailable()))
    }

    @Test
    fun rowHasTheSameHeightAsTheAppearanceRow() {
        show(available())

        assertEquals(appearanceHeight(), rowHeight())
    }

    @Test
    fun rowHasTheSameHeightAsTheAppearanceRowInTheClassicDesign() {
        show(available(), classic = true)

        assertEquals(appearanceHeight(), rowHeight())
    }

    @Test
    fun noUpdateMeansNoRow() {
        show(AppUpdateState.None)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(UiTestTags.SettingsLicensesRow))

        assertEquals(0, rule.onAllNodesWithTag(AppUpdateTags.Row).fetchSemanticsNodes().size)
    }

    @Test
    fun subtitleFollowsEachOfTheFiveStates() {
        val cases = listOf(
            available() to subtitleAvailable(),
            downloading(42) to "Downloading · 42%",
            AppUpdateState.Ready(testRelease(), "/x.apk") to "Ready to install",
            AppUpdateState.Failed(testRelease(), UpdateFailure.Network) to "Download failed",
            AppUpdateState.SignatureMismatch(testRelease()) to "Can’t install over this build",
        )
        show(cases.first().first)
        scrollToRow()
        cases.forEach { (case, subtitle) ->
            rule.runOnIdle { state.value = case }
            rule.waitForIdle()
            rule.onNodeWithTag(AppUpdateTags.Row).assert(hasText(subtitle))
        }
    }

    @Test
    fun ringShowsOnlyWhileDownloading() {
        show(available())
        scrollToRow()
        assertEquals(0, ringCount())

        rule.runOnIdle { state.value = downloading(42) }
        rule.waitForIdle()
        assertEquals(1, ringCount())

        rule.runOnIdle { state.value = AppUpdateState.Ready(testRelease(), "/x.apk") }
        rule.waitForIdle()
        assertEquals(0, ringCount())
    }

    @Test
    fun ringReportsTheDownloadFraction() {
        show(downloading(42))
        scrollToRow()

        assertEquals(0.42f, ringRange().current, 0.01f)
    }

    @Test
    fun verifyingFileShowsAFullRingAndOneHundredPercent() {
        show(downloading(percent = 99, verifying = true))
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row).assert(hasText("Downloading · 100%"))
        assertEquals(1f, ringRange().current, 0.001f)
    }

    @Test
    fun tapOpensTheSheetOnce() {
        var opened = 0
        show(available(), onOpen = { opened++ })
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row).performClick()

        assertEquals(1, opened)
    }

    @Test
    fun rowIsOneNodeWithClickActionAndMergedText() {
        show(available())
        scrollToRow()

        val config = rule.onNodeWithTag(AppUpdateTags.Row).fetchSemanticsNode().config
        assertTrue(SemanticsActions.OnClick in config)
        assertEquals(listOf("Update available", subtitleAvailable()), config[SemanticsProperties.Text].map { it.text })
    }

    private fun showGroup(initial: AppUpdateState, classic: Boolean = false) {
        state.value = initial
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(Modifier.fillMaxSize()) {
                    SettingsGroup {
                        androidx.compose.foundation.layout.Column {
                            UpdateRow(AppUpdateUi(state.value) {})
                            androidx.compose.foundation.layout.Box(Modifier.testTag(MarkerTag).height(10.dp))
                        }
                    }
                }
            }
        }
    }

    private fun markerTop(): Dp = rule.onNodeWithTag(MarkerTag).getUnclippedBoundsInRoot().top

    @Test
    fun rowAppearingAtAnOpenScreenGrowsFromNothing() {
        rule.mainClock.autoAdvance = false
        showGroup(AppUpdateState.None)
        frames(2)
        val collapsed = markerTop()

        rule.runOnIdle { state.value = available() }
        frames(4)
        val partial = markerTop()
        rule.mainClock.advanceTimeBy(2000)
        val full = markerTop()

        assertTrue("collapsed=$collapsed partial=$partial full=$full", collapsed < partial && partial < full)
    }

    @Test
    fun rowLeavingAnOpenScreenShrinksAwayInsteadOfJumping() {
        rule.mainClock.autoAdvance = false
        showGroup(available())
        frames(2)
        val full = markerTop()

        rule.runOnIdle { state.value = AppUpdateState.None }
        frames(4)
        val partial = markerTop()
        rule.mainClock.advanceTimeBy(2000)
        val collapsed = markerTop()

        assertTrue("collapsed=$collapsed partial=$partial full=$full", collapsed < partial && partial < full)
    }

    @Test
    fun rowOfAKnownUpdateIsFullOnTheFirstFrame() {
        rule.mainClock.autoAdvance = false
        showGroup(available())
        val firstFrame = markerTop()
        rule.mainClock.advanceTimeBy(2000)

        assertEquals(firstFrame, markerTop())
    }

    @Test
    fun rowOfAKnownUpdateIsFullOnTheFirstFrameInTheClassicDesign() {
        rule.mainClock.autoAdvance = false
        showGroup(available(), classic = true)
        val firstFrame = markerTop()
        rule.mainClock.advanceTimeBy(2000)

        assertEquals(firstFrame, markerTop())
    }

    @Test
    fun subtitleChangeCrossFadesInsteadOfSwapping() {
        rule.mainClock.autoAdvance = false
        showGroup(available())
        frames(2)

        rule.runOnIdle { state.value = AppUpdateState.Ready(testRelease(), "/x.apk") }
        frames(3)

        rule.onNode(hasText("Ready to install"), useUnmergedTree = true).assertExists()
        rule.onNode(hasText(subtitleAvailable()), useUnmergedTree = true).assertExists()
        rule.mainClock.advanceTimeBy(2000)
        rule.onNode(hasText(subtitleAvailable()), useUnmergedTree = true).assertDoesNotExist()
    }

    private fun assertNotClipped(subtitle: String) {
        scrollToRow()
        val node = rule.onNode(hasText(subtitle), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        assertTrue("height cut for \"$subtitle\"", !layout.didOverflowHeight)
        assertTrue("ellipsized \"$subtitle\"", (0 until layout.lineCount).none { layout.isLineEllipsized(it) })
        assertTrue(
            "line wider than the box for \"$subtitle\"",
            (0 until layout.lineCount).all { layout.getLineRight(it) <= layout.multiParagraph.width + 0.5f },
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun longestEnglishSubtitleWrapsAtLargeFont() {
        show(AppUpdateState.SignatureMismatch(testRelease()), fontScale = 1.3f)

        assertNotClipped("Can’t install over this build")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun downloadingSubtitleWrapsAtLargeFont() {
        show(downloading(percent = 100), fontScale = 1.3f)

        assertNotClipped("Downloading · 100%")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun longestEnglishSubtitleWrapsAtLargeFontInTheClassicDesign() {
        show(AppUpdateState.SignatureMismatch(testRelease()), classic = true, fontScale = 1.3f)

        assertNotClipped("Can’t install over this build")
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun longestRussianSubtitleWrapsAtLargeFont() {
        show(AppUpdateState.SignatureMismatch(testRelease()), fontScale = 1.3f)

        assertNotClipped("Не встанет поверх этой сборки")
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun russianDownloadingSubtitleWrapsAtLargeFont() {
        show(downloading(percent = 100), fontScale = 1.3f)

        assertNotClipped("Скачивание · 100 %")
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
    fun russianTextsFollowTheLocale() {
        show(available())
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row)
            .assert(hasText("Доступно обновление"))
            .assert(hasText("Tessera 0.18.0 · ${sizeText()}"))
    }

    @Test
    fun englishTextsFollowTheLocale() {
        show(available())
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row).assert(hasText("Update available")).assert(hasText(subtitleAvailable()))
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
    fun russianPercentUsesANonBreakingSpace() {
        show(downloading(percent = 42))
        scrollToRow()

        rule.onNodeWithTag(AppUpdateTags.Row).assert(hasText("Скачивание · 42 %"))
    }
}
