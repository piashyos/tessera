package app.tessera.core.text.notedoc

import app.tessera.core.text.MAX_URL_LENGTH
import app.tessera.core.text.normalizeLinkUrl

// Inline half of the dialect (spec §5.3): CommonMark delimiter runs for `*` / `**` / `~` / `~~` (GFM: one or two tildes,
// the mac client writes `~x~`), code spans, the tags we write ourselves (<u> <b> <i> <s>), `\` escapes and links
// `[text](https://…)` (link spec §3.2). Everything else is literal.

private const val ASCII_PUNCT = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private fun isAsciiPunct(c: Char) = ASCII_PUNCT.indexOf(c) >= 0

private fun isPunct(c: Char): Boolean {
    if (c.code < 128) return isAsciiPunct(c)
    return when (Character.getType(c).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
        Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL,
        -> true
        else -> false
    }
}

/** CommonMark left-flanking: a delimiter run between [prev] and [next] can open. */
private fun canOpen(prev: Char, next: Char) = !isWs(next) && (!isPunct(next) || isWs(prev) || isPunct(prev))

/** CommonMark right-flanking: a delimiter run between [prev] and [next] can close. */
private fun canClose(prev: Char, next: Char) = !isWs(prev) && (!isPunct(prev) || isWs(next) || isPunct(next))

// ---- reading ----

private abstract class Node { var start = 0 }
private class TextNode(val s: String) : Node()
private class CodeNode(val s: String) : Node()
private class Tag(val name: Char, val closing: Boolean, val raw: String, val color: HighlightColor? = null) : Node() {
    var matched = false
}
private class Delim(val ch: Char, val len: Int, val canOpen: Boolean, val canClose: Boolean) : Node() {
    var consumedAsCloser = 0
    var consumedAsOpener = 0
    var dead = false
    val remaining get() = len - consumedAsCloser - consumedAsOpener
}
private class Match(val open: Node, val close: Node, val mark: Mark)
/** Start (`[`) or end (`](url)`) of a link, put in the source by [withLinkEdges]. */
private class LinkEdge(val opening: Boolean) : Node()

private const val MARK_TAG = 'm'
private const val MARK_CLOSE = "</mark>"
private const val MARK_OPEN_PREFIX = "<mark class=\""
private const val MARK_OPEN_SUFFIX = "\">"

internal fun highlightOpenTag(color: HighlightColor) = MARK_OPEN_PREFIX + color.cssClass + MARK_OPEN_SUFFIX

private fun tagAt(s: String, i: Int): Tag? {
    if (s.startsWith(MARK_CLOSE, i)) return Tag(MARK_TAG, true, MARK_CLOSE)
    if (s.startsWith(MARK_OPEN_PREFIX, i)) {
        val color = HighlightColor.entries.firstOrNull { s.startsWith(it.cssClass + MARK_OPEN_SUFFIX, i + MARK_OPEN_PREFIX.length) } ?: return null
        return Tag(MARK_TAG, false, s.substring(i, i + highlightOpenTag(color).length), color)
    }
    val closing = i + 1 < s.length && s[i + 1] == '/'
    val nameAt = if (closing) i + 2 else i + 1
    if (nameAt + 1 >= s.length || s[nameAt + 1] != '>') return null
    val name = s[nameAt]
    return if (name == 'u' || name == 'b' || name == 'i' || name == 's') Tag(name, closing, s.substring(i, nameAt + 2)) else null
}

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

private fun stripCodePadding(c: String) =
    if (c.length >= 2 && c.first() == ' ' && c.last() == ' ' && c.any { it != ' ' }) c.substring(1, c.length - 1) else c

