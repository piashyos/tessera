package app.tessera.core.ui.tessera

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.sleepUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PlaceTolerancePx = 3
private const val LeavingScale = 0.98f
private const val HandleDragMs = 1_800
private const val DragHandleDescription = "Drag handle"

class SuggestionCardOutsideTapDeviceTest : SuggestionCardDeviceTest() {
    @Test
    fun n2_r25_1_tapOnTheTitleOnlyClosesTheCard() {
        cardOnBob()
        d.tapCenter(titleNode().bounds)
        awaitCardGone("R25(1): tap on the title")
        d.settle(500)
        suggestFact(name, "R25(1): ${state()}")
        assertEquals("R25(1): the text stays", "bob", d.fieldText())
        assertTrue("R25(1): the sheet stays open | ${state()}", sheetOpen())
        assertNull("R25(1): no menu opens | ${state()}", openMenuOwner())
        assertCountersUntouched("R25(1)")
        d.ensureKeyboard(name)
        d.pressDelete()
        awaitCardStill("R25(1): Backspace brings the card back")
    }

    @Test
    fun r25_2_tapOnTheFieldKeepsTheCardAndPutsTheCaretThere() {
        cardOnBob()
        val (x, y) = d.pointBetweenChars(1)
        suggestFact(name, "R25(2): tap between «b» and «o» at ($x, $y), field ${d.fieldNode()?.bounds}")
        assertCardStaysFor("R25(2): tap on the field", 1_500) { d.tapAt(x, y) }
        assertEquals("R25(2): the caret between «b» and «o» (a11y node) | ${state()}", 1..1, d.fieldSelection())
        assertEquals("R25(2): the text stays", "bob", d.fieldText())
    }

    @Test
    fun n2_r25_3_tapOnTheRoleBadgeByTheFieldClosesTheCardAndOpensTheRoleMenu() {
        cardOnBob()
        d.tapCenter(d.boundsOf(MembersSheetTags.InviteBadge) ?: error("no role badge by the field"))
        awaitCardGone("R25(3): tap on the role badge by the field")
        val menu = awaitMenuOwner("R25(3)")
        suggestFact(name, "R25(3): menu=$menu ${state()}")
        assertEquals("R25(3): the role menu of the invite opens | ${state()}", "invite", menu)
        assertEquals("R25(3): the text stays", "bob", d.fieldText())
        assertCountersUntouched("R25(3)")
    }

    @Test
    fun n2_r25_4_tapOnCarolsBadgeClosesTheCardAndOpensHerMenu() {
        val card = cardOnBob()
        val carol = badge(f.carol.uid.value)
        assertFalse("R25(4): precondition — Carol's badge $carol must not overlap the card $card", Rect.intersects(carol, card))
        d.tapCenter(carol)
        awaitCardGone("R25(4): tap on Carol's badge")
        val menu = awaitMenuOwner("R25(4)")
        suggestFact(name, "R25(4): menu=$menu ${state()}")
        assertEquals("R25(4): Carol's role menu opens | ${state()}", "carol", menu)
        assertCountersUntouched("R25(4)")
    }

    @Test
    fun n2_r25_5_tapOnInviteClosesTheCardAndInvitesTheText() {
        cardOnBob()
        d.tapCenter(d.boundsOf(MembersSheetTags.InviteButton) ?: error("no invite button"))
        awaitCardGone("R25(5): tap on «Invite»")
        d.settle(500)
        suggestFact(name, "R25(5): ${state()}")
        assertEquals("R25(5): «Invite» called once with «bob» | ${f.counters()}", listOf("bob"), f.invites.toList())
        assertTrue("R25(5): the sheet stays open", sheetOpen())
    }

    @Test
    fun r25_6_tapOnTheScrimClosesTheSheetWithTheCard() {
        val card = cardOnBob()
        val (x, y) = scrimPoint(card.top)
        suggestFact(name, "R25(6): scrim tap at ($x, $y), sheet top ${sheetTop()}, card $card")
        d.tapAt(x, y)
        d.awaitTrue("R25(6): the sheet closed", 8_000) { !sheetOpen() }
        awaitCardGone("R25(6): the card goes with the sheet")
        assertEquals("R25(6): the sheet closed once | ${f.counters()}", 1, f.sheetDismissals.get())
        assertTrue("R25(6): no invite | ${f.counters()}", f.invites.isEmpty())
    }

