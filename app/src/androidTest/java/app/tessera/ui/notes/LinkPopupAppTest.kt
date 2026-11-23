package app.tessera.ui.notes

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.ClipboardBridge
import app.tessera.ui.editor.engine.TesseraEditText
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "Link" button and dialog (link spec §4.4) and a paste from the system menu (§4.6) in the real app, without a Compose test rule: under
 * one the format bar over the keyboard was seen not to come up at all (memory `compose-test-rule-gesture-artifact`); here the app runs on its
 * real clocks and the touches are injected into the window, as in [AppearanceAppTest].
 * - the keyboard up, a word selected with a long press, the bar's "Link" (in the bar's scrolling part: a swipe first), a tap in the field, the
 *   address typed, "Save": the word is a link in the saved note, the focus and the keyboard come back;
 * - "Remove" takes the link the caret is in off; a bad address keeps the dialog with the error; an address without a scheme gets https;
 *   "Cancel" changes nothing;
 * - a long press on an empty line shows the system menu; its "Paste" of an address makes a card.
 */
@HiltAndroidTest
class LinkPopupAppTest : AppearanceAppTest() {

    private fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)?.takeIf { it.isAttachedToWindow && it.layout != null }
        }
    }

    private fun md(e: TesseraEditText) = d.ui { e.markdown() }
    private fun saved(id: String) = runBlocking { noteDao.getById(id)?.content }

    private fun openNote(id: String, body: String): TesseraEditText {
        note(id, "Note", body = body)
        d.launch()
        d.tap(d.await("the note's card") { d.card(id) })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor") { editor() }
        d.settle(800)
        return e
    }

    /** The middle of the character at [offset] on the screen. */
    private fun at(e: TesseraEditText, offset: Int, dx: Float = 0f): Pair<Int, Int> = d.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(offset)
        val x = e.totalPaddingLeft - e.scrollX + (l.getPrimaryHorizontal(offset) + l.getPrimaryHorizontal((offset + 1).coerceAtMost(e.length()))) / 2f + dx
        val y = e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        (loc[0] + x).toInt() to (loc[1] + y).toInt()
    }

    private fun word(e: TesseraEditText, w: String) = at(e, d.ui { e.text.toString().indexOf(w) } + w.length / 2)

    /** A tap after the end of the last line: the editor in focus with the keyboard up. */
    private fun focusEnd(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.lineCount - 1
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(line) + 40f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        d.awaitIme()
        d.ui { e.setSelection(e.length()) }
        d.settle(400)
    }

    private fun longPress(p: Pair<Int, Int>) {
        d.shell("input swipe ${p.first} ${p.second} ${p.first} ${p.second} 1000")
        d.settle(800)
    }

    /** "Link" sits in the bar's scrolling part, out of a phone's frame: a swipe to the left over the bar first, as a user does. */
    private fun pressLink() {
        fun link() = d.descs(s(R.string.editor_link)).firstOrNull { d.onScreen(it) && !it.inPopup && it.bounds.right <= d.screenWidth() - d.dp(56f) }
        if (link() == null) {
            val italic = d.await("the Italic button") { d.descs(s(R.string.toolbar_italic)).firstOrNull { d.onScreen(it) } }
            d.shell("input swipe ${italic.bounds.centerX()} ${italic.bounds.centerY()} ${italic.bounds.centerX() - d.dp(200f)} ${italic.bounds.centerY()} 500")
            d.settle(600)
        }
        d.tap(d.await("the Link button") { link() })
        d.await("the Link dialog") { d.nodes().firstOrNull { it.inPopup && it.editable } }
        d.settle(600)
    }

    private fun field(): UiNode = d.nodes().first { it.inPopup && it.editable }

    /** The dialog is gone, the editor has the focus back and the keyboard is up again. */
    private fun assertBack(e: TesseraEditText, what: String) {
        d.awaitTrue("$what: the dialog closed") { !d.popupOpen() }
        val until = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < until && !(d.ui { e.isFocused } && d.imeTop() != null)) Thread.sleep(150)
        d.log("$what: focus ${d.ui { e.isFocused }}, keyboard ${d.imeTop() != null}, caret ${d.ui { e.selectionStart to e.selectionEnd }}")
        assertTrue("$what: the editor has the focus back", d.ui { e.isFocused })
        assertTrue("$what: the keyboard is up again", d.imeTop() != null)
    }

    @Test
    fun aWordSelectedWithALongPressBecomesALinkAndTheFocusAndTheKeyboardComeBack() {
        val e = openNote("qa-lp-save", "Hello world here")
        focusEnd(e)
        longPress(word(e, "world"))
        val sel = d.ui { e.selectionStart to e.selectionEnd }
        d.log("long press on \"world\": selection $sel, keyboard ${d.imeTop() != null}")
        assertEquals("the word is selected", 6 to 11, sel)
        d.save("lnk-popup-flow-1-selected")
        pressLink()
        d.save("lnk-popup-flow-2-new")
        assertEquals("a new link: the field is empty", "", field().text)
        assertTrue("no Remove for a new link", d.texts(s(R.string.link_remove)).none { it.inPopup })
        d.tap(field())
        d.awaitIme()
        d.type("developer.android.com")
        d.awaitTrue("the address typed") { field().text == "developer.android.com" }
        tapPopupButton(s(R.string.link_save))
        assertBack(e, "after Save")
        d.save("lnk-popup-flow-3-saved")
        val md = md(e)
        assertEquals("the selected word is the link", "Hello [world](https://developer.android.com) here", md)
        d.settle(1_500) // the editor's emit and the autosave
        assertEquals("saved", md, saved("qa-lp-save"))
    }

    @Test
    fun removeTakesTheLinkTheCaretIsInOff() {
        val e = openNote("qa-lp-remove", "Hello [world](https://example.com) here")
        focusEnd(e)
        d.tap(word(e, "world").first, word(e, "world").second) // typing: the caret goes into the link
        d.settle(600)
        pressLink()
        d.save("lnk-popup-existing")
        assertEquals("the field shows the link's address", "https://example.com", field().text)
        d.tap(d.texts(s(R.string.link_remove)).first { it.inPopup })
        assertBack(e, "after Remove")
        val md = md(e)
        assertEquals("the link is gone, the text stays", "Hello world here", md)
        d.settle(1_500)
        assertEquals("saved", md, saved("qa-lp-remove"))
    }

    @Test
    fun aBadAddressKeepsTheDialogWithTheErrorAndAnAddressWithoutASchemeGetsHttpsAndCancelChangesNothing() {
        val e = openNote("qa-lp-bad", "Hello world")
        focusEnd(e)
        pressLink()
        d.tap(field())
        d.awaitIme()
        d.type("not a link")
        d.awaitTrue("the address typed") { field().text == "not a link" }
        tapPopupButton(s(R.string.link_save))
        d.await("the error") { d.texts(s(R.string.link_invalid)).firstOrNull { it.inPopup } }
        d.save("lnk-popup-error")
        assertTrue("the dialog stays", d.popupOpen())
        assertEquals("nothing changed in the note", "Hello world", md(e))

        if (d.imeTop() == null) { d.tap(field()); d.awaitIme() }
        d.clearField(16)
        d.awaitTrue("an edit hides the error") { d.texts(s(R.string.link_invalid)).isEmpty() }
        d.type("example.com/path")
        d.awaitTrue("the address typed") { field().text == "example.com/path" }
        tapPopupButton(s(R.string.link_save))
        assertBack(e, "after Save without a scheme")
        val md = md(e)
        assertEquals("the address goes in at the caret as a link, with https", "Hello world[https://example.com/path](https://example.com/path)", md)

        pressLink()
        assertEquals("the caret at the link's end: its address", "https://example.com/path", field().text)
        tapPopupButton(s(R.string.link_cancel))
        assertBack(e, "after Cancel")
        assertEquals("Cancel changed nothing", md, md(e))
        d.settle(1_500)
        assertEquals("saved", md, saved("qa-lp-bad"))
    }

    /** The clickable items of the windows that are not the keyboard (the floating text menu is a window of its own). */
    private fun menu(): List<Pair<String, Rect>> = buildList {
        for (w in d.ua.windows) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            fun walk(n: AccessibilityNodeInfo) {
                val t = (n.text ?: n.contentDescription)?.toString()
                if (!t.isNullOrBlank() && n.isClickable) add(t to Rect().also { n.getBoundsInScreen(it) })
                for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
            }
            w.root?.let(::walk)
        }
    }

    private fun menuItem(label: String): Rect? {
        val until = SystemClock.uptimeMillis() + 3_000
        while (SystemClock.uptimeMillis() < until) {
            menu().firstOrNull { it.first.equals(label, ignoreCase = true) }?.let { return it.second }
            Thread.sleep(150)
        }
        return null
    }

    @Test
    fun aLongPressOnAnEmptyLineShowsTheMenuAndItsPasteOfAnAddressMakesACard() {
        val e = openNote("qa-lp-paste", "First\n\nLast")
        focusEnd(e)
        ClipboardBridge.forget()
        d.setClip(URL)
        // a finger well inside the empty line (40 dp in), as a user puts it
        longPress(at(e, 6, dx = d.dp(40f).toFloat()))
        val sel = d.ui { e.selectionStart to e.selectionEnd }
        val items = menu().map { it.first }
        d.log("long press 40 dp into the empty line: selection $sel, menu $items")
        d.save("lnk-paste-menu")
        val paste = menuItem("Paste")
        assertNotNull("a long press on the empty line shows Paste: $items", paste)
        d.tap(paste!!.centerX(), paste.centerY())
        d.settle(800)
        val md = md(e)
        d.log("Paste of the address into the empty line: $md")
        assertEquals("the address is a card on the empty line's place, an empty line after it", "First\n<$URL>\n\nLast", md)
        d.save("lnk-paste-card")
        d.settle(1_500)
        assertEquals("saved", md, saved("qa-lp-paste"))

        // the same at the very start of an empty line (a finger on the left edge of the text): logged for the report
        d.ui { e.setSelection(e.text.toString().length) }
        d.settle(300)
        val emptyAt = d.ui { e.text.toString().indexOf("\n\n") + 1 }
        longPress(at(e, emptyAt))
        d.log("long press at the left edge of an empty line: selection ${d.ui { e.selectionStart to e.selectionEnd }}, menu ${menu().map { it.first }}")
        d.save("lnk-paste-menu-left-edge")
    }

    /** The middle of the (first) card's line, across the text width. */
    private fun cardCenter(e: TesseraEditText): Pair<Int, Int> = d.ui {
        val ps = e.text.toString().indexOf(app.tessera.ui.editor.engine.spans.OBJECT_CHAR)
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(ps)
        (loc[0] + e.totalPaddingLeft + (e.width - e.totalPaddingLeft - e.totalPaddingRight) / 2) to
            (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2)
    }

    /**
     * A long press on a card (§4.5): the card's paragraph is selected whole, the system menu offers Cut and Copy, nothing opens; Copy puts the
     * address on the clipboard, and its Paste into an empty line of the app gives a card again.
     */
    @Test
    fun aLongPressOnACardSelectsItsParagraphWithTheMenuAndItsCopyPastesAsACard() {
        val e = openNote("qa-lp-card", "<https://example.com/copy>\n\nEnd")
        val monitor = app.tessera.ui.editor.screen.OpenMonitor()
        d.instrumentation.addMonitor(monitor)
        try {
            longPress(cardCenter(e))
            val sel = d.ui { e.selectionStart to e.selectionEnd }
            val items = menu().map { it.first }
            d.log("long press on the card: selection $sel, menu $items, opened ${monitor.opened}")
            d.save("lnk-card-long-press")
            assertEquals("a long press opens nothing", emptyList<String>(), monitor.opened.toList())
            assertEquals("the card's paragraph is selected", 0 to 1, sel)
            val copy = menuItem("Copy")
            assertNotNull("the menu offers Copy: $items", copy)
            assertTrue("the menu offers Cut: $items", items.any { it.equals("Cut", ignoreCase = true) })
            d.tap(copy!!.centerX(), copy.centerY())
        } finally {
            d.instrumentation.removeMonitor(monitor)
        }
        val clip = d.ui { ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() }
        d.log("clipboard after Copy: \"$clip\"")
        assertEquals("the plain text of a card is its address", "https://example.com/copy", clip)

        focusEnd(e)
        d.ui { e.setSelection(2) } // the empty line
        d.settle(400)
        longPress(at(e, 2, dx = d.dp(40f).toFloat()))
        val paste = menuItem("Paste")
        assertNotNull("Paste in the empty line's menu: ${menu().map { it.first }}", paste)
        d.tap(paste!!.centerX(), paste.centerY())
        d.settle(800)
        val md = md(e)
        d.log("the copied card pasted into the empty line: $md")
        d.save("lnk-card-copy-pasted")
        assertEquals("the copy is a card", 2, Regex("(?m)^<https://example\\.com/copy>$").findAll(md).count())
    }

    private companion object { const val URL = "https://developer.android.com/studio" }
}
