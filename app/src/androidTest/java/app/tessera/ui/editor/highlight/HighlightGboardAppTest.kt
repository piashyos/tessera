package app.tessera.ui.editor.highlight

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import app.tessera.ui.editor.engine.TesseraEditText
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class HighlightGboardAppTest : HighlightApp() {

    private fun suggestions(): List<Pair<String, Rect>> {
        val nodes = buildList {
            fun walk(n: AccessibilityNodeInfo) { add(n); for (i in 0 until n.childCount) n.getChild(i)?.let(::walk) }
            d.ua.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root?.let(::walk)
        }
        val firstRow = gboardKey("q")?.top ?: return emptyList()
        return nodes.mapNotNull { n ->
            val t = (n.text ?: n.contentDescription)?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val b = Rect().also { n.getBoundsInScreen(it) }
            if (b.bottom > firstRow || b.isEmpty) null else t to b
        }
    }

    private fun awaitSuggestion(word: String): Pair<String, Rect>? {
        val until = System.currentTimeMillis() + 6_000
        while (System.currentTimeMillis() < until) {
            suggestions().firstOrNull { it.first.equals(word, ignoreCase = true) }?.let { return it }
            Thread.sleep(300)
        }
        return null
    }

    private fun tapEndOf(e: TesseraEditText, offset: Int) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.getLineForOffset(offset)
            (loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(offset) - 2f).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        d.settle(1_500)
    }

    @Test
    fun gboardRecomposingAColoredWordKeepsItColored() {
        skin(classic = false)
        val e = openNote("r22-recompose", "Start <mark class=\"pink\">colored</mark> end")
        focusEnd(e)
        val w = range(e, "colored")
        tapEndOf(e, w.first + 3)
        d.log("R22 recompose: caret ${sel(e)} in $w")
        gboardType("x")
        d.settle(800)
        val md = md(e)
        d.log("R22 recompose: a letter typed inside the colored word: $md")
        shot("r22-recompose")
        assertTrue("R22: the letter landed inside the word: $md", Regex("^Start <mark class=\"pink\">[a-z]{8}</mark> end$").matches(md))
    }

    @Test
    fun gboardAutocorrectAndASuggestionKeepTheColorOfTheWord() {
        skin(classic = false)
        val e = openNote("r22-correct", "Start <mark class=\"pink\">teh</mark>")
        focusEnd(e)
        val w = range(e, "teh")
        tapEndOf(e, w.second)
        val pick = awaitSuggestion("the")
        d.log("R22: suggestions at the end of the colored \"teh\": ${suggestions().map { it.first }}, caret ${sel(e)}")
        shot("r22-suggestions")
        assertTrue("R22: Gboard offers \"the\" for the colored \"teh\" (the strip in r22-suggestions.png)", pick != null)
        d.tap(pick!!.second.centerX(), pick.second.centerY())
        d.settle(1_200)
        val md = md(e)
        d.log("R22: after picking the suggestion \"the\": $md")
        shot("r22-suggestion-picked")
        assertTrue("R22: the picked suggestion replaced the word and stays pink: $md", Regex("^Start <mark class=\"pink\">the ?</mark> ?$").matches(md))

        d.close()
        val pink = typeTehAndSpaceBetweenTwoSpaces("r22-auto", "Start <mark class=\"pink\">one  two</mark> end")
        d.close()
        val plain = typeTehAndSpaceBetweenTwoSpaces("r22-auto-plain", "Start one  two end")
        d.log("R22 autocorrect, the colored note first: colored $pink, plain $plain")
        assertEquals("R22 control: Gboard autocorrects a typed \"teh\" in plain text", "Start one the  two end", plain)
        assertEquals("R22: Gboard autocorrected the typed \"teh\" inside the pink run and the word stays pink", "Start <mark class=\"pink\">one the  two</mark> end", pink)
    }

    private fun typeTehAndSpaceBetweenTwoSpaces(name: String, body: String): String {
        val e = openNote(name, body)
        focusEnd(e)
        val gap = range(e, "one ").second
        tapEndOf(e, gap)
        d.ui { e.setSelection(gap) }
        d.settle(800)
        d.log("$name: caret ${sel(e)} between the two spaces")
        gboardType("teh")
        d.settle(600)
        d.log("$name: typed \"teh\" on Gboard keys: ${md(e)}, strip ${suggestions().map { it.first }}")
        shot("$name-typed")
        gboardType(" ")
        d.settle(1_200)
        val md = md(e)
        d.log("$name: Space after the typed \"teh\": $md")
        shot(name)
        return md
    }

    @Test
    fun aReplacementOfAColoredWordThroughTheInputConnectionKeepsItColored() {
        skin(classic = false)
        val e = openNote("r22-ic", "Start <mark class=\"pink\">helo</mark> end")
        focusEnd(e)
        val w = range(e, "helo")
        d.ui {
            val ic = e.onCreateInputConnection(EditorInfo())!!
            e.setSelection(w.second)
            ic.setComposingRegion(w.first, w.second)
            ic.setComposingText("hello", 1)
            ic.finishComposingText()
        }
        d.settle(800)
        assertEquals("R22 floor: a replaced word (autocorrect, a suggestion) keeps the color", "Start <mark class=\"pink\">hello</mark> end", md(e))
        d.ui {
            val ic = e.onCreateInputConnection(EditorInfo())!!
            val s = e.text.toString().indexOf("hello")
            ic.setComposingRegion(s, s + 5)
            ic.commitText("help", 1)
        }
        d.settle(800)
        assertEquals("R22 floor: a committed replacement keeps the color", "Start <mark class=\"pink\">help</mark> end", md(e))
    }
}