    @Test
    fun n2_r25_1_tapOnTheTitlesTopEdgeAboveItsTextOnlyClosesTheCard() {
        cardOnBob()
        val title = titleNode().bounds
        val y = title.top - d.dp(6f)
        suggestFact(name, "R25(1) top edge: tap at (${title.centerX()}, $y), title $title, sheet top ${sheetTop()} by pixels ${sheetTopByPixels()}")
        assertTrue("R25(1) top edge: precondition — the point lies in the title's top padding (16 dp): y=$y title=$title", y in (title.top - d.dp(16f)) until title.top)
        d.tapAt(title.centerX(), y)
        awaitCardGone("R25(1): tap on the title's top edge")
        d.settle(500)
        suggestFact(name, "R25(1) top edge: ${state()}")
        assertEquals("R25(1) top edge: the text stays", "bob", d.fieldText())
        assertTrue("R25(1) top edge: the sheet stays open | ${state()}", sheetOpen())
        assertNull("R25(1) top edge: no menu opens | ${state()}", openMenuOwner())
        assertCountersUntouched("R25(1) top edge")
    }

    @Test
    fun r32_3_scrimTapTheCardLeavesInItsPlaceWhileTheSheetGoes() {
        val card = cardOnBob()
        val (x, y) = scrimPoint(card.top)
        val what = "R32(3): scrim tap at ($x, $y)"
        var closed = false
        val watched = watchTheCard(what, "r32-3-scrim-tap", gesture = { d.tapAt(x, y) }) {
            closed = runCatching { d.awaitTrue("$what: the sheet closed", 10_000) { !sheetOpen() } }.isSuccess
        }
        assertTrue("$what: the sheet did not close within 10 s: ${watched.timeline()}", closed)
        assertTrue(
            "$what: the run does not count — no sampler frame where the sheet already moved and the card is still there: ${watched.timeline()}",
            watched.frames.any { it.card != null && watched.moved(it) > 0 },
        )
        assertTheCardStaysInItsPlace(what, watched)
        assertFalse("$what: the sheet is still open", sheetOpen())
        assertNothingInvitedChangedOrRemoved(what)
        assertTrue("$what: the screen recording is empty", watched.videoBytes > 0)
    }

    @Test
    fun r25_7_swipeDownFromTheTitleTheCardLeavesInItsPlace() {
        cardOnBob()
        val title = titleNode().bounds
        val bottom = screenHeight() - d.dp(4f)
        val what = "R25(7): swipe from the title (${title.centerX()}, ${title.centerY()}) to y=$bottom"
        val inputChangesBefore = f.inputChanges.get()
        val watched = watchTheCard(what, "r25-7-swipe-down", gesture = {
            d.shell("input swipe ${title.centerX()} ${title.centerY()} ${title.centerX()} $bottom 300")
        }) {
            runCatching { d.awaitTrue("$what: the sheet closed", 10_000) { !sheetOpen() } }
        }
        assertTheCardStaysInItsPlace(what, watched)
        assertTrue("$what: the screen recording is empty", watched.videoBytes > 0)
        assertTheSheetClosedOrCameBackWithBob(what, inputChangesBefore)
    }

