package app.tessera.ui.editor.engine

import android.os.SystemClock
import android.view.MotionEvent
import app.tessera.core.text.notedoc.Mark
import app.tessera.ui.editor.engine.spans.AutoLinkSpan
import app.tessera.ui.editor.engine.spans.LinkMarkSpan
import app.tessera.ui.editor.engine.spans.MarkSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Links in the engine (link spec §4.1-§4.4): the mark, what typing and pasting do around it, bare addresses, taps, the dialog's commands. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TesseraEditTextLinkTest {

    private fun links(h: HostFixture) = h.text.getSpans(0, h.text.length, LinkMarkSpan::class.java).map { Triple(h.text.getSpanStart(it), h.text.getSpanEnd(it), it.url) }.sortedBy { it.first }
    private fun autos(h: HostFixture) = h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).map { Triple(h.text.getSpanStart(it), h.text.getSpanEnd(it), it.url) }.sortedBy { it.first }

    // ---- the mark on screen ----

    @Test fun aLinkIsALinkMarkSpanWithTheLinkColorAndReadsBack() {
        val style = EngineTestStyle.create().copy(linkColor = 0xFF123456.toInt())
        val h = HostFixture("a [b c](https://x.io/p) d", style = style)
        assertEquals(listOf(Triple(2, 5, "https://x.io/p")), links(h))
        assertEquals(0xFF123456.toInt(), h.text.getSpans(0, h.text.length, LinkMarkSpan::class.java).single().style.linkColor)
        assertEquals("a [b c](https://x.io/p) d", h.md())
    }

    @Test fun aNewThemeRepaintsLinksAndBareAddressesWithoutEditingTheNote() {
        val h = HostFixture("[b](https://x.io) and https://y.io")
        val before = (h.text as EngineEditable).version
        val emitted = h.emitted.size
        h.view.editorStyle = h.view.editorStyle.copy(linkColor = 0xFF654321.toInt())
        assertEquals(0xFF654321.toInt(), h.text.getSpans(0, h.text.length, LinkMarkSpan::class.java).single().style.linkColor)
        assertEquals(0xFF654321.toInt(), h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).single().style.linkColor)
        h.pass(1000)
        assertEquals(emitted, h.emitted.size)
        assertTrue(before <= (h.text as EngineEditable).version)
    }

    // ---- bare addresses ----

    @Test fun aBareAddressGetsTheLookOfALinkAndIsNotMarkdown() {
        val md = "see https://example.com/a?b=1, ok\nand http://x.io."
        val h = HostFixture(md)
        val first = h.at("https://example")
        val second = h.at("http://x")
        assertEquals(listOf(Triple(first, first + 25, "https://example.com/a?b=1"), Triple(second, second + 11, "http://x.io")), autos(h))
        assertEquals(md, h.md())
        assertFalse("no history step, no pending edit", h.view.formatState().canUndo)
    }

    @Test fun noBareAddressInMonoCodeAndLinks() {
        val h = HostFixture("```\nhttps://mono.io\n```\n`https://code.io` [https://text.io](https://link.io)")
        assertEquals(emptyList<Triple<Int, Int, String>>(), autos(h))
    }

    @Test fun typingMakesAnAddressAndExtendsItAtTheEnd() {
        val h = HostFixture("")
        val c = h.ic()
        c.commitText("go https://ex", 1)
        assertEquals(listOf(Triple(3, 13, "https://ex")), autos(h))
        c.commitText("a.io", 1)
        assertEquals(listOf(Triple(3, 17, "https://exa.io")), autos(h))
        c.commitText(" ", 1)
        assertEquals(listOf(Triple(3, 17, "https://exa.io")), autos(h))
        assertEquals("go https://exa.io ", h.md())
    }

    @Test fun anAddressThatStopsBeingOneLosesTheLook() {
        val h = HostFixture("https://x.io/a")
        h.caret(0)
        h.view.onTextContextMenuItem(android.R.id.selectAll)
        h.ic().commitText("plain", 1)
        assertEquals(emptyList<Triple<Int, Int, String>>(), autos(h))
    }

    @Test fun theLookIsRightAfterUndoAndAnExternalUpdate() {
        val h = HostFixture("a")
        h.ic().commitText(" https://u.io", 1)
        h.pass(1000)
        h.view.undo()
        assertEquals(emptyList<Triple<Int, Int, String>>(), autos(h))
        h.view.redo()
        assertEquals(1, autos(h).size)
        h.pass(1000) // the redo is a user edit that goes out: an update from outside waits for it
        h.view.setMarkdown("see <https://z.io>\nhttps://w.io")
        assertEquals("the address inside the literal <…> is a bare one too", listOf("https://z.io", "https://w.io"), autos(h).map { it.third })
    }

    // ---- typing near a link ----

    @Test fun typingAtTheEndOfALinkDoesNotContinueItAndTypingInsideDoes() {
        val h = HostFixture("[ab](https://x.io)")
        h.caret(2)
        h.ic().commitText("c", 1)
        assertEquals("[ab](https://x.io)c", h.md())
        h.caret(1)
        h.ic().commitText("X", 1)
        assertEquals("[aXb](https://x.io)c", h.md())
        h.caret(0)
        h.ic().commitText("Q", 1)
        assertEquals("Q[aXb](https://x.io)c", h.md())
    }

    @Test fun anImeThatRecommitsTheWordKeepsTheLink() {
        val h = HostFixture("x [ab cd](https://x.io) y")
        val a = h.at("cd")
        h.caret(a + 2)
        val c = h.ic()
        c.setComposingRegion(a, a + 2)
        c.setComposingText("cd", 1)
        c.finishComposingText()
        assertEquals("x [ab cd](https://x.io) y", h.md())
    }

    @Test fun anImeThatReplacesAWordInsideALinkKeepsTheLinkAroundIt() {
        val h = HostFixture("[ab cd ef](https://x.io)")
        val a = h.at("cd")
        h.caret(a + 2)
        val c = h.ic()
        c.setComposingRegion(a, a + 2)
        c.setComposingText("xyz", 1)
        c.finishComposingText()
        assertEquals("[ab xyz ef](https://x.io)", h.md())
    }

    // ---- paste ----

    @Test fun aFragmentPastedInsideALinkIsNotPartOfIt() {
        val h = HostFixture("x **ab** [cdef](https://x.io)")
        h.select(h.at("ab"), h.at("ab") + 2)
        h.view.onTextContextMenuItem(android.R.id.copy)
        h.caret(h.at("cdef") + 2)
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("x **ab** [cd](https://x.io)**ab**[ef](https://x.io)", h.md())
    }

    @Test fun aFragmentWithALinkKeepsItsOwn() {
        val h = HostFixture("[ab](https://a.io) and cd")
        h.select(0, 2)
        h.view.onTextContextMenuItem(android.R.id.copy)
        h.caret(h.text.length)
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("[ab](https://a.io) and cd[ab](https://a.io)", h.md())
    }

    // ---- the state for the bar ----

    @Test fun theFormatStateHasTheAddressOfTheLinkAndNeverTheLinkAsAMark() {
        val h = HostFixture("a **[bc](https://x.io)** d")
        h.caret(0)
        assertNull(h.view.formatState().link)
        h.caret(h.at("bc"))
        assertEquals("the caret at the start edge", "https://x.io", h.view.formatState().link)
        h.caret(h.at("bc") + 1)
        assertEquals("https://x.io", h.view.formatState().link)
        h.caret(h.at("bc") + 2)
        assertEquals("the caret at the end edge", "https://x.io", h.view.formatState().link)
        h.caret(h.at("bc") + 3)
        assertNull(h.view.formatState().link)
        h.select(h.at("bc"), h.at("bc") + 2)
        assertEquals("a selection that is all of the link", "https://x.io", h.view.formatState().link)
        h.select(h.at("bc"), h.at("bc") + 4)
        assertNull("a selection that is more than the link", h.view.formatState().link)
        h.select(h.at("bc") + 1, h.at("bc") + 2)
        assertEquals("a selection inside the link", "https://x.io", h.view.formatState().link)
        for (i in 0..h.text.length) {
            h.caret(i)
            assertTrue(h.view.formatState().marks.none { it is Mark.Link })
        }
    }

    @Test fun theLinkButtonIsOffOnMonoLinesAndObjects() {
        val h = HostFixture("a\n```\nm\n```\n---")
        h.caret(0)
        assertTrue(h.view.formatState().canLink)
        h.caret(h.at("m"))
        assertFalse(h.view.formatState().canLink)
        h.select(h.at("m"), h.at("m") + 1)
        assertFalse(h.view.formatState().canLink)
        h.select(0, h.at("m") + 1)
        assertTrue("a selection that has text in it", h.view.formatState().canLink)
    }

    @Test fun theMarkButtonsWorkOverALinkAndKeepIt() {
        val h = HostFixture("[bc](https://x.io)")
        h.select(0, 2)
        h.view.toggleMark(Mark.Bold)
        assertEquals("**[bc](https://x.io)**", h.md())
        assertEquals(listOf(Triple(0, 2, "https://x.io")), links(h))
    }

    // ---- the dialog's commands ----

    @Test fun saveOverASelectionLinksIt() {
        val h = HostFixture("one two three")
        h.select(4, 7)
        h.view.applyLink("https://t.io")
        assertEquals("one [two](https://t.io) three", h.md())
        assertEquals("the caret is after what was linked", 7 to 7, h.view.selectionStart to h.view.selectionEnd)
    }

    @Test fun saveOverASelectionReplacesTheLinksThatWereThere() {
        val h = HostFixture("[one](https://a.io) [two](https://b.io)")
        h.select(1, h.text.length - 1)
        h.view.applyLink("https://c.io")
        assertEquals("the old links stay outside the selection", "[o](https://a.io)[ne tw](https://c.io)[o](https://b.io)", h.md())
        h.view.undo()
        h.select(0, h.text.length)
        h.view.applyLink("https://c.io")
        assertEquals("[one two](https://c.io)", h.md())
    }

    @Test fun saveOnlyLinksWhatCanBeMarked() {
        val h = HostFixture("ab\n```\ncode\n```\ncd")
        h.select(0, h.text.length)
        h.view.applyLink("https://t.io")
        assertEquals("[ab](https://t.io)\n```\ncode\n```\n[cd](https://t.io)", h.md())
    }

    @Test fun saveWithTheCaretInALinkChangesTheWholeLink() {
        val h = HostFixture("a [bcd](https://old.io) e")
        h.caret(h.at("bcd") + 1)
        h.view.applyLink("https://new.io")
        assertEquals("a [bcd](https://new.io) e", h.md())
    }

    @Test fun saveWithTheCaretElsewhereTypesTheAddressAsALink() {
        val h = HostFixture("ab")
        h.caret(1)
        h.view.applyLink("https://t.io/x")
        assertEquals("a[https://t.io/x](https://t.io/x)b", h.md())
        assertEquals(1 + "https://t.io/x".length, h.view.selectionStart)
        assertEquals(h.view.selectionStart, h.view.selectionEnd)
    }

    @Test fun saveInAnEmptyLastItemTypesTheAddressAndTheItemKeepsItsKind() {
        val h = HostFixture("- a\n- ")
        h.caret(h.text.length)
        h.view.applyLink("https://t.io")
        assertEquals("- a\n- [https://t.io](https://t.io)", h.md())
        assertEquals(h.text.length, h.view.selectionStart)
    }

    @Test fun saveInAMonoLineOrOnAnObjectDoesNothing() {
        val h = HostFixture("```\nm\n```")
        h.caret(h.at("m") + 1)
        h.view.applyLink("https://t.io")
        assertEquals("```\nm\n```", h.md())
    }

    @Test fun removeTakesTheWholeLinkOffWhateverPartIsSelected() {
        val h = HostFixture("a [bcd](https://x.io) e [fg](https://y.io)")
        h.select(h.at("bcd") + 1, h.at("bcd") + 2)
        h.view.removeLink()
        assertEquals("a bcd e [fg](https://y.io)", h.md())
        h.caret(h.at("fg") + 1)
        h.view.removeLink()
        assertEquals("a bcd e fg", h.md())
    }

    @Test fun eachActionIsOneUndoStep() {
        val h = HostFixture("one two three")
        val start = h.md()
        h.select(4, 7)
        h.view.applyLink("https://t.io")
        val linked = h.md()
        h.view.undo()
        assertEquals(start, h.md())
        h.view.redo()
        assertEquals(linked, h.md())
        h.select(5, 6)
        h.view.removeLink()
        assertEquals(start, h.md())
        h.view.undo()
        assertEquals(linked, h.md())
        h.caret(0)
        h.view.applyLink("https://z.io")
        h.view.undo()
        assertEquals(linked, h.md())
    }

    @Test fun aViewerCannotLink() {
        val h = HostFixture("one two")
        h.view.editable = false
        h.select(0, 3)
        h.view.applyLink("https://t.io")
        assertEquals("one two", h.md())
    }

    // ---- taps (link spec §4.3) ----

    private class Gesture(val h: HostFixture) {
        val t = SystemClock.uptimeMillis()
        fun xy(offset: Int): Pair<Float, Float> {
            val l = h.view.layout
            val line = l.getLineForOffset(offset)
            val x = h.view.totalPaddingLeft + (l.getPrimaryHorizontal(offset) + l.getPrimaryHorizontal(offset + 1)) / 2f
            return x to h.view.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        }
        fun ev(action: Int, p: Pair<Float, Float>, at: Long) = h.view.dispatchTouchEvent(MotionEvent.obtain(t, at, action, p.first, p.second, 0))
        fun tap(offset: Int, ms: Long = 30) { val p = xy(offset); ev(MotionEvent.ACTION_DOWN, p, t); ev(MotionEvent.ACTION_UP, p, t + ms) }
    }

    private fun opened(h: HostFixture): MutableList<String> = ArrayList<String>().also { h.view.onOpenLink = { u -> it += u } }

    @Test fun aTapOnALinkOpensItInTheViewModeWithoutACaret() {
        val h = HostFixture("go [here](https://x.io/a) or https://bare.io/b ok")
        val o = opened(h)
        h.caret(0)
        Gesture(h).tap(h.at("here"))
        assertEquals(listOf("https://x.io/a"), o)
        assertEquals("no caret", 0, h.view.selectionStart)
        Gesture(h).tap(h.at("bare.io"))
        assertEquals(listOf("https://x.io/a", "https://bare.io/b"), o)
        Gesture(h).tap(h.at("ok"))
        assertEquals("a tap on text opens nothing", 2, o.size)
    }

    @Test fun aTapOnALinkOpensItInAViewerToo() {
        val h = HostFixture("[here](https://x.io/a)")
        h.view.editable = false
        val o = opened(h)
        Gesture(h).tap(1)
        assertEquals(listOf("https://x.io/a"), o)
    }

    @Test fun whileTypingATapOnALinkPutsTheCaretLikeOnAnyText() {
        val h = HostFixture("go [here](https://x.io/a) ok")
        val o = opened(h)
        h.caret(0)
        h.view.imeShown = { true }
        h.view.requestFocus()
        Gesture(h).tap(h.at("here"))
        assertTrue("nothing opens", o.isEmpty())
        assertTrue("the platform put the caret", h.view.selectionStart != 0)
    }

    @Test fun anEditorInFocusWithoutTheKeyboardIsInTheViewMode() {
        val h = HostFixture("[here](https://x.io/a)")
        val o = opened(h)
        h.view.imeShown = { false }
        h.view.requestFocus()
        Gesture(h).tap(1)
        assertEquals(listOf("https://x.io/a"), o)
    }

    @Test fun aLongPressAndADragOnALinkOpenNothing() {
        val h = HostFixture("go [here](https://x.io/a) ok")
        val o = opened(h)
        Gesture(h).tap(h.at("here"), ms = 2000)
        val g = Gesture(h)
        val p = g.xy(h.at("here"))
        g.ev(MotionEvent.ACTION_DOWN, p, g.t)
        g.ev(MotionEvent.ACTION_MOVE, p.first + 200f to p.second, g.t + 10)
        g.ev(MotionEvent.ACTION_UP, p.first + 200f to p.second, g.t + 20)
        assertTrue(o.isEmpty())
    }

    @Test fun aTapBesideTheLinkTextOpensNothing() {
        val h = HostFixture("[ab](https://x.io/a) cdef")
        val o = opened(h)
        val g = Gesture(h)
        val p = g.xy(h.at("cdef"))
        g.ev(MotionEvent.ACTION_DOWN, p, g.t)
        g.ev(MotionEvent.ACTION_UP, p, g.t + 20)
        assertTrue(o.isEmpty())
    }

    @Test fun talkBackClicksALinkSpanToTheSameCallback() {
        val h = HostFixture("[here](https://x.io/a) https://bare.io")
        val o = opened(h)
        h.text.getSpans(0, h.text.length, LinkMarkSpan::class.java).single().onClick(h.view)
        h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).single().onClick(h.view)
        assertEquals(listOf("https://x.io/a", "https://bare.io"), o)
    }

    @Test fun theLinkSpanIsAMarkAndTheBareOneIsNot() {
        val h = HostFixture("[a](https://x.io) https://y.io")
        assertNotNull(h.text.getSpans(0, h.text.length, MarkSpan::class.java).firstOrNull { it is LinkMarkSpan })
        assertTrue(h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).none { it is MarkSpan })
    }

    @Test fun anImeThatCorrectsTheLastWordOfALinkKeepsTheLink() {
        val h = HostFixture("x [ab cd](https://x.io) y")
        val a = h.at("cd")
        h.caret(a + 2)
        val c = h.ic()
        c.setComposingRegion(a, a + 2)
        c.setComposingText("xyz", 1)
        c.finishComposingText()
        assertEquals("x [ab xyz](https://x.io) y", h.md())
        h.caret(h.at("xyz") + 3)
        val b = h.at("xyz")
        c.setComposingRegion(b, b + 3)
        c.commitText("q", 1)
        assertEquals("x [ab q](https://x.io) y", h.md())
    }

    @Test fun aReplacementThatWasNotWholeInTheLinkDoesNotContinueIt() {
        val h = HostFixture("[ab](https://x.io)cd")
        h.select(1, 3) // "b" of the link and "c" outside
        h.ic().commitText("Z", 1)
        assertEquals("[a](https://x.io)Zd", h.md())
    }

    // ---- the dialog's target, the focus, the IME corner cases (review of Chunk 4) ----

    @Test fun theDialogWorksOnTheSelectionOfTheMomentTheButtonWasPressed() {
        val h = HostFixture("one two three")
        h.select(4, 7)
        h.view.beginLink()
        h.caret(7) // the platform's selection panel closes with the focus and collapses the selection
        h.view.applyLink("https://t.io")
        assertEquals("one [two](https://t.io) three", h.md())
    }

    @Test fun removeToo() {
        val h = HostFixture("one [two](https://t.io) three")
        h.select(h.at("two"), h.at("two") + 3)
        h.view.beginLink()
        h.caret(h.at("two") + 3)
        h.view.removeLink()
        assertEquals("one two three", h.md())
    }

    @Test fun aTextThatChangedSinceTheButtonMakesTheCurrentSelectionTheTarget() {
        val h = HostFixture("one two three")
        h.select(4, 7)
        h.view.beginLink()
        h.caret(0)
        h.ic().commitText("X", 1)
        h.select(1, 4)
        h.view.applyLink("https://t.io")
        assertEquals("X[one](https://t.io) two three", h.md())
    }

    @Test fun endLinkGivesTheFocusBackAndTheKeyboardIfItWasUp() {
        val h = HostFixture("one two")
        h.view.imeShown = { true }
        h.view.requestFocus()
        h.view.beginLink()
        h.view.clearFocus()
        assertFalse(h.view.isFocused)
        h.view.endLink()
        h.pass(100)
        assertTrue(h.view.isFocused)
    }

    @Test fun composingTheLastWordAgainWithALetterAddedDoesNotContinueTheLink() {
        val h = HostFixture("x [ab cd](https://x.io) y")
        val a = h.at("cd")
        h.caret(a + 2)
        val c = h.ic()
        c.setComposingRegion(a, a + 2)
        c.setComposingText("cde", 1)
        c.finishComposingText()
        assertEquals("x [ab cd](https://x.io)e y", h.md())
    }

    @Test fun composingTheFirstWordAgainWithALetterBeforeItDoesNotContinueTheLink() {
        val h = HostFixture("[ab cd](https://x.io)")
        c0(h, 0, 2, "Qab")
        assertEquals("Q[ab cd](https://x.io)", h.md())
    }

    private fun c0(h: HostFixture, a: Int, b: Int, text: String) {
        h.caret(b)
        val c = h.ic()
        c.setComposingRegion(a, b)
        c.setComposingText(text, 1)
        c.finishComposingText()
    }

    @Test fun aCorrectionOfAWordInsideAndAtTheEndOfALinkKeepsIt() {
        val h = HostFixture("[xx teh yy](https://x.io) [zz teh](https://y.io)")
        c0(h, h.at("teh"), h.at("teh") + 3, "the")
        assertEquals("[xx the yy](https://x.io) [zz teh](https://y.io)", h.md())
        val b = h.text.toString().lastIndexOf("teh")
        c0(h, b, b + 3, "the")
        assertEquals("[xx the yy](https://x.io) [zz the](https://y.io)", h.md())
    }

    @Test fun withAPhysicalKeyboardOrAMouseATapInAnEditorInFocusPutsTheCaret() {
        val h = HostFixture("go [here](https://x.io/a) ok")
        val o = opened(h)
        h.view.imeShown = { false }
        h.view.hardKeyboard = { true }
        h.caret(0)
        h.view.requestFocus()
        Gesture(h).tap(h.at("here"))
        assertTrue("a physical keyboard: typing, nothing opens", o.isEmpty())

        h.view.hardKeyboard = { false }
        val g = Gesture(h)
        val p = g.xy(h.at("here"))
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second })
        fun mouse(action: Int, at: Long) = h.view.dispatchTouchEvent(MotionEvent.obtain(g.t, at, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_MOUSE, 0))
        mouse(MotionEvent.ACTION_DOWN, g.t)
        mouse(MotionEvent.ACTION_UP, g.t + 20)
        assertTrue("a mouse click in an editor in focus: typing", o.isEmpty())

        h.view.clearFocus()
        Gesture(h).tap(h.at("here"))
        assertEquals("without the focus the same tap opens it", listOf("https://x.io/a"), o)
    }

    @Test fun removeWithACaretBetweenTwoLinksTakesOffTheShownOneOnly() {
        val h = HostFixture("[ab](https://a.io)[cd](https://b.io)")
        h.caret(2)
        assertEquals("https://a.io", h.view.formatState().link)
        h.view.removeLink()
        assertEquals("ab[cd](https://b.io)", h.md())
    }

    @Test fun manyBareAddressesInAParagraphDoNotMakeATypedKeyExpensive() {
        val md = (0 until 2000).joinToString(" ") { "https://a.io/$it" }
        val h = HostFixture(md)
        assertEquals(2000, h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).size)
        val c = h.ic()
        h.caret(h.text.length)
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(60)) {
            repeat(200) { c.commitText("x", 1) }
        }
        assertEquals(2000, h.text.getSpans(0, h.text.length, AutoLinkSpan::class.java).size)
    }

    private fun menuOf(h: HostFixture): android.view.Menu = android.widget.PopupMenu(h.view.context, h.view).menu

    private class FakeMode : android.view.ActionMode() {
        var finished = 0
        override fun setTitle(title: CharSequence?) = Unit
        override fun setTitle(resId: Int) = Unit
        override fun setSubtitle(subtitle: CharSequence?) = Unit
        override fun setSubtitle(resId: Int) = Unit
        override fun setCustomView(view: android.view.View?) = Unit
        override fun invalidate() = Unit
        override fun finish() { finished++ }
        override fun getMenu(): android.view.Menu? = null
        override fun getTitle(): CharSequence? = null
        override fun getSubtitle(): CharSequence? = null
        override fun getCustomView(): android.view.View? = null
        override fun getMenuInflater(): android.view.MenuInflater? = null
    }

    @Test fun theLinkButtonClosesThePlatformSelectionPanelAndKeepsTheTarget() {
        val h = HostFixture("Hello world here")
        val sel = h.view.customSelectionActionModeCallback!!
        val mode = FakeMode()
        assertTrue("the panel is built as before", sel.onCreateActionMode(mode, menuOf(h)))
        h.select(h.at("world"), h.at("world") + 5)
        h.view.beginLink()
        assertEquals("the panel is closed before the dialog shows", 1, mode.finished)
        h.caret(h.at("world") + 5) // what closing the panel does to the selection
        h.view.applyLink("https://t.io")
        assertEquals("Hello [world](https://t.io) here", h.md())
    }

    @Test fun aPanelThatIsGoneIsNotFinishedAgainAndTheInsertionPanelIsClosedToo() {
        val h = HostFixture("Hello world")
        val sel = h.view.customSelectionActionModeCallback!!
        val gone = FakeMode()
        sel.onCreateActionMode(gone, menuOf(h))
        sel.onDestroyActionMode(gone)
        h.view.beginLink()
        assertEquals(0, gone.finished)
        val ins = FakeMode()
        h.view.customInsertionActionModeCallback!!.onCreateActionMode(ins, menuOf(h))
        h.view.beginLink()
        assertEquals(1, ins.finished)
    }

    @Test fun theCustomCallbacksLeaveTheDefaultItemsAlone() {
        val h = HostFixture("Hello")
        val cb = h.view.customSelectionActionModeCallback!!
        val menu = menuOf(h)
        assertEquals(false, cb.onPrepareActionMode(FakeMode(), menu))
        assertEquals(false, cb.onActionItemClicked(FakeMode(), menu.add("Cut")))
    }
}
