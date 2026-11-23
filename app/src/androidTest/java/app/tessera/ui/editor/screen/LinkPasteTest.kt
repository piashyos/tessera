package app.tessera.ui.editor.screen

import android.content.ClipData
import android.content.ClipboardManager
import app.tessera.ui.editor.engine.ClipboardBridge
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.AutoLinkSpan
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An address from the clipboard in the real app (link spec §4.6): pasted into text, pasted "as plain text", or committed by the keyboard
 * (Gboard's clipboard chip) it is text — a bare address that is highlighted, not a card. Into an empty line from the system menu: LinkPopupAppTest.
 * The clipboard holds text of another app ([ClipboardBridge.forget]: not the editor's own fragment).
 */
@HiltAndroidTest
class LinkPasteTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }

    private fun clip(e: TesseraEditText, s: String) {
        ClipboardBridge.forget()
        app.ui { app.activity().getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, s)) }
        f.awaitNoClipboardOverlay()
        app.settle(300)
    }

    private fun open(id: String, md: String): TesseraEditText {
        app.launch()
        app.seed(id, md, BASE)
        val e = app.open(id)
        f.focusEnd(e, Gboard(app))
        return e
    }

    @Test
    fun anAddressPastedIntoTextAsPlainTextOrByTheKeyboardIsHighlightedText() {
        val e = open("qa-paste-text", "Some text here\n\nMid\n\nEnd")
        // into text
        clip(e, "$URL ")
        app.ui { e.setSelection(5) }
        app.ui { e.onTextContextMenuItem(android.R.id.paste) }
        app.settle(800)
        val md1 = app.md(e)
        f.log("paste into text: $md1")
        assertEquals("text, not a card", "Some $URL text here\n\nMid\n\nEnd", md1)
        val auto = app.ui { e.text!!.getSpans(0, e.length(), AutoLinkSpan::class.java).map { e.text!!.getSpanStart(it) to e.text!!.getSpanEnd(it) } }
        assertEquals("the bare address is highlighted", listOf(5 to 5 + URL.length), auto)

        // "paste as plain text" into the first empty line
        clip(e, URL)
        app.ui { e.setSelection(e.text.toString().indexOf("\n\n") + 1) }
        app.ui { e.onTextContextMenuItem(android.R.id.pasteAsPlainText) }
        app.settle(800)
        val md2 = app.md(e)
        f.log("paste as plain text into the empty line: $md2")
        assertEquals("\"as plain text\" is text even in an empty line", "Some $URL text here\n$URL\nMid\n\nEnd", md2)

        // the keyboard's clipboard chip (Gboard commits the text) into the second empty line
        clip(e, URL2)
        app.ui { e.setSelection(e.text.toString().indexOf("\n\n") + 1) }
        app.settle(800)
        val kb = Gboard(app)
        val chips = kb.suggestions()
        f.log("Gboard strip with $URL2 on the clipboard: ${chips.map { it.first }}")
        val chip = chips.firstOrNull { it.first.contains("example.net") }
        if (chip != null) {
            kb.tap(chip.second)
            app.settle(800)
            val md3 = app.md(e)
            f.log("Gboard clipboard chip into the empty line: $md3")
            assertTrue("the chip's address is text: $md3", md3.contains("Mid\n$URL2") && !md3.contains("<$URL2>"))
        } else {
            f.log("no clipboard chip in Gboard's strip: the keyboard path is checked with commitText (what a chip sends)")
            app.ime(e) { commitText(URL2, 1) }
            app.settle(800)
            val md3 = app.md(e)
            f.log("commitText of the address into the empty line: $md3")
            assertEquals("a committed address is text", "Some $URL text here\n$URL\nMid\n$URL2\nEnd", md3)
        }
        val md = app.md(e)
        app.back()
        assertEquals("saved", md, app.entity("qa-paste-text")!!.content)
    }

    private companion object {
        const val BASE = 1_700_000_000_000L
        const val URL = "https://developer.android.com/studio"
        const val URL2 = "https://example.net/clip"
    }
}
