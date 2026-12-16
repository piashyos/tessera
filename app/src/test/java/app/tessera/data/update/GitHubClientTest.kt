package app.tessera.data.update

import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GitHubClientTest {
    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `client has no call timeout so a large apk is not cut off`() {
        assertEquals(0, newGitHubClient("1.2.3").callTimeoutMillis)
    }

    @Test
    fun `client uses its own connect and read timeouts`() {
        val client = newGitHubClient("1.2.3")
        assertEquals(10_000, client.connectTimeoutMillis)
        assertEquals(30_000, client.readTimeoutMillis)
    }

    @Test
    fun `client follows redirects but not ssl scheme downgrades`() {
        val client = newGitHubClient("1.2.3")
        assertTrue(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }

    @Test
    fun `client sends the app user agent`() {
        server.enqueue(MockResponse().setBody("ok"))
        newGitHubClient("1.2.3").newCall(Request.Builder().url(server.url("/x")).build()).execute().close()
        assertEquals("Tessera/1.2.3", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("User-Agent"))
    }

    @Test
    fun `client follows a redirect to the asset`() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/asset").toString()))
        server.enqueue(MockResponse().setBody("apk"))
        val body =
            newGitHubClient("1.2.3").newCall(Request.Builder().url(server.url("/download")).build()).execute().use {
                it.body!!.string()
            }
        assertEquals("apk", body)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `client drops cookies`() {
        server.enqueue(MockResponse().setHeader("Set-Cookie", "a=b").setBody("1"))
        server.enqueue(MockResponse().setBody("2"))
        val client = newGitHubClient("1.2.3")
        client.newCall(Request.Builder().url(server.url("/one")).build()).execute().close()
        client.newCall(Request.Builder().url(server.url("/two")).build()).execute().close()
        server.takeRequest()
        assertEquals(null, server.takeRequest().getHeader("Cookie"))
    }
}
