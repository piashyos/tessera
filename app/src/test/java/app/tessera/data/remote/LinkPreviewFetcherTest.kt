package app.tessera.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class LinkPreviewFetcherTest {
    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    // MockWebServer is plain http, so tests loosen the https-only rule; the production default is tested last.
    private fun fetcher(allow: (okhttp3.HttpUrl) -> Boolean = { true }, tweak: (okhttp3.OkHttpClient.Builder) -> Unit = {}) =
        OkHttpLinkPreviewFetcher(newLinkPreviewClient(allow, Dns.SYSTEM, javax.net.SocketFactory.getDefault()).newBuilder().also(tweak).build(), allow)

    private fun html(body: String, type: String = "text/html; charset=utf-8") =
        MockResponse().setHeader("Content-Type", type).setBody(body)

    @Test
    fun `fetches and parses html and keeps the requested url`() = runTest {
        server.enqueue(html("""<title>Hello</title><meta property="og:image" content="x.png">"""))
        val url = server.url("/p").toString()

        val p = fetcher().fetch(url)!!

        assertEquals(url, p.url)
        assertEquals("Hello", p.title)
        // http base: the relative image is not https, so it is dropped.
        assertNull(p.imageUrl)
        assertNull(server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun `non html content type gives null`() = runTest {
        server.enqueue(html("""{"title":"x"}""", "application/json"))
        assertNull(fetcher().fetch(server.url("/").toString()))
    }

    @Test
    fun `missing content type gives null`() = runTest {
        server.enqueue(MockResponse().setBody("<title>x</title>"))
        assertNull(fetcher().fetch(server.url("/").toString()))
    }

    @Test
    fun `http error gives null`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setHeader("Content-Type", "text/html").setBody("<title>x</title>"))
        assertNull(fetcher().fetch(server.url("/").toString()))
    }

    @Test
    fun `body larger than the limit is read up to the limit and still parsed`() = runTest {
        val head = "<title>Early</title>"
        server.enqueue(html(head + "x".repeat(2 * MAX_PREVIEW_BYTES.toInt())))
        assertEquals("Early", fetcher().fetch(server.url("/").toString())!!.title)
    }

    @Test
    fun `text after the limit is not read`() = runTest {
        server.enqueue(html("x".repeat(MAX_PREVIEW_BYTES.toInt()) + "<title>Late</title>"))
        assertNull(fetcher().fetch(server.url("/").toString())!!.title)
    }

    @Test
    fun `charset comes from the header, then from meta, default utf-8`() = runTest {
        val latin = "<title>café</title>".toByteArray(Charsets.ISO_8859_1)
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=iso-8859-1").setBody(okio.Buffer().write(latin)))
        assertEquals("café", fetcher().fetch(server.url("/").toString())!!.title)

        val meta = "<meta charset=\"windows-1251\"><title>".toByteArray() + "Привет".toByteArray(charset("windows-1251")) + "</title>".toByteArray()
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(okio.Buffer().write(meta)))
        assertEquals("Привет", fetcher().fetch(server.url("/").toString())!!.title)

        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(okio.Buffer().write("<title>Привет</title>".toByteArray())))
        assertEquals("Привет", fetcher().fetch(server.url("/").toString())!!.title)
    }

    @Test
    fun `redirect to a disallowed address gives null and the target is never requested`() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/bad").toString()))
        server.enqueue(html("<title>Evil</title>"))
        val f = fetcher(allow = { !it.encodedPath.startsWith("/bad") })

        assertNull(f.fetch(server.url("/start").toString()))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `redirect to an allowed address is followed and parsed`() = runTest {
        server.enqueue(MockResponse().setResponseCode(301).setHeader("Location", server.url("/final").toString()))
        server.enqueue(html("<title>Final</title>"))
        val requested = server.url("/start").toString()

        val p = fetcher().fetch(requested)!!

        assertEquals("Final", p.title)
        assertEquals(requested, p.url)
    }

    @Test
    fun `slow server gives null`() = runTest {
        server.enqueue(html("<title>x</title>").setBodyDelay(2, TimeUnit.SECONDS))
        val f = fetcher { it.readTimeout(200, TimeUnit.MILLISECONDS) }
        assertNull(f.fetch(server.url("/").toString()))
    }

    @Test
    fun `production rule is https only - http gives null without any request`() = runTest {
        server.enqueue(html("<title>x</title>"))
        val prod = OkHttpLinkPreviewFetcher(newLinkPreviewClient())

        assertNull(prod.fetch(server.url("/").toString()))
        assertNull(prod.fetch("ftp://example.com/"))
        assertNull(prod.fetch("not a url"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `production client refuses a plain http hop even when called directly`() {
        server.enqueue(html("<title>x</title>"))
        val client = newLinkPreviewClient()
        val failed = runCatching { client.newCall(okhttp3.Request.Builder().url(server.url("/")).build()).execute().close() }
        assertTrue(failed.isFailure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `production rule refuses the local network even over https, without any request`() = runTest {
        val prod = OkHttpLinkPreviewFetcher(newLinkPreviewClient())
        val port = server.port
        listOf(
            "https://localhost:$port/", "https://LOCALHOST.:$port/", "https://printer.local:$port/",
            "https://127.0.0.1:$port/", "https://[::1]:$port/", "https://192.168.1.1:$port/", "https://10.0.0.5:$port/",
            "https://[fd12::1]:$port/",
        ).forEach { assertNull(it, prod.fetch(it)) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `cancelling the coroutine cancels the call`() {
        server.enqueue(html("<title>x</title>").setBodyDelay(5, TimeUnit.SECONDS))
        val client = newLinkPreviewClient({ true }, Dns.SYSTEM, javax.net.SocketFactory.getDefault())
        val f = OkHttpLinkPreviewFetcher(client) { true }
        runBlocking {
            val job = async(Dispatchers.Default) { f.fetch(server.url("/").toString()) }
            assertTrue(server.takeRequest(2, TimeUnit.SECONDS) != null)
            job.cancel()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (client.dispatcher.runningCallsCount() > 0 && System.nanoTime() < deadline) Thread.sleep(20)
            assertEquals(0, client.dispatcher.runningCallsCount())
        }
    }

    @Test
    fun `numeric ipv4 shorthand gives null without any request`() = runTest {
        val prod = OkHttpLinkPreviewFetcher(newLinkPreviewClient())
        listOf("https://2130706433/", "https://127.1/", "https://0/", "https://0x7f.0.0.1/", "https://017700000001/")
            .forEach { assertNull(it, prod.fetch(it)) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `redirect to a local address never opens a connection`() = runTest {
        val target = MockWebServer().apply { start() }
        try {
            target.enqueue(html("<title>Internal</title>"))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://127.0.0.1:${target.port}/admin"))
            // Hop predicate and Dns are wide open here: only the socket factory can stop the second hop.
            val client = newLinkPreviewClient({ true }, Dns.SYSTEM, PublicOnlySocketFactory { it.port == target.port })

            assertNull(OkHttpLinkPreviewFetcher(client) { true }.fetch(server.url("/start").toString()))
            assertEquals(1, server.requestCount)
            assertEquals(0, target.requestCount)
            assertNull(target.takeRequest(300, TimeUnit.MILLISECONDS))
        } finally {
            target.shutdown()
        }
    }

    @Test
    fun `every request of the client gets the neutral user agent unless it sets its own`() {
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("b"))
        val client = newLinkPreviewClient({ true }, Dns.SYSTEM, javax.net.SocketFactory.getDefault())

        client.newCall(okhttp3.Request.Builder().url(server.url("/img.png")).build()).execute().close()
        client.newCall(okhttp3.Request.Builder().url(server.url("/x")).header("User-Agent", "Mine/1").build()).execute().close()

        assertEquals("Mozilla/5.0 (compatible; LinkPreview)", server.takeRequest().getHeader("User-Agent"))
        assertEquals("Mine/1", server.takeRequest().getHeader("User-Agent"))
    }

    @Test
    fun `page fetch goes out with the neutral user agent`() = runTest {
        server.enqueue(html("<title>x</title>"))
        fetcher().fetch(server.url("/").toString())
        assertEquals("Mozilla/5.0 (compatible; LinkPreview)", server.takeRequest().getHeader("User-Agent"))
    }
}
