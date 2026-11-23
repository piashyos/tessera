package app.tessera.ui.editor.screen

import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A link under the device's real keyboard (Gboard, keys pressed as a finger does; link spec §4.1):
 * - typing right after the last word of a link does not make the new letters part of it (Gboard re-composes the word at the caret);
 * - a word of a link replaced by the keyboard — a suggestion picked for the last word, autocorrect of a word typed inside — stays in the link.
 * Gboard on this emulator corrects only in Russian (the English layout has no dictionary, see [NativeEditorGboardLiveTest]): the second test
 * switches the app, and with it the keyboard, to Russian. What Gboard offered and did is logged (`adb logcat -s LinksQa`).
 */
@HiltAndroidTest
class LinkGboardTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }

    @Test
    fun typingRightAfterTheLastWordOfALinkDoesNotContinueIt() {
        app.launch()
        app.seed("qa-link-gb-end", "Go [ab cd](https://example.com)", BASE)
        val e = app.open("qa-link-gb-end")
        val kb = Gboard(app)
        f.focusEnd(e, kb)
        kb.type("e")
        app.settle(500)
        f.log("\"e\" right after the link: ${app.md(e)}")
        assertEquals("the letter is not in the link", "Go [ab cd](https://example.com)e", app.md(e))
        kb.type(" more")
        app.settle(500)
        val md = app.md(e)
        f.log("then \" more\": $md")
        assertEquals("the next word is not in the link either", "Go [ab cd](https://example.com)e more", md)
        app.back()
        assertEquals("saved", md, app.entity("qa-link-gb-end")!!.content)
    }

    /**
     * Backspace over the last letter of a link and the letter typed again: Gboard re-composes the word at the link's end (`c` → `cd`), a pure
     * insertion at the edge, which by §4.1 does not continue the link — the retyped letter lands outside it. Logged for the report (a user
     * fixing a typo at a link's end meets it).
     */
    @Test
    fun theLastLetterOfALinkDeletedAndTypedAgainLandsOutsideTheLink() {
        app.launch()
        app.seed("qa-link-gb-retype", "Go [ab cd](https://example.com)", BASE)
        val e = app.open("qa-link-gb-retype")
        val kb = Gboard(app)
        f.focusEnd(e, kb)
        kb.press("Delete")
        app.settle(400)
        f.log("Backspace at the link's end: ${app.md(e)}")
        assertEquals("Backspace takes the link's last letter", "Go [ab c](https://example.com)", app.md(e))
        kb.type("d")
        app.settle(500)
        val md = app.md(e)
        f.log("the letter typed again: $md")
        assertEquals("§4.1: a re-composed insertion at the edge does not continue the link", "Go [ab c](https://example.com)d", md)
    }

    @Test
    fun aWordOfALinkReplacedByGboardStaysInTheLink() {
        runBlocking { prefs.setLanguageTag("ru") }
        try { russian() } finally { runBlocking { prefs.setLanguageTag("") } }
    }

    private fun russian() {
        app.launch()
        app.settle(3_000)
        app.close() // the first start applies the language (the activity is recreated): start again on a settled one
        app.launch()
        app.seed("qa-link-gb-ru", "Смотри [мой превет](https://example.com)", BASE)
        app.seed("qa-link-gb-ru2", "[раз два](https://example.com)", BASE + 1)

        // a suggestion over the last word of the link (Gboard takes the word at the caret back into composing)
        val e = app.open("qa-link-gb-ru")
        val kb = Gboard(app)
        f.focusEnd(e, kb)
        f.tapAt(e, app.text(e).length) // a finger at the end of the word: Gboard takes it back into composing and offers words
        app.settle(1_500)
        val candidates = kb.suggestions()
        f.log("suggestions at the end of \"превет\": ${candidates.map { it.first }}")
        val pick = candidates.firstOrNull { it.first.lowercase() == "привет" }
        if (pick != null) {
            kb.tap(pick.second)
            app.settle(800)
            val md = app.md(e)
            f.log("after picking \"привет\": $md")
            assertTrue("the replaced last word stays in the link: $md", md.startsWith("Смотри [мой привет](https://example.com)"))
        } else {
            f.log("no \"привет\" among the suggestions: this check did not run")
        }
        app.back()

        // autocorrect of a word typed inside the link
        val e2 = app.open("qa-link-gb-ru2")
        f.focusEnd(e2, kb)
        app.ui { e2.setSelection(app.text(e2).indexOf("два")) }
        app.settle(800)
        kb.type("превет ")
        app.settle(800)
        val md2 = app.md(e2)
        f.log("\"превет \" typed inside the link: $md2")
        assertTrue("the typed word, corrected or not, is inside the one link: $md2", Regex("^\\[раз (превет|привет) два]\\(https://example\\.com\\)$").matches(md2))
        app.back()
        assertEquals("saved", md2, app.entity("qa-link-gb-ru2")!!.content)
    }

    private companion object { const val BASE = 1_700_000_000_000L }
}
