package app.tessera.data.repository

import app.tessera.data.remote.newUnsplashClient
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CoverPhotoRepositoryImplTest {
    private val server = MockWebServer()
    private val other = MockWebServer()

    @Before
    fun setUp() {
        server.start()
        other.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        other.shutdown()
    }

    private fun repo(key: String = "KEY", base: String = server.url("/").toString()) =
        CoverPhotoRepositoryImpl(newUnsplashClient(), base, key)

    private fun photo(
        id: String = "p1",
        width: Int = 4000,
        height: Int = 3000,
        regular: String? = "https://images.unsplash.com/photo-$id?ixid=abc&w=1080",
        small: String? = "https://images.unsplash.com/photo-$id?ixid=abc&w=400",
        color: String? = "#112233",
        name: String? = "Ann",
        profile: String? = "https://unsplash.com/@ann",
        download: String? = "${server.url("/photos/$id/download")}?ixid=abc",
    ): JSONObject =
        JSONObject().apply {
            put("id", id)
            put("width", width)
            put("height", height)
            put("color", color ?: JSONObject.NULL)
            put(
                "urls",
                JSONObject().apply {
                    regular?.let { put("regular", it) }
                    small?.let { put("small", it) }
                },
            )
            put("user", JSONObject().apply {
                put("name", name ?: JSONObject.NULL)
                put("links", JSONObject().apply { profile?.let { put("html", it) } })
            })
            put("links", JSONObject().apply { download?.let { put("download_location", it) } })
        }

    private fun page(vararg photos: JSONObject) =
        MockResponse().setBody(JSONObject().put("total", photos.size).put("results", JSONArray(photos.toList())).toString())

    private suspend fun photos(vararg items: JSONObject): List<CoverPhoto> {
        server.enqueue(page(*items))
        return (repo().search("q") as CoverPhotosResult.Photos).photos
    }

    @Test
    fun `search sends a get with the landscape query, page size, content filter and both headers`() = runTest {
        server.enqueue(page())

        repo(key = "SECRET").search("new york & sky")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/search/photos", request.requestUrl!!.encodedPath)
        assertEquals("new york & sky", request.requestUrl!!.queryParameter("query"))
        assertEquals("landscape", request.requestUrl!!.queryParameter("orientation"))
        assertEquals("30", request.requestUrl!!.queryParameter("per_page"))
        assertEquals("high", request.requestUrl!!.queryParameter("content_filter"))
        assertEquals("Client-ID SECRET", request.getHeader("Authorization"))
        assertEquals("v1", request.getHeader("Accept-Version"))
    }

    @Test
    fun `search parses every field of a photo`() = runTest {
        val result = photos(photo())

        assertEquals(
            CoverPhoto(
                id = "p1",
                thumbUrl = "https://images.unsplash.com/photo-p1?ixid=abc&w=400",
                imageUrl = "https://images.unsplash.com/photo-p1?ixid=abc&w=1080",
                color = "#112233",
                authorName = "Ann",
                authorUrl = "https://unsplash.com/@ann",
                downloadLocation = server.url("/photos/p1/download").toString() + "?ixid=abc",
            ),
            result.single(),
        )
    }

    @Test
    fun `search keeps the order and returns an empty list for an empty page`() = runTest {
        assertEquals(listOf("a", "b", "c"), photos(photo("a"), photo("b"), photo("c")).map { it.id })
        assertTrue(photos().isEmpty())
    }

    @Test
    fun `portrait and square photos are dropped`() = runTest {
        val result = photos(photo("wide"), photo("tall", width = 3000, height = 4000), photo("sq", width = 3000, height = 3000))

        assertEquals(listOf("wide"), result.map { it.id })
    }

    @Test
    fun `photos without regular or small urls are dropped`() = runTest {
        val result = photos(photo("ok"), photo("noReg", regular = null), photo("noSmall", small = null))

        assertEquals(listOf("ok"), result.map { it.id })
    }

    @Test
    fun `photos whose image urls are not on the images host are dropped`() = runTest {
        val result = photos(
            photo("ok"),
            photo("plus", regular = "https://plus.unsplash.com/premium_photo-1"),
            photo("smallEvil", small = "https://evil.com/p.jpg"),
            photo("regularEvil", regular = "https://images.unsplash.com.evil.com/p.jpg"),
            photo("at", regular = "https://images.unsplash.com@evil.com/p.jpg"),
            photo("http", regular = "http://images.unsplash.com/p.jpg"),
        )

        assertEquals(listOf("ok"), result.map { it.id })
    }

    @Test
    fun `an author url outside unsplash com becomes empty and the photo stays`() = runTest {
        val result = photos(
            photo("a", profile = "https://evil.com/@ann"),
            photo("b", profile = "https://unsplash.com.evil.com/@ann"),
            photo("c", profile = "javascript:alert(1)"),
            photo("d", profile = null),
        )

        assertEquals(listOf("a", "b", "c", "d"), result.map { it.id })
        assertTrue(result.all { it.authorUrl == "" })
    }

    @Test
    fun `a missing or malformed color becomes null and a missing author name becomes empty`() = runTest {
        val result = photos(photo("a", color = null, name = null), photo("b", color = "red"))

        assertNull(result[0].color)
        assertEquals("", result[0].authorName)
        assertNull(result[1].color)
    }

    @Test
    fun `an unparsable item is skipped without failing the page`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"results":[7,{"id":"x"},${photo("ok")}]}"""),
        )

        assertEquals(listOf("ok"), (repo().search("q") as CoverPhotosResult.Photos).photos.map { it.id })
    }

    @Test
    fun `401 is NotConfigured`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        assertEquals(CoverPhotosResult.NotConfigured, repo().search("q"))
    }

    @Test
    fun `403 with an exhausted limit and 429 are RateLimited`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setHeader("X-Ratelimit-Remaining", "0"))
        server.enqueue(MockResponse().setResponseCode(429))

        assertEquals(CoverPhotosResult.RateLimited, repo().search("q"))
        assertEquals(CoverPhotosResult.RateLimited, repo().search("q"))
    }

    @Test
    fun `403 without an exhausted limit is Failed`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(403).setHeader("X-Ratelimit-Remaining", "12"))

        assertEquals(CoverPhotosResult.Failed, repo().search("q"))
        assertEquals(CoverPhotosResult.Failed, repo().search("q"))
    }

    @Test
    fun `server errors, a dropped connection and a redirect are Failed`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/x").toString()))

        assertEquals(CoverPhotosResult.Failed, repo().search("q"))
        assertEquals(CoverPhotosResult.Failed, repo().search("q"))
        assertEquals(CoverPhotosResult.Failed, repo().search("q"))
        assertEquals(0, other.requestCount)
    }

    @Test
    fun `malformed json and a body without results are Failed`() = runTest {
        server.enqueue(MockResponse().setBody("<html>oops"))
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setBody(""))

        repeat(4) { assertEquals(CoverPhotosResult.Failed, repo().search("q")) }
    }

    @Test
    fun `an unreachable server is Failed`() = runTest {
        val dead = MockWebServer().apply { start() }
        val base = dead.url("/").toString()
        dead.shutdown()

        assertEquals(CoverPhotosResult.Failed, repo(base = base).search("q"))
    }

    @Test
    fun `an empty key is NotConfigured and makes no request`() = runTest {
        assertEquals(CoverPhotosResult.NotConfigured, repo(key = "").search("q"))
        assertEquals(CoverPhotosResult.NotConfigured, repo(key = "  ").search("q"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `trackDownload sends a get to the download location on the base origin with the same headers`() = runTest {
        server.enqueue(MockResponse().setBody("""{"url":"x"}"""))
        val photo = photos2("p9")

        repo(key = "SECRET").trackDownload(photo)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("GET", request.method)
        assertEquals("/photos/p9/download?ixid=abc", request.path)
        assertEquals("Client-ID SECRET", request.getHeader("Authorization"))
        assertEquals("v1", request.getHeader("Accept-Version"))
    }

    @Test
    fun `trackDownload sends nothing and leaks no key to another host, port or scheme`() = runTest {
        val repo = repo(key = "SECRET")
        val base = server.url("/photos/p/download")

        listOf(
            other.url("/photos/p/download").toString(),
            "https://evil.com/photos/p/download",
            "http://${base.host}:${base.port + 1}/photos/p/download",
            "https://${base.host}:${base.port}/photos/p/download",
            "http://evil.com@${base.host}:${other.port}/photos/p/download",
            "not a url",
            "",
        ).forEach { repo.trackDownload(photos2("p").copy(downloadLocation = it)) }

        assertEquals(0, server.requestCount)
        assertEquals(0, other.requestCount)
    }

    @Test
    fun `trackDownload swallows errors and does not follow redirects`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/x").toString()))

        repeat(3) { repo().trackDownload(photos2("p")) }

        assertEquals(3, server.requestCount)
        assertEquals(0, other.requestCount)
    }

    @Test
    fun `trackDownload with an empty key sends nothing`() = runTest {
        repo(key = "").trackDownload(photos2("p"))

        assertEquals(0, server.requestCount)
    }

    private fun photos2(id: String) =
        CoverPhoto(
            id = id,
            thumbUrl = "https://images.unsplash.com/t",
            imageUrl = "https://images.unsplash.com/i",
            color = null,
            authorName = "Ann",
            authorUrl = "",
            downloadLocation = "${server.url("/photos/$id/download")}?ixid=abc",
        )
}