private fun tokenize(s: String, edges: LinkEdges?): List<Node> {
    val nodes = ArrayList<Node>()
    // a link edge stands for `[` or `)`: punctuation for the flanking rules
    fun flank(c: Char) = if (edges != null && (c == edges.open || c == edges.close)) '[' else c
    val lit = StringBuilder()
    fun flush() {
        if (lit.isNotEmpty()) { nodes += TextNode(lit.toString()); lit.clear() }
    }
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1]) -> { lit.append(s[i + 1]); i += 2 }
            c == '`' -> {
                var j = i
                while (j < s.length && s[j] == '`') j++
                val close = closingRun(s, j, j - i)
                if (close < 0) {
                    lit.append(s, i, j)
                    i = j
                } else {
                    flush()
                    nodes += CodeNode(stripCodePadding(s.substring(j, close)))
                    i = close + (j - i)
                }
            }
            edges != null && (c == edges.open || c == edges.close) -> { flush(); nodes += LinkEdge(c == edges.open); i++ }
            c == '*' || c == '~' -> {
                var j = i
                while (j < s.length && s[j] == c) j++
                if (c == '~' && j - i > 2) {
                    lit.append(s, i, j)
                } else {
                    flush()
                    val prev = if (i == 0) ' ' else flank(s[i - 1])
                    val next = if (j == s.length) ' ' else flank(s[j])
                    nodes += Delim(c, j - i, canOpen(prev, next), canClose(prev, next))
                }
                i = j
            }
            c == '<' -> {
                val tag = tagAt(s, i)
                if (tag == null) { lit.append(c); i++ } else { flush(); nodes += tag; i += tag.raw.length }
            }
            else -> { lit.append(c); i++ }
        }
    }
    flush()
    return nodes
}

/** CommonMark "process emphasis", restricted to `*` and `~`; a tilde run closes only a run of its own length (GFM). */
private fun pairDelimiters(delims: List<Delim>): List<Match> {
    val matches = ArrayList<Match>()
    var ci = 0
    while (ci < delims.size) {
        val c = delims[ci]
        if (c.dead || !c.canClose || c.remaining == 0) { ci++; continue }
        var oi = ci - 1
        while (oi >= 0) {
            val o = delims[oi]
            if (!o.dead && o.ch == c.ch && o.canOpen && o.remaining > 0 && !oddMatch(o, c) && (c.ch != '~' || o.len == c.len)) break
            oi--
        }
        if (oi < 0) {
            if (!c.canOpen) c.dead = true
            ci++
            continue
        }
        val o = delims[oi]
        val use = if (c.ch == '~') c.len else if (o.remaining >= 2 && c.remaining >= 2) 2 else 1
        o.consumedAsOpener += use
        c.consumedAsCloser += use
        matches += Match(o, c, if (c.ch == '~') Mark.Strike else if (use == 2) Mark.Bold else Mark.Italic)
        for (k in oi + 1 until ci) delims[k].dead = true
    }
    return matches
}

private fun oddMatch(o: Delim, c: Delim) =
    o.ch == '*' && (o.canClose || c.canOpen) && (o.len + c.len) % 3 == 0 && !(o.len % 3 == 0 && c.len % 3 == 0)

private fun pairTags(nodes: List<Node>): List<Match> {
    val matches = ArrayList<Match>()
    val open = ArrayList<Tag>()
    val markOpen = ArrayList<Tag>()
    val markPairs = ArrayList<Match>()
    var nested = false
    for (n in nodes) {
        if (n !is Tag) continue
        if (n.name == MARK_TAG) {
            if (!n.closing) {
                if (markOpen.isNotEmpty()) nested = true
                markOpen += n
            } else if (markOpen.isNotEmpty()) {
                val o = markOpen.removeAt(markOpen.lastIndex)
                markPairs += Match(o, n, tagMark(o))
                if (markOpen.isEmpty()) {
                    if (!nested) {
                        for (m in markPairs) { (m.open as Tag).matched = true; (m.close as Tag).matched = true }
                        matches += markPairs
                    }
                    markPairs.clear()
                    nested = false
                }
            }
            continue
        }
        if (!n.closing) { open += n; continue }
        val idx = open.indexOfLast { it.name == n.name }
        if (idx < 0) continue
        val o = open[idx]
        o.matched = true
        n.matched = true
        matches += Match(o, n, tagMark(o))
        while (open.size > idx) open.removeAt(open.lastIndex)
    }
    return matches
}

private fun tagMark(tag: Tag): Mark = when (tag.name) {
    'u' -> Mark.Underline
    'b' -> Mark.Bold
    'i' -> Mark.Italic
    's' -> Mark.Strike
    MARK_TAG -> Mark.Highlight(checkNotNull(tag.color))
    else -> error("unknown tag ${tag.name}")
}

