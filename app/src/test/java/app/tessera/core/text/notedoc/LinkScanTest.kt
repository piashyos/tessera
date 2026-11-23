package app.tessera.core.text.notedoc

import app.tessera.core.text.normalizeLinkUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.random.Random

/** The one-pass search of link brackets (link spec §3.2) against the plain one, and the time it takes on hostile lines. */
class LinkScanTest {

    // ---- the plain algorithm: a search for the `]` from every `[` (what the parser did before it became linear) ----

    private fun isPunct(c: Char) = c.code < 128 && "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~".indexOf(c) >= 0

    private fun closingRun(s: String, from: Int, n: Int): Int {
        var k = from
        while (k < s.length) {
            if (s[k] != '`') { k++; continue }
            var e = k
            while (e < s.length && s[e] == '`') e++
            if (e - k == n) return k
            k = e
        }
        return -1
    }

    private fun skipBackticks(s: String, i: Int): Int {
        var j = i
        while (j < s.length && s[j] == '`') j++
        val close = closingRun(s, j, j - i)
        return if (close < 0) j else close + (j - i)
    }

    private fun slowLinkAt(s: String, open: Int): List<Any>? {
        var depth = 0
        var j = open
        while (j < s.length) {
            val c = s[j]
            when {
                c == '\\' && j + 1 < s.length && isPunct(s[j + 1]) -> j += 2
                c == '`' -> j = skipBackticks(s, j)
                c == '[' -> { depth++; j++ }
                c == ']' -> { if (--depth == 0) break; j++ }
                else -> j++
            }
        }
        val close = j
        if (close >= s.length || close == open + 1 || !s.startsWith("(", close + 1)) return null
        val from = close + 2
        val url: String
        val end: Int
        if (s.startsWith("<", from)) {
            val gt = s.indexOf('>', from + 1)
            if (gt < 0 || !s.startsWith(")", gt + 1) || '<' in s.substring(from + 1, gt)) return null
            url = s.substring(from + 1, gt)
            end = gt + 2
        } else {
            var k = from
            var parens = 0
            while (k < s.length && !isWs(s[k]) && !(s[k] == ')' && parens == 0)) {
                if (s[k] == '(') parens++ else if (s[k] == ')') parens--
                k++
            }
            if (k >= s.length || s[k] != ')') return null
            url = s.substring(from, k)
            end = k + 1
        }
        return if (normalizeLinkUrl(url) == url) listOf(open, close, end, url) else null
    }

    private fun slowScan(s: String): List<List<Any>> {
        val out = ArrayList<List<Any>>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && isPunct(s[i + 1]) -> i += 2
                c == '`' -> i = skipBackticks(s, i)
                c == '[' -> {
                    val hit = slowLinkAt(s, i)
                    if (hit == null) i++ else { out += hit; i = hit[2] as Int }
                }
                else -> i++
            }
        }
        return out
    }

    private val pieces = listOf(
        "[", "[", "]", "]", "(", ")", "`", "``", "\\", "<", ">", " ", "a", "b", "https://a.com", "https://x/`", "](https://u.io)", "[a](", "](<https://u.io>)",
        "(https://q.io/(x))", "`c`", "\\[", "\\]", "https://z/a]b", "https://k/[1]",
    )

    @Test fun `the one-pass search finds what the plain search finds`() {
        val rnd = Random(20261120)
        repeat(200_000) {
            val s = buildString { repeat(rnd.nextInt(1, 14)) { append(pieces[rnd.nextInt(pieces.size)]) } }
            val fast = scanLinks(s).map { listOf(it.open, it.close, it.end, it.url) }
            assertEquals(slowScan(s), fast, "<$s>")
        }
    }

    // ---- time: a note from outside must not hang the screen ----

    private fun <T> timed(seconds: Long, block: () -> T): T =
        assertTimeoutPreemptively(Duration.ofSeconds(seconds), org.junit.jupiter.api.function.ThrowingSupplier { block() })

    private fun within(seconds: Long, s: String) {
        assertTimeoutPreemptively(Duration.ofSeconds(seconds)) { parseInline(s) }
        assertTimeoutPreemptively(Duration.ofSeconds(seconds)) { NoteMarkdown.parse(s) }
    }

    @Test fun `a hundred thousand opening brackets`() = within(5, "[".repeat(100_000))

    @Test fun `a hundred thousand nested brackets`() = within(5, "[".repeat(50_000) + "]".repeat(50_000))

    @Test fun `brackets that never close with text between`() = within(5, "[a ".repeat(40_000))

    @Test fun `many links in a line`() = within(5, "[a](https://x.io/1) ".repeat(8_000))

    @Test fun `openings of an address that never close`() {
        within(5, "[a](".repeat(25_000))
        within(5, "[a](<".repeat(20_000))
        within(5, "[a](https://x/(".repeat(8_000))
    }

    @Test fun `backticks in the addresses of many links stay linear`() = within(10, "[a](https://x/`) ".repeat(32_000))

    @Test fun `a link line survives a write and a read at that size`() {
        val md = "[a](https://x.io/1) ".repeat(4_000)
        val doc = NoteMarkdown.parse(md)
        assertTimeoutPreemptively(Duration.ofSeconds(10)) { assertEquals(doc, NoteMarkdown.parse(NoteMarkdown.serialize(doc))) }
    }

    @Test fun `an address over the limit is not a link`() {
        val long = "https://x.io/" + "a".repeat(3000)
        assertEquals(Inline("[a]($long)"), parseInline("[a]($long)"))
        assertEquals(Inline("<$long>").text, (NoteMarkdown.parse("<$long>").blocks.single() as NoteBlock.Text).content.text)
    }

    @Test fun `fifty thousand links in a paragraph are read and written in time`() {
        for (shape in listOf("[a](https://x.io/%d) ", "[**a**](https://x.io/%d) ", "**[a](https://x.io/%d)** ", "[a](https://x.io/%d)*b* ")) {
            val md = buildString { for (i in 0 until 50_000) append(shape.format(i)) }
            val inline = timed(10) { parseInline(md) }
            val back = timed(10) { serializeInline(inline) }
            assertEquals(inline, timed(10) { parseInline(back) }, shape)
        }
    }

    @Test fun `a short opening of an address that never closes`() = within(5, "[a](x".repeat(20_000))

    @Test fun `a paragraph with every private-use character reads without links`() {
        val all = buildString { for (c in 0xE000..0xF8FF) append(c.toChar()) }
        assertEquals(Inline("$all[a](https://x.io)"), parseInline("$all[a](https://x.io)"))
    }
}
