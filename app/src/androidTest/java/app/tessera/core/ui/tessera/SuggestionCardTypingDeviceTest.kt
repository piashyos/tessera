package app.tessera.core.ui.tessera

import android.os.SystemClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SuggestionCardTypingDeviceTest : SuggestionCardDeviceTest() {
    @Test
    fun n1_keysTypedWhileTheCardIsUpNeverCloseIt() {
        openSheet()
        focusField()
        d.typeKeys("b")
        awaitCardStill("Н1: «b»")
        val keysAt = mutableListOf<Long>()
        val frames = assertCardStaysFor("Н1: «o», «b», Shift on Gboard", 0) {
            listOf("o", "b").forEach { key ->
                keysAt += SystemClock.uptimeMillis()
                d.typeKeys(key, pauseMs = 400)
            }
            keysAt += SystemClock.uptimeMillis()
            d.pressShift()
            Thread.sleep(1_500)
        }
        suggestFact(name, "Н1: keys at $keysAt, frames ${frames.first().at}..${frames.last().at}, ${frames.gapsSummary()}")
        val keysFrom = keysAt.first()
        val keysTo = keysAt.last() + 1_000
        assertTrue("Н1: sampling must start before the first key and run past the last one", frames.first().at <= keysFrom && frames.last().at >= keysTo)
        assertEquals("Н1: the text after «b», «o», «b», Shift | ${state()}", "bob", d.fieldText())
        assertEquals("Н1: one row on «bob» | ${state()}", listOf(f.bob.uid.value), d.suggestionRows().map { it.first })
        val maxGapOverTheKeys = frames.zipWithNext()
            .filter { (a, b) -> b.at >= keysFrom && a.at <= keysTo }
            .maxOf { (a, b) -> b.at - a.at }
        assertTrue(
            "Н1: the host did not keep the sampling step ≤ 50 ms over the keys: max gap $maxGapOverTheKeys ms — re-run on a free host",
            maxGapOverTheKeys <= MaxSamplingStepMs,
        )
    }

    private companion object {
        const val MaxSamplingStepMs = 50L
    }

    @Test
    fun r7_emptyFieldShowsNoCardTypingShowsItErasingHidesIt() {
        openSheet()
        focusField()
        assertNoCardFor("R7: tap on the empty field", 1_500)
        d.typeKeys("b")
        awaitCardStill("R7: «b»")
        d.pressDelete()
        awaitCardGone("R7: «b» erased")
        assertEquals("R7: the field is empty | ${state()}", "", d.fieldText())
        assertNoCardFor("R7: the empty field after erasing", 1_000)
    }

    @Test
    fun r21_r11_pickPutsTheEmailWithTheCaretAtTheEndThenBackspaceBringsBob() {
        openSheet()
        focusField()
        d.typeKeys("bo")
        awaitCardStill("R21: «bo»")
        val roleBefore = inviteBadgeText()
        d.tapCenter(rowRect(f.bob))
        awaitCardGone("R21: after the tap on Bob")
        d.settle(400)
        val ime = d.imeDump()
        suggestFact(name, "R21: after the pick ${state()} roleBefore=$roleBefore ime=$ime")
        assertEquals("R21: the field holds Bob's email | ${state()}", f.bob.email, d.fieldText())
        assertEquals("R21: the caret at the end (a11y node) | ${state()}", f.bob.email.length..f.bob.email.length, d.fieldSelection())
        assertTrue("R21: the keyboard stays up: imeTop=${d.imeTop()} $ime", d.imeTop() != null && "mInputShown=true" in ime)
        assertEquals("R21: the role in the badge did not change", roleBefore, inviteBadgeText())
        assertTrue("R21: no invite went out: ${f.counters()}", f.invites.isEmpty())
        assertNoCardFor("R11: the text equals a candidate's email", 1_000)
        d.pressDelete()
        awaitCardStill("R11: Backspace after the pick")
        assertEquals("R11: the text after Backspace", f.bob.email.dropLast(1), d.fieldText())
        assertEquals("R11: the card shows Bob | ${state()}", listOf(f.bob.uid.value), d.suggestionRows().map { it.first })
    }

    @Test
    fun r24_backHidesTheCardBeforeTheSheet() {
        openSheet()
        focusField()
        d.typeKeys("b")
        awaitCardStill("R24: «b»")
        val first = backUntilTheCardGoes("R24: Back with the card up")
        assertTrue("R24: the sheet stays open | ${state()}", sheetOpen())
        assertEquals("R24: the text stays | ${state()}", "b", d.fieldText())
        d.ensureKeyboard(name)
        d.typeKeys("o")
        awaitCardStill("R24: «o» brings the card back")
        val second = backUntilTheCardGoes("R24: Back with the card up again")
        d.tap(d.await("the invite field") { d.fieldNode() })
        d.awaitIme()
        assertNoCardFor("R24/R7: tap on the field after the card went by Back", 1_500)
        var sheetBacks = 0
        while (sheetOpen() && sheetBacks < 2) {
            d.back()
            sheetBacks++
            d.settle(1_200)
        }
        d.awaitTrue("R24: the sheet closed", 8_000) { !sheetOpen() }
        suggestFact(name, "R24: backs for the card $first then $second, backs for the sheet $sheetBacks; ${f.counters()}")
        assertEquals("R24: the sheet closed once", 1, f.sheetDismissals.get())
    }

    private fun backUntilTheCardGoes(what: String): Int {
        var presses = 0
        while (presses < 2) {
            d.back()
            presses++
            val card = d.awaitCardStillOrGone("$name: $what #$presses")
            suggestFact(name, "$what #$presses: card=$card sheetOpen=${sheetOpen()} imeTop=${d.imeTop()} ${f.counters()}")
            assertTrue("$what #$presses: the sheet closed with the card up | ${state()}", sheetOpen())
            if (card == null) return presses
        }
        fail("$what: the card is still up after 2 Back presses | ${state()}")
        return presses
    }
}
