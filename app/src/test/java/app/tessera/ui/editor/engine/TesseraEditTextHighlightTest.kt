package app.tessera.ui.editor.engine

import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TesseraEditTextHighlightTest {
    private val pink = HighlightColor.Pink
    private val blue = HighlightColor.Blue

    @After
    fun forget() = ClipboardBridge.forget()

    private fun spans(h: HostFixture) =
        h.text.getSpans(0, h.text.length, HighlightMarkSpan::class.java).map { Triple(h.text.getSpanStart(it), h.text.getSpanEnd(it), it.color) }.sortedBy { it.first }

    private fun p(a: String) = "<mark class=\"pink\">$a</mark>"
    private fun b(a: String) = "<mark class=\"blue\">$a</mark>"

    private fun selectWord(h: HostFixture, word: String, extra: Int = 0) {
        val a = h.at(word)
        h.select(a, a + word.length + extra)
    }

    @Test fun aSelectionGetsTheColorIncludingItsBlanks() {
        val h = HostFixture("a phrase b")
        selectWord(h, "phrase", extra = 1)
        h.view.applyHighlight(pink)
        assertEquals(listOf(Triple(2, 9, pink)), spans(h))
        assertEquals("a ${p("phrase ")}b", h.md())
        h.select(0, 1)
        h.view.applyHighlight(blue)
        assertEquals("${b("a")} ${p("phrase ")}b", h.md())
    }

    @Test fun anotherColorReplacesOnlyTheSelectedHalfAndASymbolKeepsOneColor() {
        val h = HostFixture(p("abcdef"))
        h.select(3, 6)
        h.view.applyHighlight(blue)
        assertEquals(listOf(Triple(0, 3, pink), Triple(3, 6, blue)), spans(h))
        for (i in 0 until h.text.length) assertEquals(1, h.text.getSpans(i, i + 1, HighlightMarkSpan::class.java).size)
    }

    @Test fun theSameColorAgainChangesNothingAndAddsNoStep() {
        val h = HostFixture("abc def")
        h.select(0, 3)
        h.view.applyHighlight(pink)
        h.pass(1000)
        val version = (h.text as EngineEditable).version
        h.select(0, 3)
        h.view.applyHighlight(pink)
        assertEquals(version, (h.text as EngineEditable).version)
        h.view.undo()
        assertEquals("abc def", h.md())
    }

    @Test fun noneOnATextWithoutAHighlightChangesNothingAndAddsNoStep() {
        val h = HostFixture("abc def")
        h.select(0, 7)
        val version = (h.text as EngineEditable).version
        h.view.applyHighlight(null)
        assertEquals(version, (h.text as EngineEditable).version)
        assertFalse(h.view.formatState().canUndo)
    }

    @Test fun aColorOverTextIsOneStepOfTheHistoryAndUndoRedoGiveItBackExactly() {
        val h = HostFixture("one two three")
        h.select(0, 13)
        h.view.applyHighlight(pink)
        val after = h.md()
        h.view.undo()
        assertEquals("one two three", h.md())
        assertEquals(emptyList<Triple<Int, Int, HighlightColor>>(), spans(h))
        h.view.redo()
        assertEquals(after, h.md())
        h.select(4, 7)
        h.view.applyHighlight(blue)
        val second = h.md()
        h.view.undo()
        assertEquals(after, h.md())
        h.view.redo()
        assertEquals(second, h.md())
        h.select(0, 13)
        h.view.applyHighlight(null)
        h.view.undo()
        assertEquals(second, h.md())
    }

    @Test fun noneTakesOnlyTheHighlightOffAndLeavesBoldLinksAndCode() {
        val h = HostFixture("**${p("bold")}** [${p("link")}](https://x.io) `${p("code")}`".replace("`${p("code")}`", p("`code`")))
        val before = h.md()
        h.select(0, h.text.length)
        h.view.applyHighlight(null)
        assertEquals("**bold** [link](https://x.io) `code`", h.md())
        h.view.undo()
        assertEquals(before, h.md())
    }

    @Test fun aBorderInsideACodeMovesToTheEdgeOfTheCode() {
        val h = HostFixture("a `code` b")
        val c = h.at("code")
        h.select(c + 1, c + 3)
        h.view.applyHighlight(pink)
        assertEquals(listOf(Triple(c, c + 4, pink)), spans(h))
        assertEquals("a ${p("`code`")} b", h.md())
        h.select(c, c + 2)
        h.view.applyHighlight(null)
        assertEquals("a `code` b", h.md())
    }

    @Test fun aSelectionFromTextIntoACodePaintsTheTextAndTheWholeCode() {
        val h = HostFixture("ab `code` cd")
        val c = h.at("code")
        h.select(1, c + 2)
        h.view.applyHighlight(pink)
        assertEquals(listOf(Triple(1, c + 4, pink)), spans(h))
    }

    @Test fun aSelectionInsideACodeOnlyPaintsTheWholeCode() {
        val h = HostFixture("`code`")
        h.select(1, 3)
        h.view.applyHighlight(blue)
        assertEquals(listOf(Triple(0, 4, blue)), spans(h))
    }

    @Test fun headingsListItemsAndQuotesArePaintedMonoAndObjectsAreNot() {
        val h = HostFixture("## head\n- item\n```\nmono\n```\n---\n> quote\ntext")
        h.select(0, h.text.length)
        h.view.applyHighlight(pink)
        val painted = spans(h).map { h.text.substring(it.first, it.second) }
        assertEquals(listOf("head", "item", "quote", "text"), painted)
        assertEquals(1, h.text.getSpans(0, h.text.length, HighlightMarkSpan::class.java).count { h.text.getSpanStart(it) == h.at("text") })
        h.view.undo()
        assertEquals(emptyList<Triple<Int, Int, HighlightColor>>(), spans(h))
    }

    @Test fun aCaretChoiceChangesNoTextAddsNoStepAndColorsWhatIsTypedIncludingBlanks() {
        val h = HostFixture("")
        val version = (h.text as EngineEditable).version
        h.view.applyHighlight(pink)
        assertEquals(version, (h.text as EngineEditable).version)
        assertFalse(h.view.formatState().canUndo)
        assertEquals(HighlightSelection.Single(pink), h.view.formatState().highlight)
        h.ic().commitText("two words", 1)
        assertEquals(listOf(Triple(0, 9, pink)), spans(h))
        assertEquals(p("two words"), h.md())
    }

    @Test fun typingAtTheEndOfAColoredWordContinuesTheColorAndNoneStopsIt() {
        val h = HostFixture("${p("word")} x")
        h.caret(4)
        h.ic().commitText("ab", 1)
        assertEquals("${p("wordab")} x", h.md())
        h.caret(6)
        h.view.applyHighlight(null)
        h.ic().commitText("cd", 1)
        assertEquals("${p("wordab")}cd x", h.md())
    }

    @Test fun movingTheCaretBringsTheDefaultBackAndTypingInsideAColoredWordIsColored() {
        val h = HostFixture("plain ${b("blue")}")
        h.caret(2)
        h.view.applyHighlight(pink)
        h.caret(3)
        h.ic().commitText("x", 1)
        assertEquals("plaxin ${b("blue")}", h.md())
        assertEquals(emptyList<Triple<Int, Int, HighlightColor>>(), spans(h).filter { it.third == pink })
        val a = h.at("blue")
        h.caret(a + 2)
        h.ic().commitText("Z", 1)
        assertEquals(b("blZue"), h.md().substringAfter(" "))
    }

    @Test fun enterAtTheEndOfAColoredWordStartsAParagraphWithoutTheColor() {
        val h = HostFixture(p("word"))
        h.caret(4)
        h.ic().commitText("\n", 1)
        h.ic().commitText("x", 1)
        assertEquals("${p("word")}\nx", h.md())
    }

    @Test fun enterInsideAColoredWordKeepsTheColorOnBothHalves() {
        val h = HostFixture(p("abcd"))
        h.caret(2)
        h.ic().commitText("\n", 1)
        assertEquals("${p("ab")}\n${p("cd")}", h.md())
    }

    @Test fun anImeThatReplacesAColoredWordKeepsItsColor() {
        val h = HostFixture("x ${p("helo")} y")
        val a = h.at("helo")
        h.caret(a + 4)
        val c = h.ic()
        c.setComposingRegion(a, a + 4)
        c.setComposingText("hello", 1)
        assertEquals("x ${p("hello")} y", h.md())
        c.finishComposingText()
        assertEquals("x ${p("hello")} y", h.md())
    }

    @Test fun anImeThatRecommitsAColoredWordWithALetterAddedKeepsItWhole() {
        val h = HostFixture("x ${b("cd")} y")
        val a = h.at("cd")
        h.caret(a + 2)
        val c = h.ic()
        c.setComposingRegion(a, a + 2)
        c.setComposingText("cde", 1)
        assertEquals("x ${b("cde")} y", h.md())
    }

    @Test fun theColorAfterWriteAndReadIsTheSameOnTheScreen() {
        val steps = listOf<(HostFixture) -> Unit>(
            { it.select(2, 9); it.view.applyHighlight(pink) },
            { it.select(4, 12); it.view.applyHighlight(blue) },
            { it.select(0, it.text.length); it.view.applyHighlight(null) },
            { it.caret(5); it.view.applyHighlight(pink); it.ic().commitText("zz", 1) },
        )
        val h = HostFixture("a phrase to colour here")
        for (step in steps) {
            step(h)
            h.pass(1000)
            val fresh = HostFixture(h.md())
            assertEquals(spans(fresh), spans(h))
        }
        h.view.undo()
        h.view.redo()
        assertEquals(spans(HostFixture(h.md())), spans(h))
        val external = HostFixture("abc")
        external.view.setMarkdown(p("outer ") + "text " + b(" b "))
        assertEquals(listOf(Triple(0, 6, pink), Triple(11, 14, blue)), spans(external))
        assertEquals(p("outer ") + "text " + b(" b "), external.md())
    }

    @Test fun aNewThemeRepaintsWithoutChangingTheNote() {
        val h = HostFixture("ab ${p("cd")} ef")
        h.select(0, 2)
        h.view.applyHighlight(blue)
        h.pass(1000)
        val mdBefore = h.md()
        val canUndo = h.view.formatState().canUndo
        val emitted = h.emitted.size
        val colors = listOf(0xFF010101.toInt(), 0xFF020202.toInt(), 0xFF030303.toInt(), 0xFF040404.toInt(), 0xFF050505.toInt())
        h.view.editorStyle = h.view.editorStyle.copy(highlightColors = colors)
        val after = h.text.getSpans(0, h.text.length, HighlightMarkSpan::class.java)
        assertEquals(2, after.size)
        assertTrue(after.all { it.style.highlightColors == colors })
        assertEquals(mdBefore, h.md())
        assertEquals(canUndo, h.view.formatState().canUndo)
        h.pass(1000)
        assertEquals(emitted, h.emitted.size)
    }

    @Test fun selectAllOverTwoThousandParagraphsIsFastAndOneStep() {
        val md = (0 until 2000).joinToString("\n") { "paragraph $it with some words" }
        val h = HostFixture(md)
        h.select(0, h.text.length)
        val t0 = System.nanoTime()
        h.view.applyHighlight(pink)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("took $ms ms", ms < 2000)
        assertEquals(2000, spans(h).size)
        h.view.undo()
        assertEquals(0, spans(h).size)
        assertEquals(md, h.md())
    }

    private fun copy(h: HostFixture, a: Int, b: Int) {
        h.select(a, b)
        h.view.onTextContextMenuItem(android.R.id.copy)
    }

    private fun paste(h: HostFixture, at: Int) {
        h.caret(at)
        h.view.onTextContextMenuItem(android.R.id.paste)
    }

    @Test fun aTesseraFragmentWithoutColorPastedInsideAColoredWordStaysUncolored() {
        val src = HostFixture("plain")
        copy(src, 0, 5)
        val h = HostFixture(p("abcd"))
        paste(h, 2)
        assertEquals("${p("ab")}plain${p("cd")}", h.md())
    }

    @Test fun aTesseraFragmentBringsItsOwnColorAndNotTheOneAround() {
        val src = HostFixture(b("blue"))
        copy(src, 0, 4)
        val h = HostFixture(p("abcd"))
        paste(h, 2)
        assertEquals("${p("ab")}${b("blue")}${p("cd")}", h.md())
        h.view.undo()
        assertEquals(p("abcd"), h.md())
    }

    private fun pasted(host: String, fragment: String, at: Int): HostFixture {
        val src = HostFixture(fragment)
        copy(src, 0, src.text.length)
        val h = HostFixture(host)
        paste(h, at)
        return h
    }

    @Test fun codeOfAFragmentJoinedToColoredCodeTakesTheColorOfTheOldCode() {
        val h = pasted(p("`code`"), "`xy`", at = 2)
        assertEquals(p("`coxyde`"), h.md())
        h.view.undo()
        assertEquals(p("`code`"), h.md())
    }

    @Test fun aBlueCodeOfTheFragmentInPinkCodeBecomesPinkWithTheRest() {
        val h = pasted(p("`code`"), b("`xy`"), at = 2)
        assertEquals(p("`coxyde`"), h.md())
        h.view.undo()
        assertEquals(p("`code`"), h.md())
    }

    @Test fun aBlueCodeOfTheFragmentInPlainCodeLeavesTheWholeCodeWithoutColor() {
        val h = pasted("`code`", b("`xy`"), at = 2)
        assertEquals("`coxyde`", h.md())
        h.view.undo()
        assertEquals("`code`", h.md())
    }

    @Test fun plainTextWithoutCodeSplitsPinkCodeAndStaysUncolored() {
        val h = pasted(p("`code`"), "xy", at = 2)
        assertEquals(p("`co`") + "xy" + p("`de`"), h.md())
        h.view.undo()
        assertEquals(p("`code`"), h.md())
    }

    @Test fun aCodeFragmentRightBeforeColoredCodeJoinsItAndTakesItsColor() {
        val h = pasted("a " + p("`code`"), "`xy`", at = 2)
        assertEquals("a " + p("`xycode`"), h.md())
    }

    @Test fun aCodeFragmentRightAfterColoredCodeJoinsItAndTakesItsColor() {
        val h = pasted(p("`code`") + " a", "`xy`", at = 4)
        assertEquals(p("`codexy`") + " a", h.md())
    }

    @Test fun aTesseraFragmentPastedAsPlainTextTakesTheColorAround() {
        val src = HostFixture(b("xy"))
        copy(src, 0, 2)
        val h = HostFixture(p("abcd"))
        h.caret(2)
        h.view.onTextContextMenuItem(android.R.id.pasteAsPlainText)
        assertEquals(p("abxycd"), h.md())
        h.view.undo()
        assertEquals(p("abcd"), h.md())
    }

    @Test fun aColorChosenAtACaretInPlainTextColorsAForeignPlainClip() {
        val h = HostFixture("abcd")
        h.caret(2)
        h.view.applyHighlight(HighlightColor.Orange)
        h.view.setClip("zz")
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("ab<mark class=\"orange\">zz</mark>cd", h.md())
    }

    @Test fun plainTextFromAnotherAppAndTypedTextTakeTheColorAround() {
        val h = HostFixture(p("abcd"))
        h.view.setClip("zz")
        paste(h, 2)
        assertEquals(p("abzzcd"), h.md())
        h.caret(1)
        h.ic().commitText("Q", 1)
        assertEquals(p("aQbzzcd"), h.md())
    }

    @Test fun aReadOnlyNoteIgnoresAColorChoiceAndKeepsItsMarkers() {
        val h = HostFixture(p("abc"))
        h.view.editable = false
        h.select(0, 3)
        h.view.applyHighlight(blue)
        assertEquals(p("abc"), h.md())
        assertEquals(listOf(Triple(0, 3, pink)), spans(h))
    }

    @Test fun aColorChoiceOnAMonoLineDoesNothing() {
        val h = HostFixture("```\ncode\n```")
        h.caret(2)
        h.view.applyHighlight(pink)
        assertEquals(HighlightSelection.None, h.view.formatState().highlight)
        assertFalse(h.view.formatState().canHighlight)
        h.select(0, h.text.length)
        h.view.applyHighlight(pink)
        assertEquals("```\ncode\n```", h.md())
        assertFalse(h.view.formatState().canUndo)
    }

    @Test fun aBackspaceAtTheJoinOfTwoPinkParagraphsKeepsOnePinkRun() {
        val h = HostFixture(p("ab") + "\n" + p("cd"))
        h.caret(h.at("cd"))
        h.key(android.view.KeyEvent.KEYCODE_DEL)
        assertEquals(p("abcd"), h.md())
        assertEquals(listOf(Triple(0, 4, pink)), spans(h))
    }

    @Test fun aBackspaceAtTheJoinOfAPinkAndABlueParagraphKeepsBothColors() {
        val h = HostFixture(p("ab") + "\n" + b("cd"))
        h.caret(h.at("cd"))
        h.key(android.view.KeyEvent.KEYCODE_DEL)
        assertEquals(p("ab") + b("cd"), h.md())
    }

    @Test fun deletingASelectionAcrossThePinkAndBlueBorderKeepsTheRestInItsColors() {
        val h = HostFixture(p("abc") + b("def"))
        h.select(2, 4)
        h.key(android.view.KeyEvent.KEYCODE_DEL)
        assertEquals(p("ab") + b("ef"), h.md())
        assertEquals(listOf(Triple(0, 2, pink), Triple(2, 4, blue)), spans(h))
    }

    @Test fun deletingASelectionInsideOneColorKeepsTheColorOnBothSides() {
        val h = HostFixture(p("abcdef"))
        h.select(2, 4)
        h.key(android.view.KeyEvent.KEYCODE_DEL)
        assertEquals(p("abef"), h.md())
    }

    @Test fun theMarkdownOfTheEditableIsTheStoredRecord() {
        val h = HostFixture("a ${p("b c")} d")
        assertEquals("a ${p("b c")} d", h.md())
        assertEquals(listOf(Triple(2, 5, pink)), spans(h))
    }
}
