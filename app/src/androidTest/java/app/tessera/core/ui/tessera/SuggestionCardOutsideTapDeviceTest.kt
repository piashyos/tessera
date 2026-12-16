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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun r32_scrimTapClosesTheCardByItsAnimationBeforeTheSheetIsHalfGone() {
        val card = cardOnBob()
        val (x, y) = scrimPoint(card.top)
        closeTheSheetWatchingTheCard("R32(1): scrim tap at ($x, $y)", "r32-scrim-tap") { d.tapAt(x, y) }
    }

    @Test
    fun r32_swipeDownClosesTheCardByItsAnimationBeforeTheSheetIsHalfGone() {
        cardOnBob()
        val title = titleNode().bounds
        val bottom = screenHeight() - d.dp(4f)
        closeTheSheetWatchingTheCard("R32(2): swipe from the title (${title.centerX()}, ${title.centerY()}) to y=$bottom", "r32-swipe-down") {
            d.shell("input swipe ${title.centerX()} ${title.centerY()} ${title.centerX()} $bottom 300")
        }
    }

    @Test
    fun observe_r32_dragPastHalfAndBack() {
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
        d.shotTo("r32-observe-drag-back")
        suggestFact(
            name,
            "observe R32 drag to ${far - y0} px of the sheet's $sheetHeight and back: deepest move ${deepest?.content?.let { it.top - rest.top }}; " +
                "card first gone at $cardLeftAt; at the end card=${d.cardFrame().card} sheetOpen=${sheetOpen()} ${state()}",
        )
    }

    private fun screenHeight(): Int = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.height()

    private fun closeTheSheetWatchingTheCard(what: String, video: String, gesture: () -> Unit) {
        val rest = d.cardFrame()
        val restContent = rest.content ?: error("$what: no sheet content at rest")
        val restSheetTop = sheetTop()
        val half = (restContent.bottom - restSheetTop) / 2
        val recording = d.startScreenRecord(video)
        val sampler = CardSampler(d).start()
        val gestureAt = SystemClock.uptimeMillis()
        val closed: Boolean
        val frames: List<CardFrame>
        val videoBytes: Long
        try {
            gesture()
            closed = runCatching { d.awaitTrue("$what: the sheet closed", 10_000) { !sheetOpen() } }.isSuccess
            d.settle(800)
        } finally {
            frames = sampler.stop().filter { it.at >= gestureAt }
            videoBytes = recording.stop()
        }
        fun moved(fr: CardFrame): Int = fr.content?.let { it.top - restContent.top } ?: Int.MAX_VALUE
        val deepestMove = frames.maxOfOrNull { moved(it) }
        val timeline = frames.take(60).joinToString(" ") { fr ->
            val card = if (fr.card == null) "-" else "%.2f".format(minOf(fr.scaleX, fr.scaleY))
            "${fr.at - gestureAt}:${moved(fr).let { if (it == Int.MAX_VALUE) "gone" else it.toString() }}/$card"
        }
        val leaving = frames.filter { it.card != null && (it.scaleX < 0.98f || it.scaleY < 0.98f) && moved(it) < half }
        val cardPastHalf = frames.filter { it.card != null && moved(it) > half }
        val cardTops = frames.mapNotNull { it.card?.top }
        fun describe(fr: CardFrame?): String = fr?.let { "${it.at - gestureAt} ms, sheet moved ${moved(it).let { m -> if (m == Int.MAX_VALUE) "gone" else m.toString() }}" } ?: "never"
        val sheetFirstMoved = frames.firstOrNull { moved(it) > 0 }
        val cardFirstShrunk = frames.firstOrNull { it.card != null && minOf(it.scaleX, it.scaleY) < 1f }
        val cardFirstGone = frames.firstOrNull { it.card == null }
        val lastWholeCard = frames.lastOrNull { it.card != null && minOf(it.scaleX, it.scaleY) >= 1f }
        suggestFact(
            name,
            "$what: sheet first moved at ${describe(sheetFirstMoved)}; card first scale < 1.0 at ${describe(cardFirstShrunk)}; " +
                "last whole card at ${describe(lastWholeCard)}; card first gone at ${describe(cardFirstGone)}",
        )
        suggestFact(
            name,
            "$what: closed=$closed deepest move ${deepestMove?.let { if (it == Int.MAX_VALUE) "gone" else it.toString() }}; " +
                "rest content $restContent sheet top $restSheetTop half $half; video ${recording.path} $videoBytes bytes; " +
                "card top ${cardTops.minOrNull()}..${cardTops.maxOrNull()}; ${frames.gapsSummary()}; ms:moved/cardScale $timeline",
        )
        assertTrue("$what: the sheet did not close within 10 s; deepest move $deepestMove of half $half px: $timeline", closed)
        assertTrue("$what: no frame where the card is leaving (scale < 0.98) while the sheet moved less than half ($half px): $timeline", leaving.isNotEmpty())
        assertTrue("$what: the card is on ${cardPastHalf.size} frames where the sheet moved more than half ($half px): ${cardPastHalf.take(3)}", cardPastHalf.isEmpty())
        assertFalse("$what: the sheet is still open", sheetOpen())
        assertTrue(
            "$what: nothing is invited, no role changes, no removals: ${f.counters()}",
            f.invites.isEmpty() && f.roleChanges.isEmpty() && f.removals.isEmpty(),
        )
        assertTrue("$what: the screen recording is empty", videoBytes > 0)
    }
}
