package app.tessera.ui.journal

import androidx.lifecycle.Lifecycle
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalBackgroundEditAppTest : JournalAppHarness() {

    @Test
    fun theEditSurvivesTenBackgroundTripsWithTheFieldFocusedTheKeyboardUpAndTheLettersTyped() {
        softKeyboard()
        seedMock()
        openJournal()
        openDay(today)
        d.tap(d.await("the card t2") { cardText("t2") })
        d.await("the field of t2 focused") { field()?.takeIf { it.focused } }
        d.awaitIme()
        val original = field()!!.text
        var typed = ""
        repeat(10) { round ->
            d.moveTo(Lifecycle.State.CREATED)
            d.settle(400)
            d.moveTo(Lifecycle.State.RESUMED)
            d.awaitTrue("round $round: the edit is still open", 8_000) { editing() }
            d.awaitTrue("round $round: the field is focused", 8_000) { field()?.focused == true }
            d.awaitIme()
            assertNull("round $round: no + in the edit", plus())
            assertNull("round $round: no strip in the edit", block())
            assertNotNull("round $round: the keyboard is up", d.imeTop())
            val letter = ('a' + round).toString()
            d.type(letter)
            typed += letter
            d.awaitTrue("round $round: the letter reached the field", 5_000) { field()?.text == original + typed }
        }
        assertEquals(original + typed, field()!!.text)
        assertTrue("the edit stays open", editing())
    }
}