private fun literalOf(n: Node): String = when (n) {
    is TextNode -> n.s
    is CodeNode -> n.s
    is Tag -> if (n.matched) "" else n.raw
    is Delim -> n.ch.toString().repeat(n.remaining)
    else -> ""
}

// ---- links (link spec §3.2) ----

internal class LinkHit(val open: Int, val close: Int, val end: Int, val url: String)

/** End (exclusive) of the code span that the run of backticks [i] until [j] opens, `-1` if nothing closes it. */
private fun codeSpanEnd(s: String, i: Int, j: Int): Int {
    val close = closingRun(s, j, j - i)
    return if (close < 0) -1 else close + (j - i)
}

/**
 * The pairs of `[` and `]` of [s] in one pass (a stack): [match] is the index of the `]` of a `[` (`-1`: none). Escapes and code spans hold no
 * brackets. This is what the old search from every `[` found, one `[` at a time, a thousand `[` took a million steps.
 */
private class Brackets(private val s: String) {
    val match = IntArray(s.length) { -1 }
    private val stack = IntArray(s.length)

    init {
        var sp = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1]) -> i += 2
                c == '`' -> {
                    var j = i
                    while (j < s.length && s[j] == '`') j++
                    val end = codeSpanEnd(s, i, j)
                    i = if (end < 0) j else end
                }
                c == '[' -> stack[sp++] = i++
                c == ']' -> { if (sp > 0) match[stack[--sp]] = i; i++ }
                else -> i++
            }
        }
    }
}

/** The link whose `[` is at [open] and `]` at [close]: `(url)` / `(<url>)` after it, with a canonical url. */
private fun linkAt(s: String, open: Int, close: Int): LinkHit? {
    if (close < 0 || close == open + 1 || !s.startsWith("(", close + 1)) return null
    val from = close + 2
    val limit = minOf(s.length, from + MAX_URL_LENGTH + 2) // a longer address is none (normalizeLinkUrl): the search is bounded
    val url: String
    val end: Int
    if (s.startsWith("<", from)) {
        var gt = from + 1
        while (gt < limit && s[gt] != '>' && s[gt] != '<') gt++
        if (gt >= limit || s[gt] != '>' || !s.startsWith(")", gt + 1)) return null
        url = s.substring(from + 1, gt)
        end = gt + 2
    } else {
        var k = from
        var parens = 0
        while (k < limit && !isWs(s[k]) && !(s[k] == ')' && parens == 0)) {
            if (s[k] == '(') parens++ else if (s[k] == ')') parens--
            k++
        }
        if (k >= limit || s[k] != ')') return null
        url = s.substring(from, k)
        end = k + 1
    }
    return if (normalizeLinkUrl(url) == url) LinkHit(open, close, end, url) else null
}

/** Left to right, outside code spans and escapes: each `[` that opens a link; the text of a link is never searched for links. */
internal fun scanLinks(s: String): List<LinkHit> {
    val out = ArrayList<LinkHit>()
    if ('[' !in s) return out
    val brackets = Brackets(s)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1]) -> i += 2
            c == '`' -> {
                var j = i
                while (j < s.length && s[j] == '`') j++
                val end = codeSpanEnd(s, i, j)
                i = if (end < 0) j else end
            }
            c == '[' -> {
                val hit = linkAt(s, i, brackets.match[i])
                if (hit == null) {
                    i++
                } else {
                    out += hit
                    i = hit.end // an address has no backtick (normalizeLinkUrl), so the end of a link is a boundary of the one pass
                }
            }
            else -> i++
        }
    }
    return out
}

/** [text] has every link `[a](url)` of the source as `open a close`; the url (a pure literal, not markup) is gone from the string. */
private class LinkEdges(val text: String, val open: Char, val close: Char, val urls: List<String>)

private fun withLinkEdges(s: String): LinkEdges? {
    val hits = scanLinks(s)
    if (hits.isEmpty()) return null
    // two private-use characters that the source does not have (one pass); a paragraph that has them all reads without links
    val used = BooleanArray(PUA_END - PUA_START + 1)
    for (c in s) if (c.code in PUA_START..PUA_END) used[c.code - PUA_START] = true
    val free = used.indices.asSequence().filter { !used[it] }.take(2).map { (PUA_START + it).toChar() }.toList()
    if (free.size < 2) return null
    val (open, close) = free
    val sb = StringBuilder()
    var pos = 0
    for (h in hits) {
        sb.append(s, pos, h.open).append(open).append(s, h.open + 1, h.close).append(close)
        pos = h.end
    }
    return LinkEdges(sb.append(s, pos, s.length).toString(), open, close, hits.map { it.url })
}

