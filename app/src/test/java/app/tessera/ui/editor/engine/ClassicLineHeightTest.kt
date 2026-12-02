package app.tessera.ui.editor.engine

import android.graphics.Paint
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import app.tessera.core.text.notedoc.NoteMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ClassicLineHeightTest {
    private val bodyPx = 20f
    private val bodyLine = 30f
    private val extra = run {
        val fm = Paint().apply { typeface = Typeface.DEFAULT; textSize = bodyPx }.fontMetrics
        bodyLine - (fm.descent - fm.ascent)
    }
    private val scale = ClassicTypeScale(
        titleLineHeightPx = 44f,
        headingLineHeightPx = 38f,
        subheadingLineHeightPx = 30f,
        bodyLineHeightPx = bodyLine,
        titleWeight = 400,
        headingWeight = 400,
        subheadingWeight = 500,
        lineExtraPx = extra,
    )
    private val flat = EngineTestStyle.create().copy(
        titleSpaceTopPx = 0f, titleSpaceBottomPx = 0f, headingSpaceTopPx = 0f, headingSpaceBottomPx = 0f,
        blockEdgePx = 0f, listItemPaddingPx = 0f, quotePaddingVerticalPx = 0f, monoPaddingVerticalPx = 0f,
    )

    private fun lineHeights(md: String, style: EditorStyle, lineExtra: Float): List<Int> {
        val text = DocBinder.build(NoteMarkdown.parse(md), style)
        DocBinder.setObjectWidth(text, 400)
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = style.bodyTextSizePx; typeface = Typeface.DEFAULT }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 400)
            .setIncludePad(false)
            .setLineSpacing(lineExtra, 1f)
            .build()
        return (0 until layout.lineCount).map { layout.getLineBottom(it) - layout.getLineTop(it) }
    }

    private fun classicStyle() = flat.copy(bodyTextSizePx = bodyPx, classicScale = scale)

    @Test
    fun everyParagraphStyleGetsItsOwnLineHeight() {
        val md = "# title\n## heading\n### sub\nbody\n- item\n> quote\nlast\ntail"
        val heights = lineHeights(md, classicStyle(), extra)
        val expected = listOf(44, 38, 30, 30, 30, 30, 30)
        expected.forEachIndexed { i, h -> assertEquals("line $i", h.toFloat(), heights[i].toFloat(), 1f) }
    }

    @Test
    fun withoutTheScaleTheHeightsAreTheOnesOfTheFontMetrics() {
        val heights = lineHeights("# title\n## heading\nbody", flat.copy(bodyTextSizePx = bodyPx), 0f)
        listOf(40, 30, 24).forEachIndexed { i, h -> assertEquals("line $i", h.toFloat(), heights[i].toFloat(), 1f) }
    }

    @Test
    fun aWrappedTitleKeepsItsLineHeightOnEveryLineAndTheMarginsOnlyOnTheEdges() {
        val md = "intro\n# " + "wrapping words ".repeat(8).trim() + "\nouter\ntail"
        val spaced = EngineTestStyle.create().copy(bodyTextSizePx = bodyPx, classicScale = scale)
        val withMargins = lineHeights(md, spaced, extra)
        val withoutMargins = lineHeights(md, classicStyle(), extra)
        assertEquals(withoutMargins.size, withMargins.size)
        val titleLines = withMargins.size - 3
        assertTrue("the title wraps", titleLines >= 3)
        val title = 1 until 1 + titleLines
        title.forEach { i -> assertEquals("flat line $i", 44f, withoutMargins[i].toFloat(), 1f) }
        title.forEachIndexed { n, i ->
            val gained = withMargins[i] - withoutMargins[i]
            when (n) {
                0 -> assertTrue("first line gains the top margin: $gained", gained > 0)
                titleLines - 1 -> assertTrue("last line gains the bottom margin: $gained", gained > 0)
                else -> assertEquals("middle line $i", 0, gained)
            }
        }
    }

    @Test
    fun aQuoteLastInTheTextKeepsItsFullLineHeight() {
        val heights = lineHeights("intro\n> quote", classicStyle(), extra)
        assertEquals(30f, heights.last().toFloat(), 1f)
    }

    @Test
    fun aTitleFollowedByAnEmptyLastParagraphKeepsItsFullLineHeight() {
        val heights = lineHeights("# title\n", classicStyle(), extra)
        assertEquals(44f, heights.first().toFloat(), 1f)
    }
}
