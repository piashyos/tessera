package app.tessera.data.remote

import app.tessera.domain.model.LinkPreview
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val MAX_TITLE = 300

// Lookbehind: an attribute name can only start at its first character, so a long run of name characters is scanned once.
private val ATTRIBUTE = Regex("(?<![-a-zA-Z0-9_:.])([a-zA-Z_:][-a-zA-Z0-9_:.]*+)\\s*+=\\s*+(?:\"([^\"]*)\"|'([^']*)'|([^\\s>\"']+))")
private const val MAX_META_TAG = 4096
private val ENTITY = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]*);")
private val SPACES = Regex("\\s+")

private val NAMED_ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’",
    "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»", "copy" to "©", "reg" to "®",
)

/**
 * Pulls title, site name and image out of an HTML page without an HTML parser: Open Graph, then
 * Twitter card, then `<title>`. [baseUrl] is the final (post-redirect) address; relative image
 * addresses resolve against it and only `https` images are kept.
 */
fun parseLinkPreview(html: String, baseUrl: String): LinkPreview {
    val cleaned = stripNoise(html)
    val meta = HashMap<String, String>()
    var at = findTag(cleaned, "meta", 0)
    while (at >= 0) {
        val end = cleaned.indexOf('>', at)
        if (end < 0) break
        val next = findTag(cleaned, "meta", end)
        if (end - at > MAX_META_TAG) { at = next; continue }
        val tag = cleaned.substring(at, end)
        at = next
        val attrs = HashMap<String, String>()
        for (a in ATTRIBUTE.findAll(tag)) {
            attrs.putIfAbsent(a.groupValues[1].lowercase(), a.groupValues[2].ifEmpty { a.groupValues[3].ifEmpty { a.groupValues[4] } })
        }
        val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: continue
        val content = attrs["content"] ?: continue
        meta.putIfAbsent(key, content)
    }
    fun text(raw: String?): String? =
        raw?.let { decodeEntities(it).replace(SPACES, " ").trim() }?.let(::cut)?.trim()?.ifEmpty { null }

    val title = text(meta["og:title"]) ?: text(meta["twitter:title"])
        ?: text(titleText(cleaned))
    val image = listOf("og:image", "twitter:image").firstNotNullOfOrNull { httpsImage(meta[it], baseUrl) }
    return LinkPreview(baseUrl, title, text(meta["og:site_name"]), image)
}

private fun httpsImage(raw: String?, baseUrl: String): String? {
    val value = raw?.let { decodeEntities(it).trim() }?.ifEmpty { null } ?: return null
    val resolved = baseUrl.toHttpUrlOrNull()?.resolve(value) ?: return null
    return resolved.toString().takeIf { resolved.isHttps }
}

private fun decodeEntities(s: String): String =
    ENTITY.replace(s) { m ->
        val body = m.groupValues[1]
        when {
            body.startsWith("#x") || body.startsWith("#X") -> codePoint(body.drop(2).toIntOrNull(16))
            body.startsWith("#") -> codePoint(body.drop(1).toIntOrNull())
            else -> NAMED_ENTITIES[body]
        } ?: m.value
    }

private fun codePoint(cp: Int?): String? =
    cp?.takeIf { Character.isValidCodePoint(it) && it != 0 }?.let { String(Character.toChars(it)) }

/** First [MAX_TITLE] chars, without a dangling half of a surrogate pair. */
private fun cut(s: String): String =
    if (s.length <= MAX_TITLE) s else s.take(MAX_TITLE).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }

/** Index of `<name` (case-insensitive, followed by a non-name character) at or after [from], or -1. */
private fun findTag(s: String, name: String, from: Int): Int {
    var i = s.indexOf('<', from)
    while (i >= 0) {
        if (s.regionMatches(i + 1, name, 0, name.length, ignoreCase = true) &&
            (i + 1 + name.length >= s.length || !s[i + 1 + name.length].isLetterOrDigit())
        ) return i
        i = s.indexOf('<', i + 1)
    }
    return -1
}

/**
 * Drops comments, `<script>` and `<style>` in one linear pass. Each closing marker is searched once;
 * an unclosed one cuts the tail, so crafted input cannot make the scan quadratic.
 */
private fun stripNoise(html: String): String {
    val out = StringBuilder(html.length)
    var i = 0
    while (i < html.length) {
        val lt = html.indexOf('<', i)
        if (lt < 0) { out.append(html, i, html.length); break }
        out.append(html, i, lt)
        val close: String? = when {
            html.startsWith("<!--", lt) -> "-->"
            findTagAt(html, lt, "script") -> "</script"
            findTagAt(html, lt, "style") -> "</style"
            else -> null
        }
        if (close == null) { out.append('<'); i = lt + 1; continue }
        val from = if (close == "-->") lt + 4 else lt + 1
        val end = html.indexOf(close, from, ignoreCase = true)
        if (end < 0) break
        val gt = if (close == "-->") end + 2 else html.indexOf('>', end)
        if (gt < 0) break
        i = gt + 1
    }
    return out.toString()
}

private fun findTagAt(s: String, i: Int, name: String): Boolean =
    s.regionMatches(i + 1, name, 0, name.length, ignoreCase = true) &&
        (i + 1 + name.length >= s.length || !s[i + 1 + name.length].isLetterOrDigit())

/** Text of the first `<title>…</title>`; no closing tag means no title. */
private fun titleText(s: String): String? {
    val open = findTag(s, "title", 0)
    if (open < 0) return null
    val gt = s.indexOf('>', open)
    if (gt < 0) return null
    val end = s.indexOf("</title", gt, ignoreCase = true)
    return if (end < 0) null else s.substring(gt + 1, end)
}
