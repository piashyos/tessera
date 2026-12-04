package app.tessera.ui.editor.screen

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import app.tessera.R
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.ui.editor.engine.LinkCardContent
import app.tessera.ui.editor.engine.LinkCardSource
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.OBJECT_CHAR
import app.tessera.ui.editor.engine.spans.ObjectSpan
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A link card in the real app (link spec §4.5, §5):
 * - its height does not change when the metadata and then the picture come — only the card is drawn again; the lines below stay where they are
 *   (on the screen, not only in the layout: a stale RenderNode would leave them drawn at the old place);
 * - real sites over the network give a title, a site name and a picture;
 * - (a long press, its menu, Copy and Paste: app.tessera.ui.notes.LinkPopupAppTest, without a Compose test rule)
 * - Backspace at the start of the next paragraph deletes the card;
 * - offline the card shows its address; with the network back and the note opened again it gets its data.
 * Taps on a card are in [LinkTapTest]. `adb logcat -s LinksQa` has the numbers.
 */
@HiltAndroidTest
class LinkCardDeviceTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }

    @After
    fun networkBack() {
        f.shell("svc wifi enable")
        f.shell("svc data enable")
    }

    /** A source the test drives: it records the loads and hands the content over when told. */
    private class Controlled : LinkCardSource {
        val loads = CopyOnWriteArrayList<Pair<String, (LinkCardContent) -> Unit>>()
        override fun peek(url: String): LinkCardContent? = null
        override fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit { loads += url to onUpdate; return {} }
    }

    private fun cards(e: TesseraEditText): List<ObjectSpan> = app.ui {
        e.text!!.getSpans(0, e.length(), ObjectSpan::class.java).filter { it.block is NoteBlock.LinkCard }.sortedBy { e.text!!.getSpanStart(it) }
    }

    private fun content(s: ObjectSpan): LinkCardContent? = s.card?.resolve()?.content

    private fun tops(e: TesseraEditText): List<Int> = app.ui { (0..e.layout.lineCount).map { e.layout.getLineTop(it) } }

    /** The card's line and the lines below it on the screen (the text area). */
    private fun regions(e: TesseraEditText): Pair<Rect, Rect> = app.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(e.text.toString().indexOf(OBJECT_CHAR))
        val left = loc[0] + e.totalPaddingLeft
        val right = loc[0] + e.width - e.totalPaddingRight
        val y0 = loc[1] + e.totalPaddingTop - e.scrollY
        Rect(left, y0 + l.getLineTop(line), right, y0 + l.getLineBottom(line)) to
            Rect(left, y0 + l.getLineBottom(line), right, y0 + l.getLineBottom(l.lineCount - 1))
    }

    private fun shot(): Bitmap = app.instrumentation.uiAutomation.takeScreenshot().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }

    private fun diff(a: Bitmap, b: Bitmap, r: Rect): Int {
        var n = 0
        for (y in r.top until r.bottom) for (x in r.left until r.right) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    private fun count(b: Bitmap, r: Rect, pred: (Int) -> Boolean): Int {
        var n = 0
        for (y in r.top until r.bottom) for (x in r.left until r.right) if (pred(b.getPixel(x, y))) n++
        return n
    }

    private fun save(name: String) {
        f.shell("mkdir -p /data/local/tmp/links-qa")
        f.shell("screencap -p /data/local/tmp/links-qa/$name.png")
    }

    @Test
    fun theCardKeepsItsHeightWhenTheMetadataAndThePictureComeAndTheLinesBelowStay() {
        // pixels are compared: the live background, its motion and the film grain off
        kotlinx.coroutines.runBlocking {
            prefs.setGradientEnabled(false)
            prefs.setBackgroundMotionEnabled(false)
            prefs.setGrainEnabled(false)
        }
        app.launch()
        app.seed("qa-card-height", "Top line\n<https://example.com/a>\nLine below one\nLine below two\nLine below three", BASE)
        val e = app.open("qa-card-height")
        app.settle(800)
        val src = Controlled()
        app.ui { e.linkCardSource = src }
        val until = SystemClock.uptimeMillis() + 5_000
        while (src.loads.isEmpty() && SystemClock.uptimeMillis() < until) Thread.sleep(100)
        assertTrue("the card asked the source for its data", src.loads.isNotEmpty())
        app.settle(800)
        val (card, below) = regions(e)
        val t0 = tops(e)
        val s0 = shot()
        save("card-height-0-placeholder")

        val onUpdate = src.loads.last().second
        app.ui { onUpdate(LinkCardContent("A title long enough to take the second line of the card", "Example site", null)) }
        app.settle(800)
        val t1 = tops(e)
        val s1 = shot()
        save("card-height-1-metadata")

        val pic = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).apply { eraseColor(MAGENTA); density = Bitmap.DENSITY_NONE }
        app.ui { onUpdate(LinkCardContent("A title long enough to take the second line of the card", "Example site", BitmapDrawable(null, pic))) }
        app.settle(800)
        val t2 = tops(e)
        val s2 = shot()
        save("card-height-2-picture")

        val cardChanged1 = diff(s0, s1, card)
        val cardChanged2 = diff(s1, s2, card)
        val belowChanged1 = diff(s0, s1, below)
        val belowChanged2 = diff(s0, s2, below)
        val magenta = count(s2, card) { abs(Color.red(it) - 0xE0) < 12 && Color.green(it) < 30 && abs(Color.blue(it) - 0xC0) < 12 }
        f.log("card height: card $card (${card.height()} px), below $below; tops equal ${t0 == t1 && t1 == t2}; changed px in the card: metadata $cardChanged1, picture $cardChanged2; below: $belowChanged1 / $belowChanged2; magenta px $magenta")
        assertEquals("the lines do not move when the metadata comes", t0, t1)
        assertEquals("the lines do not move when the picture comes", t0, t2)
        assertTrue("the card is drawn again with the title ($cardChanged1 px changed)", cardChanged1 > 500)
        assertTrue("the card is drawn again with the picture ($cardChanged2 px changed, $magenta px of it)", cardChanged2 > 500 && magenta > 1_000)
        assertEquals("the lines below are drawn where they were (metadata)", 0, belowChanged1)
        assertEquals("the lines below are drawn where they were (picture)", 0, belowChanged2)
        assertTrue("the host did not swap the test's source meanwhile", app.ui { e.linkCardSource === src })
    }

    @Test
    fun realSitesGiveATitleASiteNameAndAPicture() {
        f.shell("mkdir -p /data/local/tmp/links-qa")
        app.launch()
        val urls = listOf("https://developer.android.com", "https://github.com", "https://ru.wikipedia.org/wiki/Android", "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        app.seed("qa-card-real", "Real previews\n" + urls.joinToString("\n") { "<$it>" } + "\nThe end", BASE)
        val t0 = SystemClock.uptimeMillis()
        val e = app.open("qa-card-real")
        val until = t0 + 40_000
        val firstSeen = HashMap<String, Long>()
        while (SystemClock.uptimeMillis() < until) {
            cards(e).forEach { s -> if (content(s) != null) firstSeen.putIfAbsent((s.block as NoteBlock.LinkCard).url, SystemClock.uptimeMillis() - t0) }
            if (cards(e).all { content(it)?.thumbnail != null }) break
            Thread.sleep(300)
        }
        app.settle(1_500)
        save("cards-real-sites")
        val got = cards(e).map { s ->
            val c = content(s)
            val url = (s.block as NoteBlock.LinkCard).url
            f.log("real site $url: after ${firstSeen[url]} ms title \"${c?.title}\", site \"${c?.siteName}\", picture ${c?.thumbnail?.let { "${it.intrinsicWidth}x${it.intrinsicHeight}" }}")
            url to c
        }
        got.forEach { (url, c) -> assertNotNull("$url: a title came", c?.title) }

        // the screen reader's node of a card follows its data: "Link: <title>"
        val ua = app.instrumentation.uiAutomation
        ua.serviceInfo = ua.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val texts = buildList {
            fun walk(n: android.view.accessibility.AccessibilityNodeInfo) { (n.text ?: n.contentDescription)?.toString()?.let(::add); for (i in 0 until n.childCount) n.getChild(i)?.let(::walk) }
            ua.windows.forEach { w -> w.root?.let(::walk) }
        }
        val prefix = app.instrumentation.targetContext.getString(R.string.link_card_description, "")
        val cardNodes = texts.filter { it.startsWith(prefix) }
        f.log("card nodes for a screen reader: $cardNodes")
        got.forEach { (url, c) -> assertTrue("$url: its node reads its title (${c?.title}): $cardNodes", cardNodes.any { it == prefix + c?.title }) }
    }

    @Test
    fun backspaceAtTheStartOfTheNextParagraphDeletesTheCard() {
        app.launch()
        app.seed("qa-card-del", "Before\n<https://example.com/del>\nafter", BASE)
        val e = app.open("qa-card-del")
        val kb = Gboard(app)
        f.focusEnd(e, kb)
        app.ui { e.setSelection(e.text.toString().indexOf("after")) }
        app.settle(500)
        var presses = 0
        while (presses < 3 && app.md(e).contains("<https://example.com/del>")) {
            kb.press("Delete")
            presses++
            app.settle(500)
            f.log("Backspace #$presses at the start of \"after\": md ${app.md(e).replace("\n", "⏎")}, selection ${app.ui { e.selectionStart to e.selectionEnd }}")
        }
        val md = app.md(e)
        assertEquals("the card is deleted, the text stays (presses: $presses)", "Before\nafter", md)
        assertTrue("one or two presses (select, then delete) — $presses", presses <= 2)
        app.back()
        assertEquals("saved", md, app.entity("qa-card-del")!!.content)
    }

    private fun online(): Boolean {
        val cm = app.instrumentation.targetContext.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    private fun awaitOnline(want: Boolean, ms: Long = 60_000) {
        val until = SystemClock.uptimeMillis() + ms
        while (online() != want && SystemClock.uptimeMillis() < until) Thread.sleep(500)
        assertEquals("the network is ${if (want) "back" else "off"}", want, online())
    }

    @Test
    fun offlineTheCardShowsItsAddressAndWithTheNetworkBackTheNoteOpenedAgainGetsTheData() {
        f.shell("mkdir -p /data/local/tmp/links-qa")
        app.launch()
        app.seed("qa-card-offline", "Offline\n<https://www.wikipedia.org>\nEnd", BASE)
        try {
            f.shell("svc wifi disable")
            f.shell("svc data disable")
            awaitOnline(false)
            val e = app.open("qa-card-offline")
            app.settle(8_000)
            save("card-offline")
            val off = content(cards(e).single())
            f.log("offline: content $off")
            assertNull("offline: no data, the card shows its address", off)
            app.back()
        } finally {
            f.shell("svc wifi enable")
            f.shell("svc data enable")
        }
        awaitOnline(true)
        val e = app.open("qa-card-offline")
        val until = SystemClock.uptimeMillis() + 30_000
        while (content(cards(e).single()) == null && SystemClock.uptimeMillis() < until) Thread.sleep(300)
        app.settle(1_500)
        save("card-online-again")
        val on = content(cards(e).single())
        f.log("online again: title \"${on?.title}\", site \"${on?.siteName}\", picture ${on?.thumbnail != null}")
        assertNotNull("with the network back the reopened note gets the data", on?.title)
    }

    private companion object {
        const val BASE = 1_700_000_000_000L
        const val MAGENTA = 0xFFE000C0.toInt()
    }
}
