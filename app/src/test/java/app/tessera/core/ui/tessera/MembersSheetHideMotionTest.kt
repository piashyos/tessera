package app.tessera.core.ui.tessera

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.tessera.R
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.InviteUiState
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class MembersSheetHideMotionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val me = UserId("me")

    private companion object {
        const val FULL_PATH = 1169f
        const val FRAMES = 70
    }

    private var dismissed = 0
    private var invites = 0
    private var roleChanges = 0
    private var removals = 0

    private data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun deviation(place: Box) = maxOf(
            place.left - left,
            place.top - top,
            right - place.right,
            bottom - place.bottom,
        )
    }

    private data class Frame(val index: Int, val shift: Float, val height: Float?, val box: Box?, val fieldTopOnScreen: Float, val layoutHeight: Int? = null)

    private class Timeline(val frames: List<Frame>, val startCard: Float) {
        val exit = frames.firstOrNull { it.height == null || it.height < startCard - 0.5f }?.index
        val gone = frames.firstOrNull { it.height == null }?.index
        val hidden = frames.firstOrNull { it.shift >= FULL_PATH - 0.5f }?.index
        val length get() = if (exit != null && gone != null) gone - exit else null
    }

    private val defaultCandidates = listOf(
        ShareContact(UserId("bob"), "Bob Lee", "bob.lee@example.com", null, 50L),
        ShareContact(UserId("bella"), "Bella Ray", "bella@example.com", null, 40L),
    )

    private fun show(candidates: List<ShareContact> = defaultCandidates, text: String? = null) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                MembersSheet(
                    members = listOf(
                        ShareMember(me, "Me", "me@example.com", null, ShareRole.OWNER, 1L),
                        ShareMember(UserId("carol"), "Carol Diaz", "carol@example.com", null, ShareRole.EDITOR, 2L),
                    ),
                    myRole = ShareRole.OWNER,
                    currentUserId = me,
                    inviteState = InviteUiState.Idle,
                    onChangeRole = { _, _ -> roleChanges++ },
                    onRemoveMember = { removals++ },
                    onInvite = { _, _ -> invites++ },
                    onInviteInputChanged = {},
                    onDismiss = { dismissed++ },
                    inviteCandidates = candidates,
                )
            }
        }
        composeRule.waitForIdle()
        if (text == null) typeBob() else replaceText(text)
    }

    private fun replaceText(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun typeBob() {
        composeRule.onNode(hasSetTextAction()).performTextReplacement("bo")
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("bob")
        composeRule.waitForIdle()
    }

    private fun fieldTop(): Float =
        composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.top

    private fun cardNode(): SemanticsNode? =
        composeRule.onAllNodesWithTag(MembersSheetTags.SuggestionCard).fetchSemanticsNodes().firstOrNull()

    private fun screenBox(node: SemanticsNode): Box {
        val coordinates = node.layoutInfo.coordinates
        val origin = coordinates.positionOnScreen() - coordinates.positionInWindow()
        val bounds = node.boundsInWindow
        return Box(
            bounds.left + origin.x,
            bounds.top + origin.y,
            bounds.right + origin.x,
            bounds.bottom + origin.y,
        )
    }

    private fun sample(index: Int, shownTop: Float): Frame {
        val node = cardNode()
        val fieldOnScreen = screenBox(composeRule.onNode(hasSetTextAction()).fetchSemanticsNode()).top
        return Frame(index, fieldTop() - shownTop, node?.boundsInRoot?.height, node?.let(::screenBox), fieldOnScreen, node?.size?.height)
    }

    private fun record(shownTop: Float, step: (Int) -> Unit): List<Frame> = buildList {
        repeat(FRAMES) {
            step(it)
            composeRule.mainClock.advanceTimeByFrame()
            add(sample(it + 1, shownTop))
        }
    }

    private fun title() = composeRule.onNodeWithText(composeRule.activity.getString(R.string.members_title))

    private fun handle(): SemanticsNodeInteraction = composeRule.onNodeWithContentDescription("Drag handle")

    private fun pressTitle(frame: Int) {
        if (frame == 0) title().performClick()
    }

    private fun scrimTap(frame: Int) {
        if (frame == 0) composeRule.onNodeWithContentDescription("Close sheet").performClick()
    }

    private fun dragFrom(node: () -> SemanticsNodeInteraction, stepPx: Float, moveFrames: Int): (Int) -> Unit = { frame ->
        when {
            frame == 0 -> node().performTouchInput { down(center) }
            frame <= moveFrames -> node().performTouchInput { moveBy(Offset(0f, stepPx), delayMillis = 0) }
            frame == moveFrames + 1 -> node().performTouchInput { up() }
        }
    }

    private class Scenario(val reference: Timeline, val run: Timeline, val before: Frame)

    private fun scenario(title: String, trigger: (Int) -> Unit): Scenario {
        show()
        composeRule.mainClock.autoAdvance = false
        val referenceTop = fieldTop()
        val referenceStart = sample(0, referenceTop)
        assertTrue("card visible before the reference: ${referenceStart.height}", referenceStart.height != null)
        val reference = Timeline(record(referenceTop, ::pressTitle), referenceStart.height!!)
        composeRule.mainClock.autoAdvance = true
        typeBob()
        composeRule.mainClock.autoAdvance = false
        val shownTop = fieldTop()
        val before = sample(0, shownTop)
        assertTrue("card back after typing: ${before.height}", before.height != null)
        val run = Timeline(record(shownTop, trigger), before.height!!)
        print(title, reference, run, before)
        return Scenario(reference, run, before)
    }

    private fun print(title: String, reference: Timeline, run: Timeline, before: Frame) {
        fun row(f: Frame) =
            "frame=${f.index} shift=${f.shift} pct=${"%.1f".format(f.shift / FULL_PATH * 100)} h=${f.height} box=${f.box} field=${f.fieldTopOnScreen}"
        println(
            "MEASURE $title before=${before.box} startCard=${run.startCard} reference(exit=${reference.exit} gone=${reference.gone} length=${reference.length}) " +
                "run(exit=${run.exit} gone=${run.gone} hidden=${run.hidden} length=${run.length}) dismissed=$dismissed invites=$invites\n" +
                run.frames.joinToString("\n") { row(it) },
        )
    }

    private fun assertCounters(expectedDismissed: Int) {
        assertEquals(expectedDismissed, dismissed)
        assertEquals(0, invites)
        assertEquals(0, roleChanges)
        assertEquals(0, removals)
    }

    private fun assertLengthLikeReference(s: Scenario) {
        assertTrue("exit and disappearance were seen: ${s.run.exit}, ${s.run.gone}", s.run.length != null)
        assertTrue(
            "exit length ${s.run.length} frames, reference ${s.reference.length}",
            abs(s.run.length!! - s.reference.length!!) <= 1,
        )
    }

    private fun assertPlace(s: Scenario, place: Box, fromFrame: Int) {
        val tolerance = composeRule.activity.resources.displayMetrics.density
        val worst = s.run.frames
            .filter { it.index >= fromFrame && it.box != null }
            .maxByOrNull { it.box!!.deviation(place) }
        val deviation = worst?.box?.deviation(place) ?: 0f
        assertTrue(
            "card left its place by $deviation px (limit $tolerance) on frame ${worst?.index}: ${worst?.box} vs $place",
            deviation <= tolerance,
        )
    }

    @Test fun r32_1_scrim_tap_card_leaves_on_time_and_in_place() {
        val s = scenario("scrim", ::scrimTap)
        val start = s.run.frames.first { it.shift > 0f }
        val place = s.run.frames.first { it.index == start.index - 1 }.box!!
        assertTrue("exit ${s.run.exit} by start ${start.index} + 2", s.run.exit != null && s.run.exit!! <= start.index + 2)
        assertTrue("gone ${s.run.gone} by hidden ${s.run.hidden} + 4", s.run.gone != null && s.run.hidden != null && s.run.gone!! <= s.run.hidden!! + 4)
        assertLengthLikeReference(s)
        assertCounters(1)
        assertPlace(s, place, start.index - 1)
    }

    @Test fun r32_2_handle_drag_past_half_card_leaves_on_time_and_in_place() {
        val s = scenario("handle", dragFrom(::handle, 40f, 30))
        val start = s.run.frames.first { it.shift >= FULL_PATH / 2 }
        val beforeStart = s.run.frames.filter { it.index < start.index }
        assertTrue(
            "card height before the start was reduced: ${beforeStart.firstOrNull { it.height != s.run.startCard }}",
            beforeStart.all { it.height == s.run.startCard },
        )
        assertTrue("exit ${s.run.exit} by start ${start.index} + 2", s.run.exit != null && s.run.exit!! <= start.index + 2)
        assertTrue("gone ${s.run.gone} by hidden ${s.run.hidden} + 4", s.run.gone != null && s.run.hidden != null && s.run.gone!! <= s.run.hidden!! + 4)
        assertLengthLikeReference(s)
        assertCounters(1)
        assertCardPlaceBeforeStart(s, beforeStart)
        assertPlace(s, start.box!!, start.index)
    }

    private fun assertCardPlaceBeforeStart(s: Scenario, beforeStart: List<Frame>) {
        val density = composeRule.activity.resources.displayMetrics.density
        val tolerance = density
        val windowBottom = composeRule.activity.resources.displayMetrics.heightPixels - 48 * density
        val gap = s.before.fieldTopOnScreen - s.before.box!!.bottom
        val withCard = listOf(s.before) + beforeStart.filter { it.box != null }
        println(
            "PLACE gap=$gap windowLimit=$windowBottom\n" +
                withCard.joinToString("\n") { "frame=${it.index} cardBottom=${it.box!!.bottom} fieldTop=${it.fieldTopOnScreen} fieldTopMinusGap=${it.fieldTopOnScreen - gap}" },
        )
        withCard.forEach {
            assertTrue(
                "card bottom ${it.box!!.bottom} is below the field top minus the gap ${it.fieldTopOnScreen - gap} on frame ${it.index}",
                it.fieldTopOnScreen <= 0f || it.box.bottom <= it.fieldTopOnScreen - gap + tolerance,
            )
            assertTrue(
                "card bottom ${it.box.bottom} is below the window limit $windowBottom on frame ${it.index}",
                it.box.bottom <= windowBottom + tolerance,
            )
        }
        withCard.zipWithNext().forEach { (previous, current) ->
            assertTrue(
                "card bottom rose from ${previous.box!!.bottom} to ${current.box!!.bottom} on frame ${current.index}",
                current.box.bottom >= previous.box.bottom - tolerance,
            )
        }
    }

    @Test fun r25_7_title_touch_then_drag_card_leaves_at_the_touch_and_in_place() {
        val s = scenario("title-drag", dragFrom(::title, 40f, 30))
        assertTrue(
            "exit ${s.run.exit} not later than reference ${s.reference.exit} + 1",
            s.run.exit != null && s.reference.exit != null && s.run.exit!! <= s.reference.exit!! + 1,
        )
        assertLengthLikeReference(s)
        assertCounters(1)
        assertPlace(s, s.before.box!!, 1)
    }

    private fun assertNeverGrowsAndStaysAboveField(frames: List<Frame>, fromFrame: Int) {
        val tolerance = composeRule.activity.resources.displayMetrics.density
        val withCard = frames.filter { it.index >= fromFrame && it.height != null }
        withCard.zipWithNext().forEach { (a, b) ->
            assertTrue("card layout grew from ${a.layoutHeight} to ${b.layoutHeight} on frame ${b.index}", b.layoutHeight!! <= a.layoutHeight!! + tolerance)
        }
        val fieldTop = withCard.first().fieldTopOnScreen
        val low = withCard.filter { it.box!!.bottom > fieldTop + tolerance }
        assertTrue(
            "card bottom is below the field top on frame ${low.firstOrNull()?.index}: ${low.firstOrNull()?.box} field $fieldTop",
            low.isEmpty(),
        )
    }

    @Test fun leaving_rows_do_not_come_back_and_the_closing_card_does_not_grow() {
        show(candidates = defaultCandidates + listOf(
            ShareContact(UserId("boris"), "Boris Orlov", "boris@example.com", null, 30L),
            ShareContact(UserId("bruno"), "Bruno Diaz", "bruno@example.com", null, 20L),
            ShareContact(UserId("bianca"), "Bianca Fox", "bianca@example.com", null, 10L),
        ), text = "b")
        composeRule.mainClock.autoAdvance = false
        val shownTop = fieldTop()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("bo")
        val frames = mutableListOf<Frame>()
        val startHeight = sample(0, shownTop).height!!
        while (frames.size < 30 && (frames.lastOrNull()?.height ?: startHeight) > startHeight - 20f) {
            composeRule.mainClock.advanceTimeByFrame()
            frames += sample(frames.size + 1, shownTop)
        }
        assertTrue("rows started to leave: ${frames.lastOrNull()?.height} of $startHeight", frames.size < 30)
        val tapFrame = frames.size + 1
        val tapBottom = frames.last().box!!.bottom
        val leavingUids = listOf("bella", "bruno", "bianca")
        val rowHeights = mutableListOf(visibleRowHeights(leavingUids))
        composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob")).performClick()
        repeat(40) {
            composeRule.mainClock.advanceTimeByFrame()
            frames += sample(frames.size + 1, shownTop)
            rowHeights += visibleRowHeights(leavingUids)
        }
        println("MEASURE leaving tapFrame=$tapFrame\n" + frames.joinToString("\n") { "frame=${it.index} shift=${it.shift} pct=0 h=${it.height} box=${it.box} field=${it.fieldTopOnScreen} lh=${it.layoutHeight}" })
        assertNeverGrowsAndStaysAboveField(frames, tapFrame)
        val tolerance = composeRule.activity.resources.displayMetrics.density
        val risen = frames.filter { it.index >= tapFrame && it.box != null && it.box.bottom < tapBottom - tolerance }
        assertTrue(
            "card bottom rose above its place at the tap $tapBottom on frame ${risen.firstOrNull()?.index}: ${risen.firstOrNull()?.box}",
            risen.isEmpty(),
        )
        leavingUids.forEach { uid ->
            val heights = rowHeights.map { it.getValue(uid) }
            heights.zipWithNext().forEachIndexed { index, (a, b) ->
                if (a != null && b != null) {
                    assertTrue("row $uid grew from $a to $b ${index + 1} frames after the tap: $heights", b <= a + tolerance)
                }
            }
        }
    }

    private fun visibleRowHeights(uids: List<String>): Map<String, Float?> {
        val card = cardNode() ?: return uids.associateWith { null }
        val unscale = card.size.height / card.boundsInRoot.height
        return uids.associateWith { uid ->
            composeRule.onAllNodesWithTag(MembersSheetTags.suggestionRow(uid))
                .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.height?.times(unscale)
        }
    }

    @Config(sdk = [34], qualifiers = "w320dp-h360dp-port-xxhdpi", fontScale = 1.3f)
    @Test fun a_clipped_card_does_not_grow_while_the_sheet_is_dragged_away() {
        show(candidates = defaultCandidates + listOf(
            ShareContact(UserId("boris"), "Boris Orlov", "boris@example.com", null, 30L),
            ShareContact(UserId("bruno"), "Bruno Diaz", "bruno@example.com", null, 20L),
            ShareContact(UserId("bianca"), "Bianca Fox", "bianca@example.com", null, 10L),
        ), text = "b")
        composeRule.mainClock.autoAdvance = false
        val shownTop = fieldTop()
        val before = sample(0, shownTop)
        val trigger = dragFrom(::title, 40f, 30)
        val frames = buildList {
            repeat(60) {
                trigger(it)
                composeRule.mainClock.advanceTimeByFrame()
                add(sample(it + 1, shownTop))
            }
        }
        println("MEASURE clipped before=${before.box} h=${before.height} field=${before.fieldTopOnScreen}\n" + frames.joinToString("\n") { "frame=${it.index} shift=${it.shift} pct=0 h=${it.height} box=${it.box} field=${it.fieldTopOnScreen} lh=${it.layoutHeight}" })
        assertNeverGrowsAndStaysAboveField(listOf(before) + frames, 0)
    }
}
