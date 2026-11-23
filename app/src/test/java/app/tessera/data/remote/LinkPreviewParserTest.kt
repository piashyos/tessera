package app.tessera.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.Timeout

class LinkPreviewParserTest {
    @get:Rule
    val timeout: Timeout = Timeout(2, TimeUnit.SECONDS)

    private val base = "https://example.com/a/b"

    private fun parse(html: String) = parseLinkPreview(html, base)

    @Test
    fun `og wins over twitter and title`() {
        val p = parse(
            """<head><title>T</title><meta name="twitter:title" content="TW">
            <meta property="og:title" content="OG"><meta property="og:site_name" content="Site"></head>""",
        )
        assertEquals("OG", p.title)
        assertEquals("Site", p.siteName)
        assertEquals(base, p.url)
    }

    @Test
    fun `twitter then title as fallbacks`() {
        assertEquals("TW", parse("""<meta name="twitter:title" content="TW"><title>T</title>""").title)
        assertEquals("T", parse("<title>T</title>").title)
        assertNull(parse("<p>nothing</p>").title)
    }

    @Test
    fun `attribute order quotes and case do not matter`() {
        val p = parse("""<META CONTENT='Single' PROPERTY=og:title>""")
        assertEquals("Single", p.title)
    }

    @Test
    fun `image resolves relative to https base and keeps only https`() {
        assertEquals("https://example.com/img/x.png", parse("""<meta property="og:image" content="/img/x.png">""").imageUrl)
        assertEquals("https://example.com/a/x.png", parse("""<meta property="og:image" content="x.png">""").imageUrl)
        assertEquals("https://cdn.test/x.png", parse("""<meta property="og:image" content="//cdn.test/x.png">""").imageUrl)
        assertNull(parse("""<meta property="og:image" content="http://cdn.test/x.png">""").imageUrl)
        assertNull(parse("""<meta property="og:image" content="javascript:alert(1)">""").imageUrl)
    }

    @Test
    fun `unusable og image falls through to twitter image`() {
        val p = parse("""<meta property="og:image" content="http://a/x.png"><meta name="twitter:image" content="https://b/y.png">""")
        assertEquals("https://b/y.png", p.imageUrl)
    }

    @Test
    fun `entities are decoded once and spaces collapse`() {
        val p = parse("<title>  Tom &amp; Jerry &quot;q&quot; &#39;s&#x27; &#8212;\n\n  &amp;lt; &bogus; </title>")
        assertEquals("Tom & Jerry \"q\" 's' — &lt; &bogus;", p.title)
    }

    @Test
    fun `invalid numeric entity is left as is`() {
        assertEquals("a &#1114112; b", parse("<title>a &#1114112; b</title>").title)
    }

    @Test
    fun `title is cut to 300 characters`() {
        assertEquals(300, parse("<title>${"x".repeat(500)}</title>").title!!.length)
    }

    @Test
    fun `blank title is null`() {
        assertNull(parse("""<meta property="og:title" content="   "><title> </title>""").title)
    }

    @Test
    fun `meta inside comments and scripts is ignored`() {
        val p = parse("""<!-- <meta property="og:title" content="C"> --><script>var s='<meta property="og:title" content="S">'</script><title>Real</title>""")
        assertEquals("Real", p.title)
    }

    @Test
    fun `surrogate pair is not cut in half`() {
        assertEquals(299, parse("<title>" + "x".repeat(299) + "\uD83D\uDE00</title>").title!!.length)
        assertEquals(300, parse("<title>" + "x".repeat(298) + "\uD83D\uDE00</title>").title!!.length)
    }

    // Each of these used to be quadratic (34 s for 256 KB of "<script "); the class timeout is 2 s.
    private val big = 256 * 1024

    @Test
    fun `unclosed script is linear and the tail is dropped`() {
        val p = parse("<title>T</title>" + "<script ".repeat(big / 8))
        assertEquals("T", p.title)
    }

    @Test
    fun `unclosed style comment title and meta are linear`() {
        parse("<style ".repeat(big / 7))
        parse("<!--".repeat(big / 4))
        assertEquals(null, parse("<title>".repeat(big / 7)).title)
        parse("<meta ".repeat(big / 6))
        parse("<meta " + "a".repeat(big))
        parse("<meta a=\"" + "b=".repeat(big / 2))
    }

    @Test
    fun `many closed scripts and metas are linear`() {
        val html = "<script>x</script><meta property=\"og:title\" content=\"M\">".repeat(big / 60)
        assertEquals("M", parse(html).title)
    }

    @Test
    fun `script text is skipped but a later title is found`() {
        assertEquals("Real", parse("<SCRIPT type=x>if (a<b) {}</SCRIPT ><title>Real</title>").title)
        assertEquals("Real", parse("<style>a{}</style><!-- x --><title>Real</title>").title)
    }

    @Test
    fun `title without a closing tag gives no title`() {
        assertEquals(null, parse("<title>Never closed").title)
    }
}