    @Test
    fun r32_4_slowHandleDragPastHalfTheLeavingCardDoesNotFollowTheField() {
        cardOnBob()
        assertNotNull("R32(4): precondition — the keyboard is open | ${state()}", d.imeTop())
        val handle = d.await("R32(4): the sheet's drag handle") { d.descs(DragHandleDescription).firstOrNull() }.bounds
        val bottom = screenHeight() - d.dp(4f)
        val what = "R32(4): slow drag of the handle (${handle.centerX()}, ${handle.centerY()}) to y=$bottom in $HandleDragMs ms"
        val inputChangesBefore = f.inputChanges.get()
        val watched = watchTheCard(what, "r32-4-handle-drag", gesture = {
            d.shell("input swipe ${handle.centerX()} ${handle.centerY()} ${handle.centerX()} $bottom $HandleDragMs")
        }) {
            runCatching { d.awaitTrue("$what: the sheet closed", 10_000) { !sheetOpen() } }
        }
        val frames = watched.frames
        suggestFact(
            name,
            "$what: ms:cardScale/cardBottom/fieldTop/imeTop " + frames.take(90).joinToString(" ") { fr ->
                val scale = fr.card?.let { "%.2f".format(minOf(fr.scaleX, fr.scaleY)) } ?: "-"
                "${fr.at - watched.gestureAt}:$scale/${fr.card?.bottom ?: "-"}/${fr.field?.top ?: "-"}/${fr.imeTop ?: "-"}"
            },
        )
        val firstLeaving = frames.indexOfFirst { it.card != null && minOf(it.scaleX, it.scaleY) < LeavingScale }
        val laterWithCard = if (firstLeaving < 0) emptyList() else frames.drop(firstLeaving + 1).filter { it.card != null }
        assertTrue(
            "$what: the run is not counted (не засчитан) — no frame where the card is already leaving (scale < $LeavingScale) " +
                "followed by another frame with the card: ${watched.timeline()}",
            firstLeaving >= 0 && laterWithCard.isNotEmpty(),
        )
        val leaving = frames[firstLeaving]
        val leavingBottom = leaving.card!!.bottom
        val lower = laterWithCard.filter { it.card!!.bottom > leavingBottom + PlaceTolerancePx }
        assertTrue(
            "$what: the leaving card followed the field — its bottom went below $leavingBottom (±$PlaceTolerancePx px) of the first leaving frame " +
                "${watched.describe(leaving)} on ${lower.size} of ${laterWithCard.size} later frames: ${lower.take(3).map { watched.describe(it) }}",
            lower.isEmpty(),
        )
        assertTrue("$what: the screen recording is empty", watched.videoBytes > 0)
        assertTheSheetClosedOrCameBackWithBob(what, inputChangesBefore)
    }

    @Test
    fun observe_dragFromTheTitlePastHalfAndBack() {
        cardOnBob()
        val title = titleNode().bounds
        val rest = d.cardFrame().content ?: error("no sheet content at rest")
        val sheetHeight = rest.bottom - sheetTop()
        val x = title.centerX()
        val y0 = title.centerY()
        val far = y0 + sheetHeight * 6 / 10
        val sampler = CardSampler(d).start()
        val down = SystemClock.uptimeMillis()
        d.inject(down, MotionEvent.ACTION_DOWN, x, y0, down)
        val steps = 30
        var at = down
        for (i in 1..steps) {
            at += 25
            sleepUntil(at)
            d.inject(down, MotionEvent.ACTION_MOVE, x, y0 + (far - y0) * i / steps, at)
        }
        at += 400
        sleepUntil(at)
        d.inject(down, MotionEvent.ACTION_MOVE, x, far, at)
        for (i in steps - 1 downTo 0) {
            at += 25
            sleepUntil(at)
            d.inject(down, MotionEvent.ACTION_MOVE, x, y0 + (far - y0) * i / steps, at)
        }
        d.lift(down, x, y0)
        d.settle(1_500)
        val frames = sampler.stop()
        val deepest = frames.maxByOrNull { it.content?.top ?: Int.MAX_VALUE }
        val cardLeftAt = frames.firstOrNull { it.at > down && it.card == null }?.let { fr -> "${fr.at - down} ms, sheet moved ${fr.content?.let { it.top - rest.top }}" }
        d.shotTo("observe-drag-from-title-back")
        suggestFact(
            name,
            "observe drag from the title to ${far - y0} px of the sheet's $sheetHeight and back: deepest move ${deepest?.content?.let { it.top - rest.top }}; " +
                "card first gone at $cardLeftAt; at the end card=${d.cardFrame().card} sheetOpen=${sheetOpen()} ${state()}",
        )
    }

    private fun screenHeight(): Int = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.height()

    private class WatchedCard(
        val restCard: Rect,
        val restContent: Rect,
        val gestureAt: Long,
        val frames: List<CardFrame>,
        val videoPath: String,
        val videoBytes: Long,
    ) {
        fun moved(fr: CardFrame): Int = fr.content?.let { it.top - restContent.top } ?: Int.MAX_VALUE

        fun describe(fr: CardFrame?): String =
            fr?.let { "${it.at - gestureAt} ms, sheet moved ${moved(it).let { m -> if (m == Int.MAX_VALUE) "gone" else m.toString() }}, card ${it.card}" } ?: "never"

        fun timeline(): String = frames.take(60).joinToString(" ") { fr ->
            val card = fr.card?.let { "%.2f@%d".format(minOf(fr.scaleX, fr.scaleY), it.bottom) } ?: "-"
            "${fr.at - gestureAt}:${moved(fr).let { if (it == Int.MAX_VALUE) "gone" else it.toString() }}/$card"
        }
    }

