package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.core.view.drawToBitmap
import app.tessera.core.ui.components.WeekStripTags
import java.time.LocalDate
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class JournalDayBodyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { DayBodyHost(rule) }

    private fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    private fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
    }

    private fun slotLeft(tag: String): Float = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun blockHeight(): Float = bounds(JournalDayTags.Block).height

    private fun show(
        date: LocalDate = dec(14),
        withProbe: Boolean = false,
        fontScale: Float = 1f,
    ) {
        rule.mainClock.autoAdvance = false
        host.show(initialDate = date, withProbe = withProbe, fontScale = fontScale)
        frame(3)
    }

    private fun stripDay(date: LocalDate, today: LocalDate = JournalToday): SemanticsNodeInteraction =
        rule.onNode(
            hasContentDescription(formatJournalDate(date, today, java.util.Locale.ENGLISH), substring = true) and
                hasAnyAncestor(hasTestTag(JournalDayTags.Strip)),
        )

    private fun monthDay(date: LocalDate, today: LocalDate = JournalToday): SemanticsNodeInteraction =
        rule.onNode(
            hasContentDescription(formatJournalDate(date, today, java.util.Locale.ENGLISH), substring = true) and
                hasAnyAncestor(hasTestTag(JournalDayTags.Month)),
        )

    private fun expandWithHandle() {
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
    }

    private fun regionSum(rect: Rect): Long {
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        var sum = 0L
        for (x in rect.left.toInt() until rect.right.toInt()) {
            for (y in rect.top.toInt() until rect.bottom.toInt()) {
                val color = bitmap.getPixel(x, y)
                sum += (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)
            }
        }
        return sum
    }

    private fun pressBack() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    @Test fun theMonthOpensOnTheMonthOfTheDayPagedToInTheStrip() {
        show(dec(2))
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeRight() }
        settle()
        assertEquals(LocalDate.of(2026, 11, 25), host.date)
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        frame()
        rule.onAllNodes(hasText("November 2026"), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("December 2026"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun todayWhileTheMonthShowsNovemberPutsTheMonthOnTheSelectedDay() {
        show(dec(2))
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeRight() }
        settle()
        expandWithHandle()
        rule.onAllNodes(hasText("November 2026"), useUnmergedTree = true).assertCountEquals(1)
        host.set { date = today }
        settle()
        monthDay(JournalToday).assertIsSelected()
        rule.onAllNodes(hasText("December 2026"), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("November 2026"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun swipingTheStripBackSelectsTheSameWeekdayAWeekEarlier() {
        show(dec(9))
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeRight() }
        settle()
        assertEquals(listOf(dec(2)), host.changes)
        assertEquals(dec(2), host.date)
    }

    @Test fun swipingForwardOntoTheCurrentWeekSelectsTodayWhenTheWeekdayIsInTheFuture() {
        show(dec(11))
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeRight() }
        settle()
        assertEquals(dec(4), host.date)
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeLeft() }
        settle()
        assertEquals(dec(11), host.date)
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeLeft() }
        settle()
        assertEquals(JournalToday, host.date)
        assertEquals(listOf(dec(4), dec(11), JournalToday), host.changes)
    }

    @Test fun swipingForwardOnTheCurrentWeekDoesNothing() {
        show(JournalToday)
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { swipeLeft() }
        settle()
        assertTrue(host.changes.isEmpty())
        assertEquals(JournalToday, host.date)
    }

    @Test fun selectingTodayFromOutsideMovesTheStripWithoutTheWeekRuleOrPaging() {
        show(dec(2))
        host.set { date = today }
        frame(2)
        stripDay(JournalToday).assertIsSelected()
        settle()
        assertTrue("the strip must not report a user paging: ${host.changes}", host.changes.isEmpty())
        assertEquals(JournalToday, host.date)
    }

    @Test fun tappingADayInTheStripSelectsExactlyThatDay() {
        show(dec(9))
        stripDay(dec(10)).performClick()
        settle()
        assertEquals(listOf(dec(10)), host.changes)
        stripDay(dec(10)).assertIsSelected()
    }

    @Test fun futureDaysAreNotClickableAndTheSelectedOneIsAnnounced() {
        show(dec(14))
        stripDay(dec(15)).assertIsNotEnabled()
        stripDay(dec(14)).assertIsSelected()
        stripDay(dec(14)).assertIsEnabled()
    }

    @Test fun dayDescriptionsCarryTheFullDateAndTheEntryCount() {
        show(dec(14))
        rule.onNode(hasContentDescription("Monday, December 14, 3 entries") and hasAnyAncestor(hasTestTag(JournalDayTags.Strip))).assertExists()
        rule.onNode(hasContentDescription("Thursday, December 17, no entries") and hasAnyAncestor(hasTestTag(JournalDayTags.Strip))).assertExists()
        host.set { date = dec(11) }
        frame(3)
        rule.onNode(hasContentDescription("Friday, December 11, 1 entry") and hasAnyAncestor(hasTestTag(JournalDayTags.Strip))).assertExists()
    }

    @Test fun theDotShowsOnlyOnDaysWithEntries() {
        show(dec(9))
        settle()
        val withEntries = regionSum(bounds(WeekStripTags.dot(dec(11))))
        val without = regionSum(bounds(WeekStripTags.dot(dec(10))))
        assertNotEquals(withEntries, without)
    }

    @Test fun theSelectionMarkMovesAcrossTheStripOnAnIntermediateFrame() {
        show(dec(9))
        val from = bounds(WeekStripTags.Pill)
        stripDay(dec(11)).performClick()
        frame(3)
        val middle = bounds(WeekStripTags.Pill)
        settle()
        val to = bounds(WeekStripTags.Pill)
        assertTrue("pill $from -> $middle -> $to", middle.left > from.left && middle.left < to.left)
    }

    @Test fun anEarlierDaySlidesInFromTheLeftAndALaterOneFromTheRight() {
        show(dec(9))
        host.set { date = dec(3) }
        frame(3)
        val old = slotLeft(JournalDayTags.slot(dec(9)))
        val new = slotLeft(JournalDayTags.slot(dec(3)))
        assertTrue("earlier day must be to the left: $new $old", new < old)
        assertTrue("earlier day enters from the left edge: $new", new < 0f)
        assertTrue("old day leaves to the right: $old", old > 0f)
        settle()
        rule.onAllNodes(hasTestTag(JournalDayTags.slot(dec(9)))).assertCountEquals(0)
        host.set { date = dec(10) }
        frame(3)
        val leaving = slotLeft(JournalDayTags.slot(dec(3)))
        val entering = slotLeft(JournalDayTags.slot(dec(10)))
        assertTrue("later day must be to the right: $entering $leaving", entering > leaving)
        assertTrue(entering > 0f)
        assertTrue(leaving < 0f)
    }

    @Test fun theMonthGrowsBetweenTheStripAndTheMonthOnAnIntermediateFrame() {
        show()
        val collapsed = blockHeight()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        frame(3)
        val middle = blockHeight()
        settle()
        val expanded = blockHeight()
        assertTrue("$collapsed < $middle < $expanded", middle > collapsed + 1f && middle < expanded - 1f)
        assertEquals(collapsed + host.state.distancePx, expanded, 2f)
    }

    @Test fun theSlotMovesDownWithTheMonth() {
        show()
        val top = bounds(JournalDayTags.Slot).top
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        frame(3)
        val middle = bounds(JournalDayTags.Slot).top
        settle()
        val expanded = bounds(JournalDayTags.Slot).top
        assertTrue("$top < $middle < $expanded", middle > top + 1f && middle < expanded - 1f)
        assertEquals(bounds(JournalDayTags.Block).bottom, expanded, 2f)
    }

    @Test fun theHandleDescribesTheNextAction() {
        show()
        rule.onNode(hasContentDescription("Show month")).assertExists()
        expandWithHandle()
        rule.onNode(hasContentDescription("Hide month")).assertExists()
        expandWithHandle()
        rule.onNode(hasContentDescription("Show month")).assertExists()
    }

    @Test fun dragDownFollowsTheFingerAndReleasingBeforeHalfwayCollapsesBack() {
        show()
        val collapsed = blockHeight()
        val distance = host.state.distancePx
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, distance * 0.05f)) }
        }
        frame()
        val middle = blockHeight()
        assertTrue("$collapsed < $middle < ${collapsed + distance}", middle > collapsed + 1f && middle < collapsed + distance - 1f)
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput { up() }
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        assertFalse(host.state.monthTargetExpanded)
    }

    @Test fun dragDownPastHalfwayExpandsTheMonthOnRelease() {
        show()
        val collapsed = blockHeight()
        val distance = host.state.distancePx
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, distance * 0.07f)) }
            up()
        }
        settle()
        assertEquals(collapsed + distance, blockHeight(), 2f)
        assertTrue(host.state.monthTargetExpanded)
    }

    private fun quarterFlingDown(holdMillis: Long): Float {
        show()
        val collapsed = blockHeight()
        val distance = host.state.distancePx
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, distance * 0.25f / 4f), delayMillis = 10) }
            if (holdMillis > 0L) advanceEventTime(holdMillis)
            up()
        }
        settle()
        return collapsed
    }

    @Test fun aQuarterFlingDownThenAHundredMillisecondsOfStillnessFoldsTheMonthBack() {
        val collapsed = quarterFlingDown(100L)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun aQuarterFlingDownWithoutAPauseExpandsTheMonth() {
        val collapsed = quarterFlingDown(0L)
        assertTrue(blockHeight() > collapsed + 10f)
    }

    @Test fun aFastShortFlingDownExpandsTheMonth() {
        show()
        val collapsed = blockHeight()
        val distance = host.state.distancePx
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            swipe(start = center, end = center + Offset(0f, distance * 0.3f), durationMillis = 50)
        }
        settle()
        assertEquals(collapsed + distance, blockHeight(), 2f)
    }

    @Test fun aSlowShortDragDownDoesNotExpandTheMonth() {
        show()
        val collapsed = blockHeight()
        val distance = host.state.distancePx
        rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
            swipe(start = center, end = center + Offset(0f, distance * 0.3f), durationMillis = 1_500)
        }
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun theMonthShowsTheSelectedMonthAndOnlyThenTheStripIsGone() {
        show()
        rule.onAllNodes(hasTestTag(JournalDayTags.Month)).assertCountEquals(0)
        expandWithHandle()
        rule.onAllNodes(hasTestTag(JournalDayTags.Month)).assertCountEquals(1)
        monthDay(dec(14)).assertExists()
        monthDay(dec(14)).assertIsSelected()
        monthDay(dec(15)).assertIsNotEnabled()
    }

    @Test fun tappingAPastDayInTheMonthSelectsItAndCollapsesToItsWeek() {
        show()
        expandWithHandle()
        rule.onNode(hasContentDescription("Previous month")).performClick()
        settle()
        monthDay(LocalDate.of(2026, 11, 3)).performClick()
        settle()
        assertEquals(listOf(LocalDate.of(2026, 11, 3)), host.changes)
        assertFalse(host.state.monthTargetExpanded)
        stripDay(LocalDate.of(2026, 11, 3)).assertIsSelected()
    }

    @Test fun theMonthCollapsesByTheHandle() {
        show()
        val collapsed = blockHeight()
        expandWithHandle()
        expandWithHandle()
        assertEquals(collapsed, blockHeight(), 2f)
    }

    @Test fun theMonthCollapsesBySwipingUpOnIt() {
        show()
        val collapsed = blockHeight()
        expandWithHandle()
        rule.onNodeWithTag(JournalDayTags.Month).performTouchInput { swipeUp() }
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        assertTrue(host.changes.isEmpty())
    }

    @Test fun theMonthCollapsesByBackAndTheInnerLayerFlagFollows() {
        show()
        val collapsed = blockHeight()
        expandWithHandle()
        frame()
        assertTrue(host.innerLayers)
        pressBack()
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        assertFalse(host.innerLayers)
        assertTrue(host.changes.isEmpty())
    }

    @Test fun theMonthCollapsesByATouchOnTheVisibleSlotAndTheSlotDoesNotReact() {
        show(withProbe = true)
        val collapsed = blockHeight()
        expandWithHandle()
        rule.onNodeWithTag(JournalDayTags.SlotBlocker).performClick()
        settle()
        assertEquals(collapsed, blockHeight(), 2f)
        assertEquals(0, host.probeClicks)
        rule.onNodeWithTag(ProbeTag).performClick()
        assertEquals(1, host.probeClicks)
    }

    @Test fun aSwipeOverTheVisibleSlotCollapsesTheMonthAndNeverReachesTheSlot() {
        show(withProbe = true)
        val collapsed = blockHeight()
        expandWithHandle()
        rule.onNodeWithTag(ProbeTag).performTouchInput { swipeUp() }
        settle()
        assertEquals(0, host.probeClicks)
        assertEquals(collapsed, blockHeight(), 2f)
        assertTrue(host.changes.isEmpty())
    }

    @Test fun revealingHalfTheStripGivesHalfTheHeightAndTheSlotStartsRightBelow() {
        show()
        val full = blockHeight()
        val slotTop = bounds(JournalDayTags.Slot).top
        rule.runOnUiThread { host.scope.launch { host.state.snapStripReveal(0.5f) } }
        frame(2)
        assertEquals(full / 2f, blockHeight(), density(1f))
        assertEquals(bounds(JournalDayTags.Block).bottom, bounds(JournalDayTags.Slot).top, 1f)
        assertTrue(bounds(JournalDayTags.Slot).top < slotTop)
    }

    @Test fun theStripRevealAnimatesAndTheSlotFollowsInTheSameFrame() {
        show()
        val full = blockHeight()
        rule.runOnUiThread { host.scope.launch { host.state.animateStripReveal(0f) } }
        repeat(8) {
            frame()
            val block = bounds(JournalDayTags.Block)
            assertEquals(block.bottom, bounds(JournalDayTags.Slot).top, 1f)
        }
        val middle = blockHeight()
        assertTrue("$middle must be between 0 and $full", middle > 1f && middle < full - 1f)
        settle()
        rule.onAllNodes(hasTestTag(JournalDayTags.Block)).assertCountEquals(0)
        rule.onAllNodes(hasTestTag(JournalDayTags.Strip)).assertCountEquals(0)
        rule.onAllNodes(hasTestTag(JournalDayTags.Handle)).assertCountEquals(0)
    }

    @Test fun midnightMakesTheNextDayTodayAndSelectableWhileTheOpenDayStays() {
        show(dec(14))
        stripDay(dec(15)).assertIsNotEnabled()
        host.set { today = dec(15) }
        frame(2)
        stripDay(dec(15), dec(15)).assertIsEnabled()
        assertEquals(dec(14), host.date)
        stripDay(dec(14), dec(15)).assertIsSelected()
        assertTrue(host.changes.isEmpty())
    }

    private fun recreatedBody(keepExpandedOutside: Boolean): Pair<Float, Float> {
        rule.mainClock.autoAdvance = false
        val tester = StateRestorationTester(rule)
        var kept = false
        tester.setContent {
            app.tessera.core.ui.theme.TesseraTheme(darkTheme = false, dynamicColor = false) {
                val state = if (keepExpandedOutside) {
                    rememberJournalDayBodyState(initialExpanded = kept, onExpandedChange = { kept = it })
                } else {
                    rememberJournalDayBodyState()
                }
                JournalDayBody(
                    date = dec(14),
                    today = JournalToday,
                    byDate = emptyMap(),
                    onDateChange = {},
                    state = state,
                )
            }
        }
        frame(3)
        val collapsed = blockHeight()
        expandWithHandle()
        val expanded = blockHeight()
        assertTrue(expanded > collapsed + 1f)
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(3)
        settle()
        return collapsed to expanded
    }

    @Test fun anExpandedMonthSurvivesRecreationWhenItsFlagLivesOutsideTheComposition() {
        val (_, expanded) = recreatedBody(keepExpandedOutside = true)
        assertEquals(expanded, blockHeight(), 2f)
    }

    @Test fun anExpandedMonthIsCollapsedAfterRecreationWithoutAnOutsideFlag() {
        val (collapsed, _) = recreatedBody(keepExpandedOutside = false)
        assertEquals(collapsed, blockHeight(), 2f)
    }

    private fun density(dp: Float): Float = dp * rule.activity.resources.displayMetrics.density


    private fun LocalDate.withMonth(month: Int): LocalDate = LocalDate.of(2026, month, dayOfMonth)
}
