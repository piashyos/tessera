package app.tessera.core.ui.tessera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SuggestionCardGeometryDeviceTest : SuggestionCardDeviceTest() {
    @Test
    fun r16_1_threeMembersFiveRowsWhollyAboveTheField() {
        requireFontScale(1f)
        openSheet()
        val before = focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R16(1): «b»")
        assertGeometry("R16(1)", card, before)
        val rows = d.suggestionRows()
        assertEquals("R16(1): five rows on «b» | ${state()}", f.onB.map { it.uid.value }, rows.map { it.first })
        val cut = rows.filterNot { card.contains(it.second) }
        assertTrue("R16(1): every row wholly inside the card $card without scrolling; cut: $cut", cut.isEmpty())
        d.shotTo("r16-1-three-members")
    }

    @Test
    fun r16_3_fontScale13OneMemberKeepsTheGeometry() {
        setFontScale("1.3")
        openSheet(oneMember = true)
        val before = focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R16(3): «b» at font ×1.3")
        assertGeometry("R16(3)", card, before)
        suggestFact(name, "R16(3): rows=${d.suggestionRows()} card=$card")
        d.shotTo("r16-3-font13-one-member")
    }

    @Test
    fun r16_4_afterTheFirstBackTheVisibleCardKeepsTheGeometry() {
        requireFontScale(1f)
        openSheet(oneMember = true)
        focusField()
        d.typeKeys("b")
        awaitCardStill("R16(4): «b»")
        d.back()
        val card = d.awaitCardStillOrGone("$name: R16(4) after the first Back")
        suggestFact(name, "R16(4): after the first Back card=$card imeTop=${d.imeTop()} ${f.counters()}")
        assumeTrue("R16(4): the card left on the first Back, so there is no visible card to measure", card != null)
        assertGeometry("R16(4)", card!!, before = null)
        d.shotTo("r16-4-after-first-back")
    }
}