    private fun watchTheCard(what: String, video: String, gesture: () -> Unit, awaitEnd: () -> Unit): WatchedCard {
        val rest = d.cardFrame()
        val restCard = rest.card?.takeIf { rest.settled } ?: error("$what: no settled card before the gesture: $rest")
        val restContent = rest.content ?: error("$what: no sheet content before the gesture")
        val recording = d.startScreenRecord(video)
        val sampler = CardSampler(d).start()
        val gestureAt = SystemClock.uptimeMillis()
        val frames: List<CardFrame>
        val videoBytes: Long
        try {
            gesture()
            awaitEnd()
            d.settle(800)
        } finally {
            frames = sampler.stop().filter { it.at >= gestureAt }
            videoBytes = recording.stop()
        }
        val watched = WatchedCard(restCard, restContent, gestureAt, frames, recording.path, videoBytes)
        val cardBottoms = frames.mapNotNull { it.card?.bottom }
        suggestFact(
            name,
            "$what: sheet first moved at ${watched.describe(frames.firstOrNull { watched.moved(it) > 0 })}; " +
                "card first scale < 1.0 at ${watched.describe(frames.firstOrNull { it.card != null && minOf(it.scaleX, it.scaleY) < 1f })}; " +
                "last card with the sheet moved at ${watched.describe(frames.lastOrNull { it.card != null && watched.moved(it) > 0 })}; " +
                "card first gone at ${watched.describe(frames.firstOrNull { it.card == null })}",
        )
        suggestFact(
            name,
            "$what: place $restCard, card bottom ${cardBottoms.minOrNull()}..${cardBottoms.maxOrNull()}; rest content $restContent; " +
                "deepest move ${frames.maxOfOrNull { watched.moved(it) }?.let { if (it == Int.MAX_VALUE) "gone" else it.toString() }}; " +
                "video ${recording.path} $videoBytes bytes; ${frames.gapsSummary()}; ms:moved/cardScale@bottom ${watched.timeline()}",
        )
        return watched
    }

    private fun assertTheCardStaysInItsPlace(what: String, watched: WatchedCard) {
        val r = watched.restCard
        val place = Rect(r.left - PlaceTolerancePx, r.top - PlaceTolerancePx, r.right + PlaceTolerancePx, r.bottom + PlaceTolerancePx)
        val withCard = watched.frames.filter { it.card != null }
        val outside = withCard.filter { !place.contains(it.card!!) }
        val below = outside.filter { it.card!!.bottom > place.bottom }
        assertTrue("$what: the sampler saw no frame with the card after the gesture: ${watched.timeline()}", withCard.isNotEmpty())
        assertTrue(
            "$what: the card left its place $r (±$PlaceTolerancePx px) on ${outside.size} of ${withCard.size} frames, ${below.size} of them below it: " +
                "${outside.take(3).map { watched.describe(it) }}",
            outside.isEmpty(),
        )
    }

    private fun assertTheSheetClosedOrCameBackWithBob(what: String, inputChangesBefore: Int) {
        val cameBack = sheetOpen()
        suggestFact(name, "$what: the sheet ${if (cameBack) "came back open" else "closed"}; ${state()}")
        assertEquals("$what: the text is not edited by the gesture | ${f.counters()}", inputChangesBefore, f.inputChanges.get())
        assertNothingInvitedChangedOrRemoved(what)
        if (cameBack) {
            assertEquals("$what: the sheet came back, the text stays", "bob", d.fieldText())
            assertNoCardFor("$what: the sheet came back, no card until a text edit", 1_500)
            d.ensureKeyboard(name)
            d.pressDelete()
            awaitCardStill("$what: the sheet came back, Backspace brings the card back")
        } else {
            assertNull("$what: the sheet closed, no card left | ${state()}", d.cardFrame().card)
        }
    }

    private fun assertNothingInvitedChangedOrRemoved(what: String) {
        assertTrue(
            "$what: nothing is invited, no role changes, no removals: ${f.counters()}",
            f.invites.isEmpty() && f.roleChanges.isEmpty() && f.removals.isEmpty(),
        )
    }
}
