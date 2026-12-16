package app.tessera.ui.editor.highlight

import android.view.inputmethod.InputMethodManager
import app.tessera.R
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class HighlightCardAppTest : HighlightApp() {

    private val head = "Hello world here and more words"
    private val note = longNote(head)

    private class Start(val e: TesseraEditText, val word: Pair<Int, Int>)

    private fun openWithCardOver(id: String, classic: Boolean = false): Start {
        skin(classic)
        val e = openNote(id, note)
        focusFirstLine(e)
        val word = selectWord(e, "world")
        awaitCopy("control: a long press shows the panel")
        val handles = handleWindows()
        val handlePixels = handlePixels(e, word.second)
        d.log("control before the card: handle windows $handles, accent pixels under the selection end $handlePixels, menu ${menuLabels()}")
        assertTrue("control: the selection handles are shown before the card ($handles)", handles.isNotEmpty())
        assertTrue("control: accent pixels of the end handle under the selection end before the card", handlePixels > 0)
        shot("$id-0-selected")

        pressHighlight()
        shot("$id-1-card")
        assertTrue("R4: the card is open", cardOpen())
        assertTrue("R4: the keyboard stays", d.imeTop() != null)
        assertTrue("R4: the editor keeps the focus", d.ui { e.isFocused })
        assertEquals("R4: the selection is the same", word, sel(e))
        assertNoCopy("R5: the card is open")
        assertEquals("R5: the selection is the same after 2 s with the card", word, sel(e))
        handlesGone(e, word.second, "R65: the card is open")
        return Start(e, word)
    }

    private fun assertAfterClose(st: Start, what: String, keyboard: Boolean = true) {
        assertFalse("$what: the card is closed", cardOpen())
        assertEquals("$what: R55 the selection is the one before the closing touch", st.word, sel(st.e))
        assertNoCopy("$what: R55 the panel does not come back")
        assertEquals("$what: R55 the selection is still the same after 2 s", st.word, sel(st.e))
        handlesGone(st.e, st.word.second, "$what: R65")
        if (keyboard) assertTrue("$what: the keyboard stays", d.imeTop() != null)
        assertTrue("$what: the editor screen is there", d.byTag(UiTestTags.EditorRoot).isNotEmpty())
    }

    private fun assertSelectionShows(st: Start, what: String) {
        val bmp = windowShot()
        val selected = modeOf(bmp, band(st.e, st.word.first, st.word.second))
        val plainRange = range(st.e, "words")
        val plain = modeOf(bmp, band(st.e, plainRange.first, plainRange.second))
        d.log("$what: the selected word's background ${hexOf(selected)}, a plain word's ${hexOf(plain)}, delta ${delta(selected, plain)}")
        assertTrue("$what: №9 the selection is still highlighted (${hexOf(selected)} vs plain ${hexOf(plain)})", delta(selected, plain) >= 10)
    }

    @Test
    fun aColorClosesTheCardAndKeepsTheSelectionTheKeyboardAndNoPanelOrHandles() {
        val st = openWithCardOver("hl-close-color")
        choose(HighlightColor.Pink, "R10: a color")
        shot("hl-close-color-2-after")
        assertEquals("the word is pink", longNote("Hello <mark class=\"pink\">world</mark> here and more words"), md(st.e))
        assertAfterClose(st, "after a color")
    }

    @Test
    fun aTapOnTheBackdropClosesTheCardAndKeepsTheHighlightedSelection() {
        val st = openWithCardOver("hl-close-backdrop")
        val line = d.ui { st.e.layout.getLineForOffset(st.e.text.toString().indexOf("$LONG_TAIL 3")) }
        val (x, y) = at(st.e, d.ui { st.e.layout.getLineStart(line) } + 10)
        val card = d.byTag(UiTestTags.PopupCard).first().bounds
        check(y < card.top - d.dp(24f)) { "the text line ($y) is not above the card $card" }
        d.log("backdrop tap over a text line at ($x, $y), card $card")
        d.tap(x, y)
        awaitCardClosed("R47: a tap on the backdrop")
        shot("hl-close-backdrop-2-after")
        assertEquals("nothing changed in the note", note, md(st.e))
        assertAfterClose(st, "after a tap on the backdrop")
        assertSelectionShows(st, "after a tap on the backdrop")
    }

    @Test
    fun aSwipeDownClosesTheCardAndKeepsTheSelection() {
        val st = openWithCardOver("hl-close-swipe")
        val card = d.byTag(UiTestTags.PopupCard).first().bounds
        val y0 = card.top + d.dp(16f)
        d.shell("input swipe ${card.centerX()} $y0 ${card.centerX()} ${y0 + d.dp(300f)} 250")
        d.settle(600)
        awaitCardClosed("R58: a swipe down")
        assertEquals("nothing changed in the note", note, md(st.e))
        assertAfterClose(st, "after a swipe down")
    }

    @Test
    fun theHighlightButtonAgainClosesTheCardAndKeepsTheSelection() {
        val st = openWithCardOver("hl-close-button")
        d.tap(revealHighlight())
        awaitCardClosed("R48: the button again")
        assertEquals("nothing changed in the note", note, md(st.e))
        assertAfterClose(st, "after the button again")
    }

    @Test
    fun backHidesTheKeyboardClosesTheCardAndKeepsTheNoteAndTheSelection() {
        val st = openWithCardOver("hl-close-back")
        d.back()
        d.awaitTrue("R59: the keyboard down") { d.imeTop() == null }
        awaitCardClosed("R59: Back")
        shot("hl-close-back-2-after")
        assertTrue("R59: the note is still open", editor() != null)
        assertAfterClose(st, "after Back", keyboard = false)
    }

    @Test
    fun theKeyboardGoingAwayClosesTheCardAndKeepsTheSelection() {
        val st = openWithCardOver("hl-close-ime")
        d.ui { st.e.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(st.e.windowToken, 0) }
        d.awaitTrue("R49: the keyboard down") { d.imeTop() == null }
        awaitCardClosed("R49: the keyboard hidden")
        assertAfterClose(st, "after the keyboard went away", keyboard = false)
    }

    @Test
    fun theFormatsSheetClosesTheCardAndKeepsTheSelection() {
        val st = openWithCardOver("hl-close-more")
        d.tap(d.await("⋯") { d.descs(s(R.string.toolbar_more)).firstOrNull { d.onScreen(it) && !it.inPopup } })
        d.await("the formats sheet") { d.nodes().firstOrNull { it.inPopup && it.text == s(R.string.editor_style_menu_title) } }
        d.settle(600)
        assertFalse("R50: only the sheet is open", cardOpen())
        shot("hl-close-more-2-sheet")
        assertEquals("nothing changed in the note", note, md(st.e))
        assertAfterClose(st, "after ⋯")
    }

    @Test
    fun aDoubleTapOnAColorAppliesItOnceKeepsTheSelectionAndOneUndoGivesTheTextBack() {
        val st = openWithCardOver("hl-double")
        val pink = dot(HighlightColor.Pink)
        assertEquals("R13: the history is empty before the color", false, d.ui { st.e.formatState().canUndo })
        doubleTap(pink.bounds.centerX(), pink.bounds.centerY())
        awaitCardClosed("R13: a double tap")
        d.settle(800)
        shot("hl-double-2-after")
        val colored = longNote("Hello <mark class=\"pink\">world</mark> here and more words")
        assertEquals("R13: the word is pink once", colored, md(st.e))
        assertEquals("R13: the selection did not move", st.word, sel(st.e))
        assertTrue("R13: the editor keeps the focus", d.ui { st.e.isFocused })
        d.tap(d.await("Undo") { d.descs(s(R.string.toolbar_undo)).firstOrNull { d.onScreen(it) && !it.inPopup } })
        d.settle(800)
        assertEquals("R13: one undo gives the text back", note, md(st.e))
        assertEquals("R13: nothing more to undo: the double tap made one step", false, d.ui { st.e.formatState().canUndo })
    }

    @Test
    fun aColorChosenAtTheCaretColorsTwoWordsTypedOnGboard() {
        skin(classic = false)
        val e = openNote("hl-typing", "Write here")
        focusEnd(e)
        gboardType(" ")
        pressHighlight()
        assertTrue("R16: the card opens at a caret", cardOpen())
        choose(HighlightColor.Pink, "R16: pink at the caret")
        assertEquals("R16: a color at the caret changes no text", "Write here ", d.ui { e.text.toString() })
        gboardType("ab cd")
        d.settle(800)
        shot("hl-typing-2-typed")
        val md = md(e)
        d.log("R16: typed on Gboard after pink: $md")
        assertEquals("R16: both words and the space between them are pink", "Write here <mark class=\"pink\">ab cd</mark>", md)
    }
}
