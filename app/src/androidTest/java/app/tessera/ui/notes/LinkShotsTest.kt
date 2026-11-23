package app.tessera.ui.notes

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.ObjectSpan
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test

/**
 * Screens of the links part for the QA report (link spec §4–§5; there is no mockup) — not assertions:
 * - the editor with a link, a bare address and three cards (two real sites with their data, one host that does not exist: the address only —
 *   what a loading or offline card looks like), right after opening and with the data;
 * - the "Link" dialog: new, with the error, an existing link (with "Remove");
 * - the notes list with the note's preview.
 * Light and dark, the four palettes, font ×1.3; the card at ×1.5 and ×2.0. Grain and the live background on, as the user sees the app.
 * Run in the mockup's frame (`wm size 1125x2436`, `wm density 480`), set around the run with adb. Shots: [AppearanceDevice.ShotDir], `lnk-*`.
 */
@HiltAndroidTest
class LinkShotsTest : AppearanceAppTest() {

    private fun seed() {
        note("n-plain", "Groceries", body = "Groceries\nMilk, bread and apples")
        note(
            "n-links", "Links",
            body = "Reading list\nThe [Android guide](https://developer.android.com/guide) is a good start, and https://kotlinlang.org/docs has the language.\n" +
                "<https://developer.android.com>\n<https://github.com>\n<https://no-such-host.invalid/page>\nNotes end here.",
        )
    }

