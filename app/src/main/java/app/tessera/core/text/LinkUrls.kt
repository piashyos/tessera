package app.tessera.core.text

// URL helpers of the link feature (spec §3.4). Pure Kotlin: `java.net.URI` rejects `пример.рф` and `_` in a host.

private fun isBlockedChar(c: Char) = c.isWhitespace() || c == '<' || c == '>' || c == '"'

/** A longer address is none: a note from outside must not make the editor look at a megabyte of one, and it bounds the search of `(url)` in the parser. */
internal const val MAX_URL_LENGTH = 2048

/**
 * The canonical form of a link address, or `null` if it is not a web link. Only http/https; an input without a scheme gets
 * `https://`. Idempotent: `normalizeLinkUrl(normalizeLinkUrl(x)) == normalizeLinkUrl(x)`.
 */
fun normalizeLinkUrl(input: String): String? {
    val s = input.trim()
    if (s.isEmpty() || s.any(::isBlockedChar)) return null
    val full = when {
        s.startsWith("https://", ignoreCase = true) -> "https://" + s.substring(8)
        s.startsWith("http://", ignoreCase = true) -> "http://" + s.substring(7)
        "://" in s -> return null // somebody else's scheme
        else -> "https://$s" // `example.com:8080`, `localhost:3000`, `javascript:alert(1)` are no schemes
    }.replace("`", "%60") // not valid in a URL (RFC 3986); a canonical address has none, so the end of a link is never inside a code span (the parser stays linear)
    if (full.length > MAX_URL_LENGTH) return null
    val rest = full.substring(full.indexOf("//") + 2)
    val authority = rest.substring(0, rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it })
    if ('@' in authority) return null // `https://bank.com@evil`
    val host: String
    val port: String
    if (authority.startsWith("[")) { // IPv6: the host is up to `]`, a port only after `]:`
        val close = authority.indexOf(']')
        if (close < 2 || !authority.substring(1, close).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return null
        host = authority.substring(0, close + 1)
        val rest = authority.substring(close + 1)
        if (rest.isNotEmpty() && !rest.startsWith(":")) return null
        port = rest.removePrefix(":")
    } else {
        val colon = authority.lastIndexOf(':')
        host = if (colon >= 0) authority.substring(0, colon) else authority
        port = if (colon >= 0) authority.substring(colon + 1) else ""
        if (host.any { it == '[' || it == ']' || it == '(' || it == ')' }) return null
    }
    if (host.isEmpty() || !port.all { it in '0'..'9' }) return null
    return full
}

/** Punctuation that ends a sentence, not an address. */
private const val URL_TRAILING_PUNCT = ".,;:!?'\"»”’…`"

/** Ranges of the web addresses in [text]: `https?://…` up to a blank, `<`, `>` or `"`, without trailing punctuation. */
fun findUrls(text: String): List<IntRange> {
    val out = ArrayList<IntRange>()
    var from = 0
    while (true) {
        val http = text.indexOf("http", from, ignoreCase = true)
        if (http < 0) break
        val schemeEnd = when {
            text.startsWith("https://", http, ignoreCase = true) -> http + 8
            text.startsWith("http://", http, ignoreCase = true) -> http + 7
            else -> { from = http + 4; continue }
        }
        var end = schemeEnd
        while (end < text.length && !isBlockedChar(text[end])) end++
        from = end
        end = trimTrailing(text, http, end)
        if (end > schemeEnd && normalizeLinkUrl(text.substring(http, end)) != null) out += http until end
    }
    return out
}

/** Cuts the end of the candidate [start] until [endExclusive]: sentence punctuation, and a closing bracket that has no opening one in the candidate (counted once, then kept up to date). */
private fun trimTrailing(text: String, start: Int, endExclusive: Int): Int {
    val pairs = "()[]{}"
    val opens = IntArray(3)
    val closes = IntArray(3)
    for (i in start until endExclusive) {
        val k = pairs.indexOf(text[i])
        if (k >= 0) { if (k % 2 == 0) opens[k / 2]++ else closes[k / 2]++ }
    }
    var end = endExclusive
    while (end > start) {
        val c = text[end - 1]
        val k = pairs.indexOf(c)
        if (c in URL_TRAILING_PUNCT) {
            end--
        } else if (k % 2 == 1 && closes[k / 2] > opens[k / 2]) {
            closes[k / 2]--
            end--
        } else {
            break
        }
    }
    return end
}

/** The one canonical address that is all of [text] (blanks around aside), else `null`. */
fun singleUrlOrNull(text: String): String? {
    val t = text.trim()
    val range = findUrls(t).singleOrNull() ?: return null
    return if (range.first == 0 && range.last == t.length - 1) normalizeLinkUrl(t) else null
}

/** [url] without its scheme: `example.com/path` for `https://example.com/path`. */
fun linkWithoutScheme(url: String): String = url.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")

/** The host of [url] without `www.` and the port: what a card shows under its title. */
fun linkHost(url: String): String {
    val rest = linkWithoutScheme(url)
    val authority = rest.substring(0, rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it })
    val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    return host.removePrefix("www.")
}