private const val PUA_START = 0xE000
private const val PUA_END = 0xF8FF

/** [s] with every link `[text](url)` of the dialect replaced by its text: what the editor shows, for the preview and the title of a note. */
internal fun linksAsText(s: String): String {
    val hits = scanLinks(s)
    if (hits.isEmpty()) return s
    val sb = StringBuilder()
    var pos = 0
    for (h in hits) {
        sb.append(s, pos, h.open).append(s, h.open + 1, h.close)
        pos = h.end
    }
    return sb.append(s, pos, s.length).toString()
}

// ---- legacy emphasis (spec §5.3 "Терпимость к legacy-эмфазе") ----
// The Aztec-era converter stored its spans verbatim: `**bold **text`, `** bold**`, `**a****b**`, `~~a~~~~b~~`.

private class Run(val start: Int, val len: Int) { val end get() = start + len }

/** Runs of [ch] outside escapes. */
private fun runsOf(s: String, ch: Char): List<Run> {
    val out = ArrayList<Run>()
    var i = 0
    while (i < s.length) {
        if (s[i] == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1])) { i += 2; continue }
        if (s[i] != ch) { i++; continue }
        var j = i
        while (j < s.length && s[j] == ch) j++
        out += Run(i, j - i)
        i = j
    }
    return out
}

/** `**a****b**` -> `**ab**`: a closer glued to an opener of the same kind, between non-blank text, inside a pair. */
private fun mergeAdjacentPairs(s: String, d: String): String {
    val len = d.length
    val runs = runsOf(s, d[0])
    val glued = runs.filter { r ->
        r.len == 2 * len && r.start > 0 && r.end < s.length && !isWs(s[r.start - 1]) && !isWs(s[r.end]) &&
            runs.any { it.len == len && it.end <= r.start } && runs.any { it.len == len && it.start >= r.end }
    }
    if (glued.isEmpty()) return s
    val sb = StringBuilder()
    var pos = 0
    for (r in glued) { sb.append(s, pos, r.start); pos = r.end }
    return sb.append(s, pos, s.length).toString()
}

/**
 * `**bold **text` -> `**bold** text`: blanks on the inner side of exactly one end of a pair move outside.
 * A pair with no blank inner edge is taken as it is, and the blanks move only if the moved runs can open and close:
 * the gap between a closer and the next opener (`**a**, **b**`) is no pair.
 */
private fun moveInnerBlanks(s: String, d: String): String {
    val len = d.length
    val runs = runsOf(s, d[0]).filter { it.len == len }
    val sb = StringBuilder()
    var pos = 0
    var k = 0
    while (k < runs.size - 1) {
        val o = runs[k]
        val c = runs[k + 1]
        val inner = s.substring(o.end, c.start)
        val lead = inner.takeWhile(::isWs)
        val trail = inner.takeLastWhile(::isWs)
        if (lead.length == inner.length) { k++; continue }
        if (lead.isEmpty() && trail.isEmpty()) { k += 2; continue }
        val core = inner.substring(lead.length, inner.length - trail.length)
        val before = lead.lastOrNull() ?: s.getOrElse(o.start - 1) { ' ' }
        val after = trail.firstOrNull() ?: s.getOrElse(c.end) { ' ' }
        if (lead.isEmpty() != trail.isEmpty() && canOpen(before, core.first()) && canClose(core.last(), after)) {
            sb.append(s, pos, o.start).append(lead).append(d).append(core).append(d).append(trail)
            pos = c.end
            k += 2
        } else {
            k++
        }
    }
    return sb.append(s, pos, s.length).toString()
}

