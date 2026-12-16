package app.tessera.ui.editor.engine

import app.tessera.core.text.notedoc.HighlightColor
import android.text.Editable
import android.text.SpannableStringBuilder
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.NoteMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypingAttributesTest {
    private val style = EngineTestStyle.create()
    private val tp = TypingAttributes(style)

    private fun ed(md: String): Editable = SpannableStringBuilder(DocBinder.build(NoteMarkdown.parse(md), style))
    private fun md(e: Editable) = NoteMarkdown.serialize(DocBinder.read(e))

    /** An edit as the host sees it: before, the replacement, after. */
    private fun edit(e: Editable, start: Int, end: Int, text: String) {
        tp.beforeChange(e, start, end)
        e.replace(start, end, text)
        tp.afterChange(e, start + text.length)
    }

    @Test
    fun typingAtTheEndOfABoldInitialKeepsItBoldWhenTheComposingRegionIsReplacedWhole() {
        val e = ed("**Т**екст")
        edit(e, 0, 5, "Тексты")
        assertEquals("**Т**ексты", md(e))
    }

    @Test
    fun aReplacementThatChangesNothingKeepsTheMarks() {
        val e = ed("**Т**екст")
        edit(e, 0, 5, "Текст")
        assertEquals("**Т**екст", md(e))
    }

    @Test
    fun switchingBoldOffAtTheEndOfABoldWord() {
        val e = ed("**Слово**")
        assertEquals(setOf(Mark.Bold), tp.active(e, 5))
        tp.toggle(e, 5, Mark.Bold)
        assertEquals(emptySet<Mark>(), tp.active(e, 5))
        edit(e, 5, 5, "x")
        assertEquals("**Слово**x", md(e))
    }

    @Test
    fun switchingBoldOffAtTheEndOfABoldWordWhenTheWordIsReplacedWhole() {
        val e = ed("**Слово**")
        tp.toggle(e, 5, Mark.Bold)
        edit(e, 0, 5, "Словоx")
        assertEquals("**Слово**x", md(e))
    }

    @Test
    fun switchingBoldOnAtTheEndOfAPlainWordAndTheDefaultAfterTheTypedCharacter() {
        val e = ed("Слово")
        tp.toggle(e, 5, Mark.Bold)
        edit(e, 5, 5, "x")
        assertEquals("Слово**x**", md(e))
        tp.onSelectionChanged(6, 6)
        assertEquals(setOf(Mark.Bold), tp.active(e, 6)) // the default: the character before the caret
    }

    @Test
    fun typingAfterLegacyCodeIsNotCode() {
        val e = ed("`код`")
        edit(e, 3, 3, "x")
        assertEquals("`код`x", md(e))
        val f = ed("`код`")
        edit(f, 0, 3, "кодx")
        assertEquals("`код`x", md(f))
        assertEquals(emptySet<Mark>(), tp.defaultAt(ed("`код`"), 3))
    }

    @Test
    fun aCorrectionOfTheWordKeepsItsMarksWhateverWasToggled() {
        val off = ed("**teh**")
        tp.toggle(off, 3, Mark.Bold)
        edit(off, 0, 3, "the")
        assertEquals("**the**", md(off))
        val on = ed("x teh")
        tp.toggle(on, 5, Mark.Bold)
        edit(on, 2, 5, "the")
        assertEquals("x the", md(on))
        edit(on, 5, 5, "s")
        assertEquals("the toggle is for what is typed next", "x the**s**", md(on))
    }

    /** A correction that adds a letter keeps no old character in the middle: it is told from typing by where it starts, not by what it replaced. */
    @Test
    fun aCorrectionThatAddsALetterKeepsTheMarksOfTheWordToo() {
        val on = ed("x helo")
        tp.toggle(on, 6, Mark.Bold)
        edit(on, 2, 6, "hello")
        assertEquals("x hello", md(on))
        edit(on, 7, 7, "s")
        assertEquals("the toggle waits at the end of the corrected word", "x hello**s**", md(on))
        val off = ed("**helo**")
        tp.toggle(off, 4, Mark.Bold)
        edit(off, 0, 4, "hello")
        assertEquals("**hello**", md(off))
    }

    @Test
    fun aToggledMarkIsDroppedWhenTheCaretMoves() {
        val e = ed("abc")
        tp.toggle(e, 3, Mark.Bold)
        tp.onSelectionChanged(1, 1)
        edit(e, 3, 3, "x")
        assertEquals("abcx", md(e))
    }

    @Test
    fun aToggledMarkStaysWhileTheCaretDoesNot() {
        val e = ed("abc")
        tp.toggle(e, 3, Mark.Italic)
        tp.onSelectionChanged(3, 3)
        edit(e, 3, 3, "x")
        assertEquals("abc*x*", md(e))
    }

    @Test
    fun typingInsideABoldWordStaysBold() {
        val e = ed("**abcd**")
        edit(e, 2, 2, "x")
        assertEquals("**abxcd**", md(e))
    }

    @Test
    fun atTheStartOfAParagraphTheFirstCharacterOfItDecides() {
        val e = ed("**ab** c")
        edit(e, 0, 0, "x")
        assertEquals("**xab** c", md(e))
        val f = ed("**a**\nb")
        edit(f, 2, 2, "x")
        assertEquals("**a**\nxb", md(f))
    }

    @Test
    fun anEmptyParagraphStartsWithoutMarks() {
        val e = ed("**a**\n")
        assertEquals(emptySet<Mark>(), tp.active(e, 2))
    }

    @Test
    fun aPasteWithLineBreaksMarksTheTextNotTheBreaks() {
        val e = ed("**a**")
        edit(e, 1, 1, "x\ny")
        assertEquals("**ax**\n**y**", md(e))
        assertTrue(e.toString() == "ax\ny")
    }

    @Test
    fun aMonoLineGetsNoMarks() {
        val e = ed("```\na\n```")
        tp.toggle(e, 1, Mark.Bold)
        edit(e, 1, 1, "x")
        assertEquals("```\nax\n```", md(e))
        assertEquals(emptySet<Mark>(), tp.active(e, 1))
    }

    @Test
    fun replacingASelectionTypesWithTheMarksAtItsStart() {
        val e = ed("**ab**c")
        edit(e, 0, 2, "z")
        assertEquals("**z**c", md(e))
        val f = ed("c**ab**") // not at offset 0: the replaced text starts after a plain character
        edit(f, 1, 3, "z")
        assertEquals("c**z**", md(f))
    }

    @Test
    fun aReplacementInTheMiddleGivesThePrefixAndTheSuffixTheirOldMarksAndTheNewPartTheTypingSet() {
        val e = ed("a**b**c")
        tp.toggle(e, 1, Mark.Italic) // typing set at 1: bold off (char before is plain 'a'), italic on
        edit(e, 0, 3, "aXbc") // "abc" -> "aXbc": prefix "a", new "X", suffix "bc" (its 'b' bold again)
        assertEquals(listOf(emptySet(), setOf(Mark.Italic), setOf(Mark.Bold), emptySet<Mark>()), (0 until 4).map { MarkOps.marksAt(e, it) })
    }

    private fun codeSpans(e: Editable) = e.getSpans(0, e.length, app.tessera.ui.editor.engine.spans.CodeMarkSpan::class.java).size

    @Test
    fun typingInTheMiddleOfCodeContinuesTheCodeInOneSpan() {
        val e = ed("`код`")
        edit(e, 1, 1, "x")
        assertEquals("`кxод`", md(e))
        assertEquals(1, codeSpans(e))
        assertEquals(setOf(Mark.Code), tp.defaultAt(ed("`код`"), 1))
    }

    @Test
    fun aComposingRegionReplacedWholeInsideCodeKeepsOneCodeSpan() {
        val e = ed("`код`")
        edit(e, 0, 3, "кxод")
        assertEquals("`кxод`", md(e))
        assertEquals(1, codeSpans(e))
        val f = ed("a `код` b") // the region is the word inside the code
        edit(f, 2, 5, "кxод")
        assertEquals("a `кxод` b", md(f))
        assertEquals(1, codeSpans(f))
    }

    @Test
    fun typingAtTheEdgesOfCodeIsNotCode() {
        val e = ed("a`код`b")
        edit(e, 1, 1, "x") // before the code
        assertEquals("ax`код`b", md(e))
        val f = ed("a`код`b")
        edit(f, 4, 4, "x") // after the code
        assertEquals("a`код`xb", md(f))
    }

    @Test
    fun aMarkTypedOverCodeIsClippedAtTheCodeBoundaries() {
        val e = ed("a`bc`d")
        tp.toggle(e, 1, Mark.Bold) // before the code: bold on
        edit(e, 1, 1, "XY")
        // XY is bold and stays outside the code
        assertEquals("a**XY**`bc`d", md(e))
    }

    @Test
    fun aWordReplacedWholeByTheKeyboardKeepsItsMarksOnTheNewFirstCharacter() {
        val e = ed("x **monday**") // Gboard capitalizes: "monday" -> "Monday"
        edit(e, 2, 8, "Monday")
        assertEquals("x **Monday**", md(e))
        val f = ed("c**ab**")
        edit(f, 1, 3, "z")
        assertEquals("c**z**", md(f))
    }

    @Test
    fun afterChangeReturnsTheReallyNewCharacters() {
        val e = ed("abcd")
        tp.beforeChange(e, 0, 4)
        e.replace(0, 4, "abXcd")
        assertEquals(2..2, tp.afterChange(e, 5))
        val f = ed("abc")
        tp.beforeChange(f, 0, 3)
        f.replace(0, 3, "abc")
        assertEquals(true, tp.afterChange(f, 3).isEmpty())
    }

    private fun mk(c: String, t: String) = "<mark class=\"$c\">$t</mark>"

    @Test
    fun aHighlightChosenAtACaretColorsWhatIsTypedAndChangesNothingElse() {
        val e = ed("ab")
        val before = md(e)
        tp.setHighlight(e, 2, HighlightColor.Pink)
        assertEquals(before, md(e))
        assertEquals(HighlightColor.Pink, tp.highlightOf(e, 2))
        edit(e, 2, 2, " x")
        assertEquals("ab${mk("pink", " x")}", md(e))
    }

    @Test
    fun aHighlightGrowsAtTheEndOfAColoredWordLikeBold() {
        val e = ed(mk("blue", "word"))
        assertEquals(HighlightColor.Blue, tp.highlightOf(e, 4))
        edit(e, 4, 4, "s")
        assertEquals(mk("blue", "words"), md(e))
        tp.setHighlight(e, 5, null)
        edit(e, 5, 5, "!")
        assertEquals(mk("blue", "words") + "!", md(e))
    }

    @Test
    fun noneChosenAtTheEndOfAColoredWordSurvivesTheImeRebuildOfTheWord() {
        val e = ed(mk("pink", "word"))
        tp.setHighlight(e, 4, null)
        edit(e, 0, 4, "wordc")
        assertEquals(mk("pink", "word") + "c", md(e))
    }

    @Test
    fun aColorChosenAtTheEndOfAPlainWordSurvivesTheImeRebuildOfTheWord() {
        val e = ed("word")
        tp.setHighlight(e, 4, HighlightColor.Pink)
        edit(e, 0, 4, "wordc")
        assertEquals("word" + mk("pink", "c"), md(e))
    }

    @Test
    fun movingTheCaretBringsTheDefaultBack() {
        val e = ed(mk("blue", "word") + " tail")
        tp.setHighlight(e, 10, HighlightColor.Pink)
        tp.onSelectionChanged(3, 3)
        assertEquals(HighlightColor.Blue, tp.highlightOf(e, 3))
        tp.onSelectionChanged(9, 9)
        assertEquals(null, tp.highlightOf(e, 9))
        edit(e, 9, 9, "z")
        assertEquals(mk("blue", "word") + " tailz", md(e))
    }

    @Test
    fun aNewParagraphDoesNotInheritTheHighlight() {
        val e = ed(mk("blue", "word"))
        edit(e, 4, 4, "\n")
        edit(e, 5, 5, "x")
        assertEquals(mk("blue", "word") + "\nx", md(e))
    }

    @Test
    fun aReplacementOfAColoredWordKeepsTheColorOfTheOldChars() {
        val e = ed("a " + mk("pink", "helo") + " b")
        edit(e, 2, 6, "hello")
        assertEquals("a " + mk("pink", "hello") + " b", md(e))
        val f = ed(mk("pink", "ab") + mk("blue", "cd"))
        edit(f, 0, 4, "abcdx")
        assertEquals(mk("pink", "ab") + mk("blue", "cdx"), md(f))
    }

    @Test
    fun aHighlightCannotBeChosenInsideCodeOrAMonoLine() {
        val e = ed("`code`")
        tp.setHighlight(e, 2, HighlightColor.Pink)
        assertEquals(null, tp.highlightOf(e, 2))
        val m = ed("```\nmono\n```")
        tp.setHighlight(m, 6, HighlightColor.Pink)
        assertEquals(null, tp.highlightOf(m, 6))
    }
}
