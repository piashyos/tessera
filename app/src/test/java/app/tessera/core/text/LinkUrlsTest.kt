package app.tessera.core.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LinkUrlsTest {

    @Test fun `scheme is added, lowercased and trimmed`() {
        assertEquals("https://example.com", normalizeLinkUrl("example.com"))
        assertEquals("https://example.com", normalizeLinkUrl("  example.com \n"))
        assertEquals("https://y", normalizeLinkUrl("HTTPS://y"))
        assertEquals("http://y/Path", normalizeLinkUrl("HTTP://y/Path"))
        assertEquals("https://example.com:8080/a", normalizeLinkUrl("example.com:8080/a"))
        assertEquals("https://localhost:3000", normalizeLinkUrl("localhost:3000"))
        assertEquals("https://пример.рф/путь", normalizeLinkUrl("пример.рф/путь"))
        assertEquals("https://a_b.example/x?q=1#f", normalizeLinkUrl("https://a_b.example/x?q=1#f"))
        assertEquals("https://x/**a****b**", normalizeLinkUrl("https://x/**a****b**"))
    }

    @Test fun `not a web link`() {
        for (s in listOf(
            "", "   ", "a b", "https://a b", "javascript:alert(1)", "https://javascript:alert(1)", "tessera-note://abc",
            "ftp://x", "mailto://x", "https://bank.com@evil.com", "https://", "http://", "https:///x", "https://:80",
            "https://a.com:80x", "x\"y", "a<b", "a>b", "//x", "://x",
        )) assertNull(normalizeLinkUrl(s), s)
    }

    @Test fun `normalization is idempotent`() {
        for (s in listOf("example.com", "HTTPS://Y", "http://a/b", " x.y:1/z ", "пример.рф", "https://a/(b)")) {
            val once = normalizeLinkUrl(s)!!
            assertEquals(once, normalizeLinkUrl(once), s)
        }
    }

    private fun urls(text: String) = findUrls(text).map { text.substring(it) }

    @Test fun `urls in text lose trailing punctuation`() {
        assertEquals(listOf("https://a.com"), urls("see https://a.com."))
        assertEquals(listOf("https://a.com/x?y=1"), urls("(https://a.com/x?y=1), ok"))
        assertEquals(listOf("https://a.com/a_(b)"), urls("go https://a.com/a_(b)!"))
        assertEquals(listOf("https://a.com/a"), urls("[https://a.com/a]"))
        assertEquals(listOf("https://a.com/a[1]"), urls("https://a.com/a[1];"))
        assertEquals(listOf("http://a.com", "HTTPS://b.com"), urls("http://a.com and HTTPS://b.com\"x"))
        assertEquals(listOf("https://a.com"), urls("a https://a.com<b>"))
    }

    @Test fun `no urls`() {
        for (s in listOf("", "http", "http://", "https://.", "httpx://a", "ftp://a.com", "https://a@b", "just text")) assertEquals(emptyList<IntRange>(), findUrls(s), s)
    }

    @Test fun `a non-breaking space ends the address`() {
        assertEquals(listOf("https://a.com"), urls("https://a.com text"))
    }

    @Test fun `single url`() {
        assertEquals("https://a.com/x", singleUrlOrNull("  https://a.com/x \n"))
        assertEquals("https://a.com", singleUrlOrNull("HTTPS://a.com"))
        assertNull(singleUrlOrNull("https://a.com and more"))
        assertNull(singleUrlOrNull("see https://a.com"))
        assertNull(singleUrlOrNull("https://a.com https://b.com"))
        assertNull(singleUrlOrNull("https://a.com."))
        assertNull(singleUrlOrNull("example.com"))
        assertNull(singleUrlOrNull(""))
    }

    @Test fun `closing quotes and the ellipsis end the sentence, not the address`() {
        assertEquals(listOf("https://a.com"), urls("«https://a.com»"))
        assertEquals(listOf("https://a.com"), urls("“https://a.com”"))
        assertEquals(listOf("https://a.com"), urls("https://a.com…"))
        assertEquals(listOf("https://a.com"), urls("it’s https://a.com’"))
    }

    @Test fun `many closing brackets at the end take linear time`() {
        val text = "https://a" + ")".repeat(200_000)
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(1)) {
            assertEquals(listOf("https://a"), findUrls(text).map { text.substring(it) })
        }
        val mixed = "https://a" + "(".repeat(100_000) + ")".repeat(200_000)
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(1)) { findUrls(mixed) }
    }

    @Test fun `an IPv6 host is up to the bracket and a port comes after it`() {
        assertEquals("https://[::1]/", normalizeLinkUrl("https://[::1]/"))
        assertEquals("https://[::1]:8080/a", normalizeLinkUrl("https://[::1]:8080/a"))
        assertEquals("https://[2001:db8::1]", normalizeLinkUrl("[2001:db8::1]"))
        for (s in listOf("https://[::1]x/", "https://[x](https:", "https://[]/", "https://[::1", "https://a(b).com", "https://a]b", "https://[::1]:8a")) assertNull(normalizeLinkUrl(s), s)
    }

    @Test fun `a backtick after an address is not part of it`() {
        assertEquals(listOf("https://x.com"), urls("see `https://x.com` ok"))
        assertEquals(listOf("https://x.com/a"), urls("`https://x.com/a`."))
    }

    @Test fun `a backtick in an address is written as percent sixty`() {
        assertEquals("https://x/%60c%60/", normalizeLinkUrl("https://x/`c`/"))
        assertEquals("https://x/%60", normalizeLinkUrl("x/`"))
        assertEquals("https://x/%60", normalizeLinkUrl("https://x/%60"), "canonical stays canonical")
        assertEquals(listOf("https://x/`c"), "see https://x/`c` ok".let { t -> findUrls(t).map { t.substring(it) } })
        assertEquals("https://x/%60c", singleUrlOrNull("https://x/`c"))
    }
}