private fun legacyEmphasis(s: String): String {
    if ('*' !in s && '~' !in s) return s
    val sb = StringBuilder()
    var plain = StringBuilder()
    fun flushPlain() {
        var seg = plain.toString()
        for (d in listOf("**", "~~", "*")) seg = moveInnerBlanks(if (d.length == 2) mergeAdjacentPairs(seg, d) else seg, d)
        sb.append(seg)
        plain = StringBuilder()
    }
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1])) { plain.append(c).append(s[i + 1]); i += 2; continue }
        if (c == '`') {
            var j = i
            while (j < s.length && s[j] == '`') j++
            val close = closingRun(s, j, j - i)
            if (close >= 0) {
                flushPlain()
                sb.append(s, i, close + (j - i))
                i = close + (j - i)
            } else {
                plain.append(s, i, j)
                i = j
            }
            continue
        }
        plain.append(c)
        i++
    }
    flushPlain()
    return sb.toString()
}

/** Reads one line of inline Markdown. The result is canonical (see [normalizeInline]). */
internal fun parseInline(source: String): Inline {
    val edges = withLinkEdges(source) // the urls leave the string before the legacy pass, which rewrites `*` and `~`
    val nodes = tokenize(legacyEmphasis(edges?.text ?: source), edges)
    val matches = pairDelimiters(nodes.filterIsInstance<Delim>()) + pairTags(nodes)
    val text = StringBuilder()
    for (n in nodes) {
        n.start = text.length
        text.append(literalOf(n))
    }
    val marks = ArrayList<MarkRange>()
    for (n in nodes) if (n is CodeNode) marks += MarkRange(n.start, n.start + n.s.length, Mark.Code)
    if (edges != null) {
        val starts = nodes.filterIsInstance<LinkEdge>().filter { it.opening }
        val ends = nodes.filterIsInstance<LinkEdge>().filterNot { it.opening }
        edges.urls.forEachIndexed { k, url -> marks += MarkRange(starts[k].start, ends[k].start, Mark.Link(url)) }
    }
    for (m in matches) {
        val from = m.open.start + literalOf(m.open).length
        marks += MarkRange(from, m.close.start, m.mark)
    }
    return normalizeInline(Inline(text.toString(), marks))
}

// ---- writing ----

private fun needsCheck(text: String) = text.any { it == '\\' || it == '*' || it == '~' || it == '`' || it == '<' || it == '[' || it == ']' }

/**
 * Writes [inline] with delimiters (`**` `*` `~~` `<u>` backticks) and re-reads the result. If it does not read back
 * as [inline] (or [accept] refuses it), the paragraph is written in the fallback form: `<b>` `<i>` `<s>` tags and
 * escaped literal text, which always reads back (spec §5.3).
 */
internal fun serializeInline(inline: Inline, accept: (String) -> Boolean = { true }): String {
    val n = normalizeInline(inline)
    if (n.marks.isEmpty() && !needsCheck(n.text) && accept(n.text)) return n.text
    val primary = emit(n, fallback = false)
    if (parseInline(primary) == n && accept(primary)) return primary
    return emit(n, fallback = true)
}

private fun openToken(mark: Mark, fallback: Boolean) = when (mark) {
    Mark.Underline -> "<u>"
    Mark.Strike -> if (fallback) "<s>" else "~~"
    Mark.Bold -> if (fallback) "<b>" else "**"
    Mark.Italic -> if (fallback) "<i>" else "*"
    Mark.Code -> ""
    is Mark.Link -> ""
    is Mark.Highlight -> highlightOpenTag(mark.color)
}

private fun closeToken(mark: Mark, fallback: Boolean) =
    if (mark == Mark.Underline) "</u>"
    else if (mark is Mark.Highlight) MARK_CLOSE
    else if (fallback && mark != Mark.Code) "</" + openToken(mark, true)[1] + ">"
    else openToken(mark, false)

private fun escapeLiteral(s: String): String {
    val sb = StringBuilder(s.length + 4)
    for (c in s) {
        if (c == '\\' || c == '*' || c == '~' || c == '`' || c == '<' || c == '[' || c == ']') sb.append('\\')
        sb.append(c)
    }
    return sb.toString()
}

private fun codeSpan(content: String): String {
    var longest = 0
    var run = 0
    for (c in content) {
        run = if (c == '`') run + 1 else 0
        if (run > longest) longest = run
    }
    val fence = "`".repeat(longest + 1)
    val pad = if (content.startsWith('`') || content.endsWith('`')) " " else ""
    return "$fence$pad$content$pad$fence"
}

