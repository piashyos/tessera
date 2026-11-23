package app.tessera.ui.editor.screen

import android.content.res.Configuration
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A finger on a link, a bare address and a link card in the real app (link spec §4.3, §4.5), what the user meets:
 * - reading (the editor not in focus): a tap on a link or a bare address opens it in the browser — exactly once — and puts no caret,
 *   raises no keyboard; a tap on a card opens it;
 * - typing (the editor in focus, the keyboard up): a tap on a link or a bare address puts the caret there and opens nothing; a card still opens;
 * - a long press on a link selects the word under the finger and opens nothing.
 * The browser never comes up: `ACTION_VIEW` starts are caught and blocked by [OpenMonitor].
 *
 * This AVD has a built-in hardware keyboard (`hw.keyboard = yes`): an editor in focus counts as typing even with the on-screen keyboard down
 * (§4.3), so reading here is "not in focus"; "in focus, no keyboard of any kind" cannot be reached on this device.
 */
@HiltAndroidTest
class LinkTapTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }

    private fun open(id: String) = run {
        app.launch()
        app.seed(id, NOTE, BASE)
        app.open(id).also { e ->
            app.settle(800)
            val c = app.ui { e.resources.configuration }
            f.log("$id: hardKeyboardHidden ${c.hardKeyboardHidden} (NO=${Configuration.HARDKEYBOARDHIDDEN_NO}), keyboard ${c.keyboard}, focused ${app.ui { e.isFocused }}, ime ${f.imeShown(e)}")
        }
    }

    @Test
    fun readingATapOnALinkOrABareAddressOpensItOnceWithoutCaretOrKeyboardAndACardOpens() {
        val e = open("qa-link-tap-read")
        assertFalse("the note opens for reading: the editor is not in focus", app.ui { e.isFocused })
        app.watchingOpens { m ->
            f.tap(f.word(e, "docs"))
            app.settle(1_500) // a second open (the platform's own) would come by now
            assertEquals("a tap on the link opens it once", listOf(DOCS), m.opened.toList())
            assertFalse("no caret: the editor is still not in focus", app.ui { e.isFocused })
            assertFalse("no keyboard", f.imeShown(e))

            f.tap(f.word(e, "example.org"))
            app.settle(1_500)
            assertEquals("a tap on the bare address opens it once", listOf(DOCS, BARE), m.opened.toList())
            assertFalse("no caret after the bare address", app.ui { e.isFocused })
            assertFalse("no keyboard after the bare address", f.imeShown(e))

            f.tap(f.card(e))
            app.settle(1_500)
            assertEquals("a tap on the card opens it once", listOf(DOCS, BARE, CARD), m.opened.toList())
            assertFalse("no caret after the card", app.ui { e.isFocused })
        }
    }

    @Test
    fun typingATapOnALinkOrABareAddressPutsTheCaretAndOpensNothingButACardOpens() {
        val e = open("qa-link-tap-type")
        val kb = Gboard(app)
        f.focusEnd(e, kb)
        assertTrue("typing: the keyboard is up", f.imeShown(e))
        val text = app.ui { e.text.toString() }
        app.watchingOpens { m ->
            f.tap(f.word(e, "docs"))
            app.settle(1_200)
            val link = text.indexOf("the docs") until text.indexOf("the docs") + "the docs".length + 1
            val caret = app.ui { e.selectionStart to e.selectionEnd }
            f.log("typing, tap on the link: caret $caret, opened ${m.opened}")
            assertEquals("a tap on the link opens nothing while typing", emptyList<String>(), m.opened.toList())
            assertTrue("the caret is in the link: $caret, link $link", caret.first == caret.second && caret.first in link)
            assertTrue("the keyboard stays", f.imeShown(e))

            f.tap(f.word(e, "example.org"))
            app.settle(1_200)
            val bare = text.indexOf(BARE) until text.indexOf(BARE) + BARE.length + 1
            val caret2 = app.ui { e.selectionStart to e.selectionEnd }
            f.log("typing, tap on the bare address: caret $caret2, opened ${m.opened}")
            assertEquals("a tap on the bare address opens nothing while typing", emptyList<String>(), m.opened.toList())
            assertTrue("the caret is in the address: $caret2, address $bare", caret2.first == caret2.second && caret2.first in bare)

            f.tap(f.card(e))
            app.settle(1_500)
            assertEquals("a card opens while typing too", listOf(CARD), m.opened.toList())
        }
    }

    @Test
    fun aLongPressOnALinkSelectsTheWordAndOpensNothing() {
        val e = open("qa-link-long")
        val text = app.ui { e.text.toString() }
        app.watchingOpens { m ->
            f.longPress(f.word(e, "docs"))
            app.settle(1_200)
            val sel = app.ui { e.selectionStart to e.selectionEnd }
            f.log("long press on \"docs\" (reading): selection $sel \"${text.substring(minOf(sel.first, sel.second), maxOf(sel.first, sel.second))}\", opened ${m.opened}")
            assertEquals("a long press opens nothing", emptyList<String>(), m.opened.toList())
            val docs = text.indexOf("docs")
            assertEquals("the word under the finger is selected", docs to docs + 4, sel)
        }
    }

    private companion object {
        const val BASE = 1_700_000_000_000L
        const val DOCS = "https://developer.android.com/guide"
        const val BARE = "https://example.org/page"
        const val CARD = "https://example.com/card"
        const val NOTE = "Read [the docs]($DOCS) or visit $BARE today\n<$CARD>\nAfter the card"
    }
}