    private fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null // not inside d.ui: it is a main-thread call of its own
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)
        }
    }

    private fun openNote() {
        d.tap(d.await("the card of the note") { d.card("n-links") })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        d.await("the native editor") { editor()?.takeIf { d.ui { it.layout != null } } }
    }

    /** Until the two real cards have their data (or 25 s). */
    private fun awaitCardData() {
        val until = SystemClock.uptimeMillis() + 25_000
        while (SystemClock.uptimeMillis() < until) {
            val e = editor() ?: break
            val got = d.ui {
                e.text!!.getSpans(0, e.length(), ObjectSpan::class.java).filter { it.block is NoteBlock.LinkCard && !(it.block as NoteBlock.LinkCard).url.contains("invalid") }
                    .count { it.card?.resolve()?.content?.thumbnail != null }
            }
            if (got >= 2) break
            Thread.sleep(400)
        }
        d.settle(1_200)
    }

    private fun noteShots(name: String) {
        openNote()
        d.save("$name-note-opening")
        awaitCardData()
        d.save("$name-note")
    }

    /** The editor in focus with the keyboard: a tap after the end of the first line. */
    private fun focusFirstLine(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            loc[0] + (e.totalPaddingLeft + l.getLineRight(0) + 30f).toInt().coerceAtMost(e.width - 10) to
                loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(0) + l.getLineBottom(0)) / 2
        }
        d.tap(x, y)
        d.awaitIme()
    }

    /** "Link" sits in the bar's scrolling part, out of a phone's frame: a swipe to the left over the bar first, as a user does. */
    private fun pressLink() {
        val undo = d.await("the format bar") { d.descs(s(R.string.toolbar_undo)).firstOrNull { d.onScreen(it) && !it.inPopup } }
        val y = undo.bounds.centerY()
        val w = d.screenWidth()
        var tapped = false
        for (i in 0 until 10) {
            val link = d.descs(s(R.string.editor_link)).firstOrNull { !it.inPopup }
            d.log("the Link button at ${link?.bounds} (step $i)")
            // in the bar's visible scrolling part: right of the pinned undo/redo, left of the pinned "⋯"
            if (link != null && link.bounds.left >= undo.bounds.right + d.dp(56f) && link.bounds.right <= w - d.dp(56f)) {
                d.tap(link)
                tapped = true
                break
            }
            val left = link == null || link.bounds.left > w / 2 // still to the right: bring it left
            val (x0, x1) = if (left) (w * 0.6).toInt() to (w * 0.4).toInt() else (w * 0.4).toInt() to (w * 0.6).toInt()
            d.shell("input swipe $x0 $y $x1 $y 900")
            d.settle(500)
        }
        check(tapped) { "the Link button not brought into the bar's frame" }
        d.await("the Link dialog") { d.nodes().firstOrNull { it.inPopup && it.editable } }
        d.settle(700)
    }

    private fun popupShots(name: String) {
        val e = editor()!!
        focusFirstLine(e)
        pressLink()
        d.save("$name-popup-new")
        d.tap(d.nodes().first { it.inPopup && it.editable })
        d.awaitIme()
        d.type("bad link")
        tapPopupButton(s(R.string.link_save))
        d.await("the error") { d.texts(s(R.string.link_invalid)).firstOrNull { it.inPopup } }
        d.settle(400)
        d.save("$name-popup-error")
        d.back() // the keyboard
        if (d.popupOpen()) d.back()
        d.awaitTrue("the dialog closed") { !d.popupOpen() }
        // the caret in the link: the dialog with its address and "Remove"
        if (d.imeTop() == null) focusFirstLine(e)
        d.ui { e.setSelection(e.text.toString().indexOf("guide") + 2) }
        d.settle(600)
        pressLink()
        d.save("$name-popup-existing")
        d.back()
        if (d.popupOpen()) d.back()
        d.awaitTrue("the dialog closed") { !d.popupOpen() }
    }

    private fun listShot(name: String) {
        repeat(3) { if (d.byTag(UiTestTags.EditorRoot).isNotEmpty()) d.back() }
        d.awaitTrue("back in the list", 15_000) { d.byTag(UiTestTags.EditorRoot).isEmpty() && d.byTag(UiTestTags.NotesListRoot).isNotEmpty() }
        d.settle(800)
        d.save("$name-list")
    }

    private fun everything(t: String, mode: ThemeMode) {
        seed()
        theme(mode, grain = true, gradient = true)
        d.launch()
        noteShots("lnk-$t")
        popupShots("lnk-$t")
        listShot("lnk-$t")
    }

    @Test fun light() = everything("light", ThemeMode.LIGHT)

    @Test fun dark() = everything("dark", ThemeMode.DARK)

    private fun palette(p: ThemePalette) {
        seed()
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            theme(mode, p, grain = true, gradient = true)
            d.launch()
            noteShots("lnk-palette-${p.name.lowercase()}-${mode.name.lowercase()}")
            d.close()
        }
    }

    @Test fun paletteWarm() = palette(ThemePalette.WARM)

    @Test fun paletteNeutral() = palette(ThemePalette.NEUTRAL)

    @Test fun paletteSlate() = palette(ThemePalette.SLATE)

    @Test fun paletteSage() = palette(ThemePalette.SAGE)

    private fun atFont(scale: String, name: String, all: Boolean) {
        seed()
        try {
            d.shell("settings put system font_scale $scale")
            theme(ThemeMode.LIGHT, grain = true, gradient = true)
            d.launch()
            noteShots(name)
            if (all) {
                popupShots(name)
                listShot(name)
            }
        } finally {
            d.close()
            d.shell("settings put system font_scale 1.0")
        }
    }

    /**
     * The theme switched while the note with its cards is open (review-4 «смена темы на открытой заметке»): the cards are drawn in the new colours
     * and keep their data (the card state lives through `restyled()`, §4.5) — no fall back to the address. Logged, shots before and after.
     */
    @Test
    fun themeChangeOnAnOpenNoteKeepsTheCardsData() {
        seed()
        theme(ThemeMode.LIGHT, grain = true, gradient = true)
        d.launch()
        openNote()
        awaitCardData()
        d.save("lnk-theme-before")
        fun withData() = editor()?.let { e ->
            d.ui { e.text!!.getSpans(0, e.length(), ObjectSpan::class.java).count { it.block is NoteBlock.LinkCard && it.card?.resolve()?.content?.title != null } }
        } ?: -1
        val before = withData()
        kotlinx.coroutines.runBlocking { prefs.setThemeMode(ThemeMode.DARK) }
        d.settle(1_500)
        val after = withData()
        d.save("lnk-theme-after")
        d.log("theme change on an open note: cards with data before $before, after $after")
        check(after == before) { "the cards lost their data on the theme change: $before -> $after" }
    }

    /**
     * Real previews of four sites on the current build (the orchestrator's final check): title, site name and picture of each card, logged;
     * then the "Link" dialog and the editor's "Add tag" dialog over the keyboard and the format bar, to compare their footers.
     */
    @Test
    fun finalRealPreviewsAndTheDialogsOverTheBar() {
        val urls = listOf("https://github.com", "https://ru.wikipedia.org/wiki/Android", "https://developer.android.com", "https://www.wikipedia.org")
        note("n-final", "Final", body = "Real previews\n" + urls.joinToString("\n") { "<$it>" } + "\nThe end")
        theme(ThemeMode.LIGHT, grain = true, gradient = true)
        d.launch()
        d.tap(d.await("the card of the note") { d.card("n-final") })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor") { editor()?.takeIf { d.ui { it.layout != null } } }
        val t0 = SystemClock.uptimeMillis()
        fun cards() = d.ui {
            e.text!!.getSpans(0, e.length(), ObjectSpan::class.java).filter { it.block is NoteBlock.LinkCard }
                .sortedBy { e.text!!.getSpanStart(it) }
                .map { (it.block as NoteBlock.LinkCard).url to it.card?.resolve()?.content }
        }
        while (SystemClock.uptimeMillis() - t0 < 45_000 && cards().any { it.second?.thumbnail == null }) Thread.sleep(500)
        d.settle(1_500)
        d.save("final-cards-light")
        cards().forEach { (url, c) ->
            d.log("final $url: title \"${c?.title}\", site \"${c?.siteName}\", picture ${c?.thumbnail?.let { "${it.intrinsicWidth}x${it.intrinsicHeight}" }} (after ${SystemClock.uptimeMillis() - t0} ms at most)")
        }

        focusFirstLine(e)
        pressLink()
        d.save("final-popup-link")
        d.back()
        if (d.popupOpen()) d.back()
        d.awaitTrue("the dialog closed") { !d.popupOpen() }
        if (d.imeTop() == null) focusFirstLine(e)
        d.tap(d.await("Add tag") { d.descs(s(R.string.editor_add_tag)).firstOrNull { d.onScreen(it) && !it.inPopup } })
        d.await("the Add tag dialog") { d.nodes().firstOrNull { it.inPopup && it.editable } }
        d.tap(d.nodes().first { it.inPopup && it.editable })
        d.awaitIme()
        d.settle(800)
        d.save("final-popup-addtag")
    }

    @Test fun fontScale130() = atFont("1.3", "lnk-font130", all = true)

    @Test fun cardAtFontScale150() = atFont("1.5", "lnk-font150", all = false)

    @Test fun cardAtFontScale200() = atFont("2.0", "lnk-font200", all = false)
}
