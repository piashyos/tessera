package app.tessera.core.ui.tessera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionCardSmallPhoneTest : SuggestionCardDeviceTest() {
    @Test
    fun r16_2_smallPhoneCardIsLowerAndScrollsInside() {
        requireFontScale(1f)
        openSheet(oneMember = true)
        val before = focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R16(2): «b»")
        assertGeometry("R16(2)", card, before)
        val fifth = f.onB.last()
        val fifthBefore = rowRect(fifth)
        suggestFact(name, "R16(2): card=$card fifth row before the swipe $fifthBefore rows=${d.suggestionRows()}")
        d.shotTo("r16-2-small-before-swipe")
        assertFalse(
            "R16(2): precondition — before the swipe the 5th row must not be wholly visible (not a small screen?): card $card, row $fifthBefore",
            card.contains(fifthBefore),
        )
        d.drag(card.centerX(), card.bottom - d.dp(16f), card.top + d.dp(16f))
        val after = awaitCardStill("R16(2): after the swipe inside the card")
        val fifthAfter = rowRect(fifth)
        suggestFact(name, "R16(2): after the swipe card=$after fifth row $fifthAfter ${state()}")
        d.shotTo("r16-2-small-after-swipe")
        assertTrue("R16(2): the swipe inside the card shows the 5th row wholly: card $after, row $fifthAfter", after.contains(fifthAfter))
        assertTrue("R16(2): the swipe did not pick a row | ${state()}", d.fieldText() == "b" && f.invites.isEmpty())
    }
}