/**
 * Links go outermost: a link is written as one piece, `[` … `](url)`. Of the other marks only those that cross an edge of the link close and
 * reopen there; one that covers the whole link stays open over it (`**a [b](u)**`), one that starts and ends inside it stays inside.
 * One pass over the places where a mark or a link starts or ends.
 */
private fun emit(n: Inline, fallback: Boolean): String {
    val t = n.text
    val links = n.marks.filter { it.mark is Mark.Link }
    val marks = n.marks.filter { it.mark !is Mark.Link } // in the order of start, as [Inline] keeps them
    val bounds = sortedSetOf(0, t.length)
    for (m in n.marks) { bounds += m.start; bounds += m.end }
    val points = bounds.toList()
    val sb = StringBuilder()
    val stack = ArrayList<MarkRange>() // what is open in the output, outermost first
    val active = ArrayList<MarkRange>() // what covers the segment
    var next = 0
    var link: MarkRange? = null
    var linkBase = 0 // the marks below this index were open before the `[`
    var li = 0
    fun closeTop() { sb.append(closeToken(stack.removeAt(stack.lastIndex).mark, fallback)) }
    fun closeLink() {
        while (stack.size > linkBase) closeTop()
        sb.append("](").append(destination((link!!.mark as Mark.Link).url)).append(')')
        link = null
    }
    for (k in 0 until points.size - 1) {
        val a = points[k]
        val b = points[k + 1]
        active.removeAll { it.end <= a }
        while (next < marks.size && marks[next].start <= a) { if (marks[next].end > a) active += marks[next]; next++ }
        if (link != null && a >= link!!.end) closeLink()
        // close what no longer applies, together with everything opened after it
        val wantKinds = active.map { it.mark }
        val firstBad = stack.indexOfFirst { it.mark !in wantKinds }
        if (firstBad >= 0) while (stack.size > firstBad) closeTop()
        if (link == null && li < links.size && links[li].start == a) {
            val l = links[li++]
            // a mark that ends inside the link crosses its start edge: it closes before the `[` (and opens again inside); the ones above it that cover the link are put back
            val low = stack.indexOfFirst { it.end < l.end }
            if (low >= 0) {
                val back = ArrayList<MarkRange>()
                while (stack.size > low) { val m = stack.last(); closeTop(); if (m.end >= l.end) back += m }
                for (m in back.asReversed()) { sb.append(openToken(m.mark, fallback)); stack += m }
            }
            // a mark that covers the whole link and starts with it is open outside of it too
            for (m in active.filter { it.mark != Mark.Code && it.end >= l.end && stack.none { s -> s.mark == it.mark } }.sortedWith(compareBy({ -it.end }, { writeRank(it.mark) }))) {
                sb.append(openToken(m.mark, fallback))
                stack += m
            }
            sb.append('[')
            link = l
            linkBase = stack.size
        }
        // open the rest: the one that lasts longest goes outermost, ties by the canonical order
        val toOpen = active.filter { it.mark != Mark.Code && stack.none { s -> s.mark == it.mark } }
            .sortedWith(compareBy({ -it.end }, { writeRank(it.mark) }))
        for (m in toOpen) { sb.append(openToken(m.mark, fallback)); stack += m }
        val code = active.any { it.mark == Mark.Code }
        val segment = t.substring(a, b)
        sb.append(if (code) codeSpan(segment) else if (fallback) escapeLiteral(segment) else if (link != null) escapeBrackets(segment) else segment)
    }
    if (link != null) closeLink()
    while (stack.isNotEmpty()) closeTop()
    return sb.toString()
}

/** `url`, or `<url>` if its parentheses are not balanced. */
private fun destination(url: String): String {
    var depth = 0
    for (c in url) {
        if (c == '(') depth++ else if (c == ')' && --depth < 0) return "<$url>"
    }
    return if (depth == 0) url else "<$url>"
}

private fun escapeBrackets(s: String) = s.replace("[", "\\[").replace("]", "\\]")

/** Outside to inside when several marks cover the same text: `<u>`, `~~`, `**`, `*`. */
private fun writeRank(mark: Mark) = when (mark) {
    is Mark.Highlight -> 0
    Mark.Underline -> 1
    Mark.Strike -> 2
    Mark.Bold -> 3
    Mark.Italic -> 4
    Mark.Code -> 5
    is Mark.Link -> 6
}
