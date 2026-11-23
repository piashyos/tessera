package app.tessera.ui.editor.screen

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A note with a link and a card outside the editor (link spec §3.6): the card in the notes list shows the title made from the first line —
 * the link's text, no `[x](y)` — and the preview shows the card as its address without the scheme, no `<url>`; search finds the note by the
 * link's text and by the card's address.
 */
@HiltAndroidTest
class LinkListTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }
    private fun s(id: Int) = app.instrumentation.targetContext.getString(id)

    /** The texts under the note's card (the last one drawn: search results lie over the list). */
    private fun cardTexts(id: String): List<String> =
        compose.onAllNodes(hasAnyAncestor(hasTestTag(UiTestTags.noteCard(id))), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun shown(id: String) = compose.onAllNodesWithTag(UiTestTags.noteCard(id)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theListShowsTheLinksTextAndTheCardsAddressAndSearchFindsThem() {
        app.launch()
        app.seed("qa-list-link", "[Android docs](https://developer.android.com/guide) and more\n<https://github.com/features>\nThe end", BASE)
        app.seed("qa-list-other", "Groceries\nMilk and bread", BASE - 1)
        app.awaitCard("qa-list-link")
        app.settle(800)
        val texts = cardTexts("qa-list-link")
        f.log("list card texts: $texts")
        val all = texts.joinToString(" | ")
        assertTrue("the title is the link's text: $all", texts.any { it == "Android docs and more" })
        assertTrue("the card's address without the scheme is in the preview: $all", all.contains("github.com/features"))
        assertFalse("no Markdown of the link is shown: $all", all.contains("](") || all.contains("[Android"))
        assertFalse("no <url> of the card is shown: $all", all.contains("<https") || all.contains("https://github.com"))

        compose.onNodeWithText(s(R.string.search_hint)).performClick()
        app.settle(800)
        f.typeKeys("docs")
        compose.waitUntil(10_000) { shown("qa-list-link") && !shown("qa-list-other") }
        f.log("search \"docs\": link note ${shown("qa-list-link")}, other ${shown("qa-list-other")}")
        repeat(4) { f.shell("input keyevent KEYCODE_DEL") }
        app.settle(500)
        f.typeKeys("github")
        compose.waitUntil(10_000) { shown("qa-list-link") && !shown("qa-list-other") }
        f.log("search \"github\": link note ${shown("qa-list-link")}, other ${shown("qa-list-other")}")
        assertEquals("search by the card's address finds the note", true, shown("qa-list-link"))
    }

    private companion object { const val BASE = 1_700_000_000_000L }
}
