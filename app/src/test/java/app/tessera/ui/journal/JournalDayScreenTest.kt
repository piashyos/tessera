package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.center
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.drawToBitmap
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalDayScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { JournalHost(rule) }

    private fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    private fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun blockHeight(): Float = bounds(JournalDayTags.Block).height

    private fun pressBack() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun openDay(date: LocalDate = dec(13), classic: Boolean = false, content: JournalState.Content = journalContent(days = sampleDays())) {
        rule.mainClock.autoAdvance = false
        host.show(content, classic = classic)
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(date)).performClick()
        frame(2)
        settle()
    }

    private fun stripDay(date: LocalDate, today: LocalDate = JournalToday): SemanticsNodeInteraction =
        rule.onNode(
            hasContentDescription(formatJournalDate(date, today, java.util.Locale.ENGLISH), substring = true) and
                hasAnyAncestor(hasTestTag(JournalDayTags.Strip)),
        )

    @Test fun backCollapsesTheMonthFirstAndThenClosesTheScreen() {
        openDay()
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        assertTrue(host.layer.hasInnerLayers)
        assertTrue(blockHeight() > collapsed + 1f)

        pressBack()
        settle()
        assertEquals(dec(13), host.layer.openDay)
        assertFalse(host.layer.hasInnerLayers)
        assertEquals(collapsed, blockHeight(), 2f)
        assertEquals(1f, host.layer.progress, 0f)

        pressBack()
        settle()
        assertNull(host.layer.openDay)
    }

    @Test fun theHeaderArrowClosesTheScreenInOneTapAndTheMonthLeavesWithIt() {
        openDay()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        assertTrue(host.layer.hasInnerLayers)
        rule.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag(JournalDayTags.Header))).performClick()
        frame(3)
        assertNotNull(host.layer.openDay)
        assertTrue("the screen must be closing: ${host.layer.progress}", host.layer.progress in 0.01f..0.99f)
        rule.onNodeWithTag(JournalDayTags.Month).assertExists()
        assertTrue(bounds(JournalDayTags.Month).height > 0f)
        settle()
        assertNull(host.layer.openDay)
        assertFalse(host.layer.hasInnerLayers)
    }

    @Test fun aVerticalDragOnTheStripNeverClosesTheScreen() {
        openDay()
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            swipe(start = center, end = center + Offset(0f, 0.3f * 812f * 3f), durationMillis = 400)
        }
        settle()
        assertEquals(dec(13), host.layer.openDay)
        assertEquals(0f, host.layer.dragY, 0f)
        assertTrue("the month must be open: ${blockHeight()}", blockHeight() > collapsed + 1f)
        assertTrue(host.layer.hasInnerLayers)
    }

    @Test fun aVerticalDragOnTheHeaderNeverExpandsTheMonth() {
        openDay()
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, 30f)) }
        }
        frame()
        assertTrue(host.layer.dragY > 0f)
        val scale = bounds(JournalDayTags.Block).width / 375f / 3f
        assertEquals(collapsed, blockHeight() / scale, 2f)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            repeat(10) { moveBy(Offset(0f, 60f)) }
            up()
        }
        settle()
        assertNull(host.layer.openDay)
    }

    private fun fingerSlide(dxDp: Float, dyDp: Float, steps: Int, frameMs: Long, holdMs: Long = 0L) {
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            val d = density
            down(Offset(40f * d, centerY))
            repeat(steps) { moveBy(Offset(dxDp * d / steps, dyDp * d / steps), delayMillis = frameMs) }
            if (holdMs > 0L) advanceEventTime(holdMs)
            up()
        }
    }

    private fun stripWidthDp(): Float = bounds(JournalDayTags.Strip).width / rule.density.density

    private fun shortSlideOnTheStrip(angleDegrees: Double, holdMs: Long): LocalDate? {
        openDay(JournalToday)
        val collapsed = blockHeight()
        val dx = stripWidthDp() * 0.4f
        val dy = (dx * Math.tan(Math.toRadians(angleDegrees))).toFloat()
        fingerSlide(dx, dy, steps = 15, frameMs = 16, holdMs = holdMs)
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        return host.layer.openDay
    }

    @Test fun aShortThirtyDegreeSlideUnderHalfAPagePagesTheWeek() {
        assertEquals(dec(7), shortSlideOnTheStrip(30.0, holdMs = 0L))
    }

    @Test fun aShortThirtyDegreeSlideWithAPauseBeforeTheLiftStillLeavesTheWeekAndTheMonthSane() {
        val day = shortSlideOnTheStrip(30.0, holdMs = 120L)
        assertTrue("week must be either paged or kept whole: $day", day == dec(7) || day == JournalToday)
    }

    @Test fun aShortElevenDegreeSlideUnderHalfAPagePagesTheWeek() {
        assertEquals(dec(7), shortSlideOnTheStrip(11.0, holdMs = 0L))
    }

    @Test fun aThirtyDegreeFingerSlideOnTheStripPagesTheWeekAndLeavesTheMonthClosed() {
        openDay(JournalToday)
        val collapsed = blockHeight()
        fingerSlide(200f, 115f, steps = 15, frameMs = 16)
        settle()
        assertEquals(dec(7), host.layer.openDay)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun anElevenDegreeFingerSlideOnTheStripPagesTheWeekAndLeavesTheMonthClosed() {
        openDay(JournalToday)
        val collapsed = blockHeight()
        fingerSlide(200f, 39f, steps = 15, frameMs = 16)
        settle()
        assertEquals(dec(7), host.layer.openDay)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun aThirtyDegreeFingerSlideAfterTheMonthOpenedAndFoldedStillPagesTheWeek() {
        openDay(JournalToday)
        val collapsed = blockHeight()
        fingerSlide(120f, 208f, steps = 40, frameMs = 24)
        settle()
        assertTrue("month must open: ${blockHeight()}", blockHeight() > collapsed + 1f)
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        fingerSlide(200f, 115f, steps = 15, frameMs = 16)
        settle()
        assertEquals(dec(7), host.layer.openDay)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun aSixtyDegreeFingerSlideOnTheStripOpensTheMonthAndKeepsTheWeek() {
        openDay(JournalToday)
        val collapsed = blockHeight()
        fingerSlide(120f, 208f, steps = 40, frameMs = 24)
        settle()
        assertEquals(JournalToday, host.layer.openDay)
        assertTrue("month must open: ${blockHeight()}", blockHeight() > collapsed + 1f)
    }

    @Test fun aSteepDiagonalOnTheStripOpensTheMonthWithoutChangingTheWeek() {
        openDay(dec(13))
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            swipe(start = center, end = center + Offset(242f, 420f), durationMillis = 120)
        }
        settle()
        assertEquals(dec(13), host.layer.openDay)
        assertTrue("month must open: ${blockHeight()}", blockHeight() > collapsed + 1f)
    }

    @Test fun aShallowDiagonalOnTheStripPagesTheWeekWithoutOpeningTheMonth() {
        openDay(dec(13))
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            swipe(start = center - Offset(420f, 0f), end = center + Offset(0f, 242f), durationMillis = 120)
        }
        settle()
        assertEquals(dec(6), host.layer.openDay)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun tappingADayInTheStripChangesTheOpenDay() {
        openDay()
        stripDay(dec(11)).performClick()
        settle()
        assertEquals(dec(11), host.layer.openDay)
        stripDay(dec(11)).assertIsSelected()
    }

    @Test fun theTodayButtonPutsTheStripOnTheCurrentWeekAtOnce() {
        openDay(dec(8))
        assertEquals(dec(8), host.layer.openDay)
        rule.onNodeWithTag(JournalDayTags.TodayButton).performClick()
        frame(2)
        assertEquals(JournalToday, host.layer.openDay)
        stripDay(JournalToday).assertIsSelected()
        stripDay(dec(15)).assertIsNotEnabled()
        settle()
        assertEquals(JournalToday, host.layer.openDay)
    }

    @Test fun pickingADayInTheMonthIsNotShiftedByTheWeekRule() {
        openDay()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        rule.onNode(hasContentDescription("Previous month")).performClick()
        settle()
        rule.onNode(
            hasContentDescription("Wednesday, November 11", substring = true) and hasAnyAncestor(hasTestTag(JournalDayTags.Month)),
        ).performClick()
        settle()
        assertEquals(LocalDate.of(2026, 11, 11), host.layer.openDay)
        assertFalse(host.layer.hasInnerLayers)
    }

    @Test fun afterMidnightTheOpenDayBecomesYesterdayAndTheNextDayIsSelectable() {
        openDay(JournalToday)
        rule.onNode(hasText("Today") and hasAnyAncestor(hasTestTag(JournalDayTags.Header))).assertExists()
        stripDay(dec(15)).assertIsNotEnabled()
        host.update(journalContent(days = sampleDays(), today = dec(15)))
        frame(3)
        settle()
        assertEquals(JournalToday, host.layer.openDay)
        rule.onNode(hasText("Yesterday") and hasAnyAncestor(hasTestTag(JournalDayTags.Header))).assertExists()
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertExists()
        stripDay(dec(15), dec(15)).assertIsEnabled()
    }

    private fun recreate(tester: StateRestorationTester) {
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(3)
    }

    private fun restorableScreen(keepMonthInViewModel: Boolean): Pair<StateRestorationTester, () -> JournalDayLayerState> {
        rule.mainClock.autoAdvance = false
        val tester = StateRestorationTester(rule)
        lateinit var layer: JournalDayLayerState
        val content = journalContent(days = sampleDays())
        var viewModelMonthExpanded = false
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    if (keepMonthInViewModel) {
                        JournalScreen(
                            state = content,
                            onBack = {},
                            onToggleViewMode = {},
                            layer = layer,
                            monthExpanded = viewModelMonthExpanded,
                            onMonthExpandedChange = { viewModelMonthExpanded = it },
                        )
                    } else {
                        JournalScreen(state = content, onBack = {}, onToggleViewMode = {}, layer = layer)
                    }
                }
            }
        }
        return tester to { layer }
    }

    @Test fun afterProcessDeathTheOpenDayIsKeptAndTheMonthIsCollapsed() {
        val (tester, layerOf) = restorableScreen(keepMonthInViewModel = false)
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        settle()
        stripDay(dec(11)).performClick()
        settle()
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        assertTrue(blockHeight() > collapsed + 1f)

        recreate(tester)
        settle()

        assertEquals(dec(11), layerOf().openDay)
        assertEquals(1f, layerOf().progress, 0f)
        assertEquals(collapsed, blockHeight(), 2f)
        assertFalse(layerOf().hasInnerLayers)
        rule.onAllNodes(hasTestTag(JournalDayTags.Month)).assertCountEquals(0)
        stripDay(dec(11)).assertIsSelected()
    }

    @Test fun theOpenDayAndTheExpandedMonthSurviveRecreation() {
        val (tester, layerOf) = restorableScreen(keepMonthInViewModel = true)
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        settle()
        stripDay(dec(11)).performClick()
        settle()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        val expanded = blockHeight()
        assertEquals(dec(11), layerOf().openDay)

        recreate(tester)
        settle()

        assertEquals(dec(11), layerOf().openDay)
        assertEquals(1f, layerOf().progress, 0f)
        assertEquals(expanded, blockHeight(), 2f)
        assertTrue(layerOf().hasInnerLayers)
        stripDayOrMonth(dec(11))
    }

    private fun stripDayOrMonth(date: LocalDate) {
        rule.onNode(
            hasContentDescription(formatJournalDate(date, JournalToday, java.util.Locale.ENGLISH), substring = true) and
                hasAnyAncestor(hasTestTag(JournalDayTags.Month)),
        ).assertIsSelected()
    }

    private fun backdropBitmapSum(): Long {
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        var sum = 0L
        for (x in 0 until bitmap.width step 7) for (y in 0 until bitmap.height step 7) {
            val c = bitmap.getPixel(x, y)
            sum += (c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)
        }
        return sum
    }

    @Test fun tesseraDayLayerPaintsTheSkinGradientAndClassicDoesNot() {
        openDay()
        val plain = backdropBitmapSum()
        host.backdrop = JournalBackdrop(ThemeMode.LIGHT, false, true, 0.5f, 1, true, false)
        sync()
        frame(3)
        assertTrue("the gradient and grain must show on the day layer", backdropBitmapSum() != plain)
    }

    @Test fun classicDayLayerIgnoresTheBackdrop() {
        openDay(classic = true)
        val plain = backdropBitmapSum()
        host.backdrop = JournalBackdrop(ThemeMode.LIGHT, false, true, 0.5f, 1, true, false)
        sync()
        frame(3)
        assertEquals(plain, backdropBitmapSum())
    }

    @Test fun theBackdropDoesNotTouchTheOpeningTransitionWhenItIsOff() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays()))
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(4)
        assertNotNull(host.layer.openDay)
        assertTrue(host.layer.progress in 0.01f..0.99f)
    }
}
