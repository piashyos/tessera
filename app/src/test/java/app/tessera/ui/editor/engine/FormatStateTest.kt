package app.tessera.ui.editor.engine

import app.tessera.core.text.notedoc.HighlightColor
import android.text.SpannableStringBuilder
import app.tessera.core.text.notedoc.ListType
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.NoteMarkdown
import app.tessera.core.text.notedoc.ParagraphKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FormatStateTest {
    private val style = EngineTestStyle.create()
    private val tp = TypingAttributes(style)

    /** The state at the markers of [md] (a caret or a selection). */
    private fun state(md: String, inSel: String = ""): FormatState {
        val f = EditFixture(md, inSel, style)
        return FormatState.of(f.e, f.selStart, f.selEnd, tp)
    }

    private fun single(k: ParagraphKind) = ParagraphFormat.Single(k)

    @Test
    fun theKindAtTheCaret() {
        assertEquals(single(ParagraphKind.Heading), state("## a‸b").paragraph)
        assertEquals(single(ParagraphKind.Body), state("a‸b").paragraph)
        assertEquals(single(ParagraphKind.Mono), state("```\na‸\n```").paragraph)
        assertEquals(single(ParagraphKind.ListItem(ListType.Check, 1, true)), state("    - [x] a‸").paragraph)
    }

    @Test
    fun anEmptyLastItemHasItsKind() {
        assertEquals(single(ParagraphKind.ListItem(ListType.Bullet, 0)), state("- a\n- ‸").paragraph)
    }

    @Test
    fun differentKindsUnderASelectionAreMixed() {
        assertEquals(ParagraphFormat.Mixed, state("## «a\nb»").paragraph)
        assertEquals(ParagraphFormat.Mixed, state("- «a\n1. b»").paragraph)
    }

    @Test
    fun listItemsOfOneTypeAreOneKindWhateverTheirLevel() {
        assertEquals(single(ParagraphKind.ListItem(ListType.Bullet, 0)), state("- «a\n    - b»").paragraph)
    }

    @Test
    fun aSelectionEndingAtTheStartOfAParagraphDoesNotTouchIt() {
        assertEquals(single(ParagraphKind.Heading), state("## «a\n»b").paragraph)
    }

    @Test
    fun objectsAreLeftOutOfTheKind() {
        assertEquals(single(ParagraphKind.Title), state("# a\n---\n# b", "0-5").paragraph)
        assertEquals(single(ParagraphKind.Body), state("---", "0").paragraph)
    }

    @Test
    fun marksAreActiveWhenTheyCoverTheWholeSelection() {
        assertEquals(setOf(Mark.Bold), state("«**ab**»").marks)
        assertEquals(emptySet<Mark>(), state("«**a**b»").marks)
        assertEquals(setOf(Mark.Bold, Mark.Italic), state("«***ab***»").marks)
    }

    @Test
    fun lineBreaksMonoLinesAndObjectsDoNotBreakAMultiParagraphSelection() {
        assertEquals(setOf(Mark.Bold), state("«**a**\n**b**»").marks)
        assertEquals(setOf(Mark.Bold), state("«**a**\n```\nm»\n```").marks)
        assertEquals(setOf(Mark.Bold), state("**a**\n---\n**b**", "0-5").marks)
    }

    @Test
    fun withoutASelectionTheMarksAreTheTypingAttributes() {
        val f = EditFixture("**ab**‸", "", style)
        assertEquals(setOf(Mark.Bold), FormatState.of(f.e, f.selStart, f.selEnd, tp).marks)
        tp.toggle(f.e, f.selStart, Mark.Bold)
        tp.toggle(f.e, f.selStart, Mark.Italic)
        assertEquals(setOf(Mark.Italic), FormatState.of(f.e, f.selStart, f.selEnd, tp).marks)
        tp.onSelectionChanged(0, 0)
        assertEquals(setOf(Mark.Bold), FormatState.of(f.e, f.selStart, f.selEnd, tp).marks)
    }

    @Test
    fun legacyCodeIsNotATypingAttribute() {
        assertEquals(emptySet<Mark>(), state("`a`‸").marks)
        assertEquals(setOf(Mark.Code), state("«`a`»").marks)
    }

    @Test
    fun indentAndOutdentFollowTheLevels() {
        assertEquals(true to false, state("- a‸").let { it.canIndent to it.canOutdent })
        assertEquals(true to true, state("    - a‸").let { it.canIndent to it.canOutdent })
        assertEquals(false to true, state("                - a‸").let { it.canIndent to it.canOutdent })
        assertEquals(false to false, state("a‸").let { it.canIndent to it.canOutdent })
        assertEquals(true to true, state("«- a\n                - b»").let { it.canIndent to it.canOutdent })
    }

    @Test
    fun undoRedoAreFilledByTheHostAndEmptyIsTheDefault() {
        val s = state("a‸")
        assertEquals(false to false, s.canUndo to s.canRedo)
        assertEquals(FormatState(), FormatState.Empty)
    }

    private fun mk(c: String, t: String) = "<mark class=\"$c\">$t</mark>"

    @Test
    fun highlightIsNoneSingleOrMixedByTheCoverOfTheSelection() {
        assertEquals(HighlightSelection.None, state("«ab cd»").highlight)
        assertEquals(HighlightSelection.Single(HighlightColor.Pink), state("«${mk("pink", "ab cd")}»").highlight)
        assertEquals(HighlightSelection.Mixed, state("«${mk("pink", "ab")} ${mk("blue", "cd")}»").highlight)
        assertEquals(HighlightSelection.Mixed, state("«${mk("pink", "ab")} cd»").highlight)
        assertEquals(HighlightSelection.Mixed, state("«${mk("pink", "ab")}${mk("blue", "cd")}»").highlight)
        assertEquals(HighlightSelection.Single(HighlightColor.Blue), state("${mk("blue", "ab")}‸ cd").highlight)
    }

    @Test
    fun highlightIsActiveWhenTheWholeSelectionIsColored() {
        assertEquals(true, state("«${mk("pink", "ab")}»").highlightActive)
        assertEquals(true, state("«${mk("pink", "ab")}\n${mk("blue", "cd")}»").highlightActive)
        assertEquals(false, state("«${mk("pink", "ab")} cd»").highlightActive)
        assertEquals(false, state("«ab»").highlightActive)
        assertEquals(false, state("a‸b").highlightActive)
    }

    private fun withTyping(md: String, apply: (EditFixture) -> Unit): FormatState {
        val f = EditFixture(md, "", style)
        apply(f)
        return FormatState.of(f.e, f.selStart, f.selEnd, tp)
    }

    @Test
    fun aColoredWordAndAMonoParagraphUnderOneSelectionAreActiveAndOneColor() {
        val s = state("«${mk("pink", "ab")}\n```\ncode\n```»")
        assertEquals(true, s.highlightActive)
        assertEquals(HighlightSelection.Single(HighlightColor.Pink), s.highlight)
    }

    @Test
    fun twoColorsAroundAMonoParagraphAreMixedAndStillActive() {
        val s = state("«${mk("pink", "ab")}\n```\ncode\n```\n${mk("blue", "cd")}»")
        assertEquals(HighlightSelection.Mixed, s.highlight)
        assertEquals(true, s.highlightActive)
    }

    @Test
    fun aColoredWordTouchingTheCaretMakesTheButtonActive() {
        assertEquals(true, state("${mk("pink", "ab")}‸ cd").highlightActive)
    }

    @Test
    fun aColorChosenAtACaretMakesTheButtonActiveAndNoneTakesItAway() {
        val chosen = withTyping("ab ‸cd") { tp.setHighlight(it.e, it.selStart, HighlightColor.Pink) }
        assertEquals(true, chosen.highlightActive)
        assertEquals(HighlightSelection.Single(HighlightColor.Pink), chosen.highlight)
        val none = withTyping("${mk("pink", "ab")}‸") { tp.setHighlight(it.e, it.selStart, null) }
        assertEquals(false, none.highlightActive)
        assertEquals(HighlightSelection.None, none.highlight)
    }

    @Test
    fun theMarksOfTheStateDoNotHoldAHighlight() {
        assertEquals(setOf(Mark.Bold), state("«**${mk("pink", "ab")}**»").marks)
    }

    @Test
    fun theHighlightButtonWorksLikeTheLinkButtonAndNotInsideCode() {
        assertEquals(true, state("«ab»").canHighlight)
        assertEquals(false, state("```\nm‸\n```").canHighlight)
        assertEquals(false, state("«```\nmono\n```»").canHighlight)
        assertEquals(false, state("---", "0").canHighlight)
        assertEquals(true, state("«a\n```\nm»\n```").canHighlight)
        assertEquals(false, state("`co‸de`").canHighlight)
        assertEquals(true, state("`code`‸").canHighlight)
        assertEquals(true, state("«`code`»").canHighlight)
    }
}
