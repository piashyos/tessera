package app.tessera.ui.editor.engine

import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.customview.widget.ExploreByTouchHelper
import app.tessera.ui.editor.engine.spans.ObjectSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The link card in the engine (link spec §4.5, §4.6): its height, its data and the life of the loads, the tap, the long press, TalkBack, the paste rule. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TesseraEditTextCardTest {

    private val md = "above\n<https://x.io/p>\nbelow"
    private val meta = LinkCardContent("A page", "X", null)
    private val full = LinkCardContent("A page", "X", FakeImageSource.drawable(64, 64))

    private fun host(md: String = this.md, source: FakeLinkCardSource = FakeLinkCardSource()): Pair<HostFixture, FakeLinkCardSource> {
        val h = HostFixture(md)
        h.view.linkCardSource = source
        h.layout()
        return h to source
    }

    private fun spans(h: HostFixture) = h.text.getSpans(0, h.text.length, ObjectSpan::class.java).filter { it.card != null }
    private fun content(h: HostFixture) = spans(h).single().card!!.content
    private fun cardLineHeight(h: HostFixture): Int {
        val l = h.view.layout
        val line = l.getLineForOffset(h.at("￼"))
        return l.getLineBottom(line) - l.getLineTop(line)
    }

    // ---- height and data ----

    @Test fun theCardHasItsOwnHeightInEveryStateAndTheDataThatComesDoesNotChangeIt() {
        val (h, src) = host()
        val heightBefore = h.view.layout.height
        val line = cardLineHeight(h)
        assertTrue("the card is as high as the style says", line >= EngineTestStyle.create().cardHeightPx.toInt())
        assertEquals(1, src.pending.size)
        src.deliver(src.pending.single(), meta)
        h.layout()
        assertEquals(heightBefore, h.view.layout.height)
        assertEquals(line, cardLineHeight(h))
        assertEquals(meta, content(h))
        src.deliver(src.requests.single(), full, final = true)
        h.layout()
        assertEquals(heightBefore, h.view.layout.height)
        assertEquals(line, cardLineHeight(h))
        assertEquals(full, content(h))
    }

    @Test fun whatTheMemoryHasIsShownAtOnceAndAsksNothing() {
        val src = FakeLinkCardSource().apply { memory["https://x.io/p"] = full }
        val (h, _) = host(source = src)
        assertEquals(full, content(h))
        assertTrue(src.requests.isEmpty())
    }

    @Test fun theAnswerDoesNotChangeTheDocument() {
        val (h, src) = host()
        val before = h.md()
        src.deliver(src.requests.single(), full, final = true)
        assertEquals(before, h.md())
        h.pass(1000)
        assertTrue("no edit goes out", h.emitted.isEmpty())
        assertTrue(!h.view.formatState().canUndo)
    }

    @Test fun aNewThemeKeepsWhatTheCardHasAndTheLoadInFlight() {
        val (h, src) = host()
        src.deliver(src.requests.single(), meta)
        h.view.editorStyle = h.view.editorStyle.copy(cardTitleColor = 0xFF123456.toInt())
        assertEquals(meta, content(h))
        assertEquals(0xFF123456.toInt(), spans(h).single().style.cardTitleColor)
        src.deliver(src.requests.single(), full, final = true)
        assertEquals("the load still reaches the span that stands in the text", full, content(h))
        assertEquals(1, src.requests.size)
    }

    // ---- the life of the loads ----

    @Test fun aRebuildTakesOverTheLoadAndAsksNothingAgain() {
        val (h, src) = host()
        h.view.setMarkdown("$md\nmore")
        assertEquals("the load of the old span is the new span's", 1, src.requests.size)
        assertTrue(!src.requests.single().cancelled)
        src.deliver(src.requests.single(), full, final = true)
        assertEquals(full, content(h))
    }

    @Test fun anUndoShowsWhatTheCardHadWithoutBlinkingOrAskingAgain() {
        val (h, src) = host()
        src.deliver(src.requests.single(), full, final = true)
        h.caret(h.text.length)
        h.ic().commitText("z", 1)
        h.pass(1000)
        h.view.undo()
        assertEquals(full, content(h))
        h.view.redo()
        assertEquals(full, content(h))
        assertEquals(1, src.requests.size)
    }

    @Test fun aLoadThatNoNewSpanTookIsCancelled() {
        val (h, src) = host()
        h.view.setMarkdown("nothing here")
        assertTrue(src.requests.single().cancelled)
    }

    @Test fun deletingTheCardCancelsItsLoadAndALateAnswerIsThrownAway() {
        val (h, src) = host()
        val r = src.requests.single()
        val ps = h.at("￼")
        h.select(ps, ps + 1)
        h.key(android.view.KeyEvent.KEYCODE_DEL)
        assertTrue(!h.text.contains('￼'))
        assertTrue(r.cancelled)
        src.deliver(r, full) // must not throw
        assertEquals("above\nbelow", h.md())
    }

    @Test fun aCardThatIsPastedAsAFragmentAsksForItsOwnData() {
        val (h, src) = host()
        val ps = h.at("￼")
        h.select(ps, ps + 1)
        h.view.onTextContextMenuItem(android.R.id.copy)
        h.caret(h.text.length)
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals(2, spans(h).size)
        assertTrue(src.requests.size >= 1)
        src.deliver(src.pending.last(), meta, final = true)
        assertEquals("the copy of a card inside the app is a card", 2, spans(h).size)
    }

    // ---- paste (§4.6) ----

    @Test fun anAddressPastedIntoAnEmptyBodyLineIsACard() {
        val (h, src) = host("")
        h.view.setClip("  https://x.io/a?b=1 \n")
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("<https://x.io/a?b=1>\n", h.md())
        assertEquals("the caret is in the line after the card", h.text.length, h.view.selectionStart)
        assertEquals(1, src.requests.size)
    }

    @Test fun anAddressPastedAmongTextOrOverASelectionOrAsPlainTextIsText() {
        val (h, _) = host("abc")
        h.view.setClip("https://x.io/a")
        h.caret(1)
        h.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("a" + "https://x.io/a" + "bc", h.text.toString())

        val (h2, _) = host("")
        h2.view.setClip("https://x.io/a")
        h2.view.onTextContextMenuItem(android.R.id.pasteAsPlainText)
        assertEquals("https://x.io/a", h2.md())

        val (h3, _) = host("xyz")
        h3.view.setClip("https://x.io/a")
        h3.select(0, 3)
        h3.view.onTextContextMenuItem(android.R.id.paste)
        assertEquals("https://x.io/a", h3.md())
    }

    @Test fun twoAddressesOrAddressWithTextOrAListItemLineAreText() {
        for ((clip, md) in listOf("https://a.io https://b.io" to "", "see https://a.io" to "", "https://a.io" to "- ", "example.com" to "")) {
            val (h, _) = host(md)
            h.view.setClip(clip)
            h.caret(h.text.length)
            h.view.onTextContextMenuItem(android.R.id.paste)
            assertTrue("<$clip> into <$md>: ${h.md()}", spans(h).isEmpty())
        }
    }

    @Test fun anAddressThatAnImeCommitsStaysText() {
        val (h, _) = host("")
        h.ic().commitText("https://x.io/a", 1)
        assertEquals("https://x.io/a", h.md())
    }

    // ---- taps, long press, TalkBack ----

    private fun tap(h: HostFixture, ms: Long = 30) {
        val r = h.view.cardZones().single().rect
        val x = r.exactCenterX()
        val y = r.exactCenterY()
        val t = SystemClock.uptimeMillis()
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, MotionEvent.ACTION_UP, x, y, 0))
    }

    @Test fun aTapOpensTheCardInEveryMode() {
        val (h, _) = host()
        val opened = ArrayList<String>().also { h.view.onOpenLink = { u -> it += u } }
        tap(h)
        assertEquals(listOf("https://x.io/p"), opened)
        h.view.imeShown = { true }
        h.view.requestFocus()
        tap(h)
        assertEquals("also while typing: a card has no text for a caret", 2, opened.size)
        h.view.editable = false
        tap(h)
        assertEquals(3, opened.size)
        tap(h, ms = 2000)
        assertEquals("a long press opens nothing", 3, opened.size)
    }

    @Test fun aLongPressOnTheCardSelectsItsParagraph() {
        val (h, _) = host()
        val r = h.view.cardZones().single().rect
        val t = SystemClock.uptimeMillis()
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY(), 0))
        runCatching { h.view.performLongClick() } // the platform part (menu) needs a parent window; the selection is set before it
        val ps = h.at("￼")
        assertEquals(ps to ps + 1, h.view.selectionStart to h.view.selectionEnd)
    }

    @Test fun talkBackHearsTheTitleAndAClickOpens() {
        val (h, src) = host()
        val opened = ArrayList<String>().also { h.view.onOpenLink = { u -> it += u } }
        val helper = ViewCompat.getAccessibilityDelegate(h.view) as ExploreByTouchHelper
        val provider = helper.getAccessibilityNodeProvider(h.view)!!
        val ps = h.at("￼")
        assertEquals("Link: x.io/p", provider.createAccessibilityNodeInfo(ps)!!.contentDescription.toString())
        src.deliver(src.requests.single(), meta)
        assertEquals("Link: A page", provider.createAccessibilityNodeInfo(ps)!!.contentDescription.toString())
        assertTrue(provider.performAction(ps, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals(listOf("https://x.io/p"), opened)
        h.view.editable = false
        assertTrue("in the view mode too", provider.performAction(ps, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals(2, opened.size)
    }

    @Test fun withoutASourceTheCardShowsItsAddress() {
        val h = HostFixture(md)
        val span = spans(h).single()
        assertEquals("x.io/p" to "x.io", span.cardTexts())
        assertNotNull(span.card)
        assertNull(span.card!!.content)
    }

    @Test fun withALargeFontTheTextOfTheCardFitsAndTheHeightIsTheSameBeforeAndAfterTheData() {
        val style = EngineTestStyle.create().copy(cardHeightPx = 10f, cardTitleSizePx = 40f, cardDomainSizePx = 34f) // sizes of a 200 % font scale on a 20 px body
        val src = FakeLinkCardSource()
        val h = HostFixture(md, style = style)
        h.view.linkCardSource = src
        h.layout()
        val span = spans(h).single()
        val title = android.text.TextPaint().apply { textSize = 40f; typeface = android.graphics.Typeface.DEFAULT_BOLD }.fontMetrics
        val domain = android.text.TextPaint().apply { textSize = 34f; typeface = android.graphics.Typeface.DEFAULT }.fontMetrics
        val pad = style.cardPaddingPx
        val textBlock = 2 * (title.descent - title.ascent) + pad / 2 + (domain.descent - domain.ascent)
        assertTrue("the text block (${textBlock}) fits in the card (${span.cardHeightPx()}) less its padding", textBlock <= span.cardHeightPx() - 2 * pad + 0.5f)
        assertEquals("the height is what the text needs when that is more than the style's", (textBlock + 2 * pad).toInt(), span.cardHeightPx())
        val before = cardLineHeight(h)
        src.deliver(src.requests.single(), LinkCardContent("A very long title of a page that takes two lines and more", "Example", null), final = true)
        h.layout()
        assertEquals(before, cardLineHeight(h))
        assertEquals(span.cardHeightPx(), h.view.cardZones().single().rect.height())
    }

    @Test fun withTheDefaultFontTheCardKeepsTheEightyOfTheStyle() {
        val (h, _) = host()
        assertEquals(EngineTestStyle.create().cardHeightPx.toInt(), spans(h).single().cardHeightPx())
    }

    @Test fun aLongClickWithoutATouchAfterTheCardIsGoneSelectsNothingAndDoesNotThrow() {
        val (h, _) = host()
        val r = h.view.cardZones().single().rect
        val t = SystemClock.uptimeMillis()
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY(), 0))
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY(), 0))
        // the gesture is over: a TalkBack long click does not read it
        h.caret(0)
        runCatching { h.view.performLongClick() }
        assertEquals(0 to 0, h.view.selectionStart to h.view.selectionEnd)
        // the card goes (a key, an undo) while a gesture on it is still remembered
        h.view.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY(), 0))
        h.view.setMarkdown("short")
        h.caret(0)
        runCatching { h.view.performLongClick() }.onFailure { assertTrue("not an index error: $it", it !is IndexOutOfBoundsException) }
        assertEquals(0 to 0, h.view.selectionStart to h.view.selectionEnd)
    }
}
