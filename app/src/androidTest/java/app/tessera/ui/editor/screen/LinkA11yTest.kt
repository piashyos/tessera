package app.tessera.ui.editor.screen

import android.accessibilityservice.AccessibilityServiceInfo
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.accessibility.AccessibilityNodeInfo
import app.tessera.R
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a screen reader gets from links and cards in the real app (link spec §4.5 «Доступность»), read the way TalkBack reads it — the window's
 * accessibility nodes: the card is a node of its own, "Link: <title or address>", and its click opens the address (TalkBack's double tap); the
 * links of the text are clickable spans of the editor's node (TalkBack's "Links" menu), and a click on one opens it. Live TalkBack is not run
 * here (`UiAutomation` and TalkBack do not share the device well); see the QA report.
 */
@HiltAndroidTest
class LinkA11yTest : NativeAppTest() {
    private val f by lazy { LinkFinger(app) }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val ua = app.instrumentation.uiAutomation
        ua.serviceInfo = ua.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS }
        return buildList {
            fun walk(n: AccessibilityNodeInfo) { add(n); for (i in 0 until n.childCount) n.getChild(i)?.let(::walk) }
            ua.windows.forEach { w -> w.root?.let(::walk) }
        }
    }

    @Test
    fun theCardIsANodeLinkTitleThatOpensAndTheTextsLinksAreClickableSpansThatOpen() {
        app.launch()
        app.seed("qa-a11y", "Read [the docs]($DOCS) or $BARE now\n<$CARD>\nEnd", BASE)
        val e = app.open("qa-a11y")
        app.settle(6_000) // the card's data, if the network gives it
        val prefix = app.instrumentation.targetContext.getString(R.string.link_card_description, "")
        val cardNode = nodes().firstOrNull { (it.text ?: it.contentDescription)?.toString()?.startsWith(prefix) == true }
        f.log("card node: \"${cardNode?.let { it.text ?: it.contentDescription }}\", actions ${cardNode?.actionList?.map { it.id }}")
        assertNotNull("the card is a node \"$prefix…\"", cardNode)
        app.watchingOpens { m ->
            assertTrue("the card's node takes a click", cardNode!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            app.settle(1_500)
            assertEquals("a click on the card's node opens its address once", listOf(CARD), m.opened.toList())
        }

        val editorNode = nodes().firstOrNull { it.className == "android.widget.EditText" && it.text?.toString()?.contains("the docs") == true }
        assertNotNull("the editor's node", editorNode)
        val text = editorNode!!.text as? Spanned
        val spans = text?.getSpans(0, text.length, ClickableSpan::class.java).orEmpty().sortedBy { text!!.getSpanStart(it) }
        val words = spans.map { text!!.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString() }
        f.log("clickable spans in the editor's node: $words")
        assertEquals("the link and the bare address are the node's links", listOf("the docs", BARE), words)
        app.watchingOpens { m ->
            // a span of an accessibility node clicks through the accessibility connection; the View argument is unused
            val clicked = runCatching { spans.forEach { it.onClick(e) } }
            app.settle(1_500)
            f.log("clicks on the node's links: ${clicked.exceptionOrNull() ?: "ok"}, opened ${m.opened}")
            assertEquals("a click on each link of the node opens it", listOf(DOCS, BARE), m.opened.toList())
        }
    }

    private companion object {
        const val BASE = 1_700_000_000_000L
        const val DOCS = "https://developer.android.com/guide"
        const val BARE = "https://example.org/page"
        const val CARD = "https://example.com/a11y"
    }
}
