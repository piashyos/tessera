package app.tessera.ui.editor.cover

import android.os.SystemClock
import android.security.NetworkSecurityPolicy
import android.util.Log
import app.tessera.data.remote.newUnsplashClient
import app.tessera.data.repository.CoverPhotoRepositoryImpl
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class FakeUnsplashApi(private val base: String, private val photo: QaPhoto, private val ixid: String) : Interceptor {
    data class Hit(val at: Long, val method: String, val url: HttpUrl, val headers: Headers) {
        fun requestLine() = "$method ${url.encodedPath}${url.encodedQuery?.let { "?$it" }.orEmpty()}"
    }

    val hits = CopyOnWriteArrayList<Hit>()
    val downloadPath get() = "/photos/${photo.id}/download"
    val downloadLocation get() = "$base$downloadPath?ixid=$ixid"

    fun downloads(): List<Hit> = hits.filter { it.url.encodedPath == downloadPath }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val hit = Hit(SystemClock.uptimeMillis(), request.method, request.url, request.headers)
        hits += hit
        Log.i(QaTag, "fake unsplash: ${hit.requestLine()} | host ${request.url.host} | " + request.headers.joinToString(" | ") { "${it.first}: ${it.second}" })
        val body = when (request.url.encodedPath) {
            "/search/photos" -> search()
            downloadPath -> JSONObject().put("url", photo.image).toString()
            else -> null
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(if (body != null) 200 else 404)
            .message(if (body != null) "OK" else "Not Found")
            .body((body ?: "{}").toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun search(): String {
        val item = JSONObject()
            .put("id", photo.id)
            .put("width", 4000)
            .put("height", 3000)
            .put("color", photo.color)
            .put("urls", JSONObject().put("regular", photo.image).put("small", photo.thumb))
            .put("user", JSONObject().put("name", photo.author).put("links", JSONObject().put("html", QaPhotos.AuthorUrl)))
            .put("links", JSONObject().put("download_location", downloadLocation))
        return JSONObject().put("total", 1).put("total_pages", 1).put("results", JSONArray().put(item)).toString()
    }
}

@HiltAndroidTest
class NoteCoverTriggerDownloadTest : AppearanceAppTest() {
    private lateinit var s: CoverScreen

    private val base = "https://fake-unsplash.invalid"
    private val picked = QaPhotos.red.copy(id = "qa-r33", author = "R33 Author")

    @Before
    fun setUpCover() {
        FakeCovers.reset()
        runBlocking { prefs.setClassicMaterial(false) }
        s = CoverScreen(d)
    }

    @After
    fun tearDownCover() {
        FakeCovers.reset()
    }

    @Test
    fun aPhotoPickedInTheSheetSendsOneGetToItsDownloadLocation() {
        val api = FakeUnsplashApi(base, picked, "qa-ixid-r33")
        val client = newUnsplashClient().newBuilder().addInterceptor(api).build()
        FakeCovers.delegate = CoverPhotoRepositoryImpl(client, base, "test-key")
        s.log("cleartext to 127.0.0.1 permitted by the app's network policy: ${NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("127.0.0.1")}")
        seedNote(noteDao, tagDao, "cov-r33", "Trigger downloads\nSecond line", null, 1_000)
        d.launch()
        s.open("cov-r33")
        s.openSheet(add = true)
        val tile = s.awaitTile(picked)
        assertTrue("the sheet asked the fake Unsplash for photos: ${api.hits.map { it.requestLine() }}", api.hits.any { it.url.encodedPath == "/search/photos" })
        assertEquals("nothing is downloaded before the tap", emptyList<String>(), api.downloads().map { it.requestLine() })
        val tappedAt = SystemClock.uptimeMillis()
        d.tap(tile, 0)
        val deadline = tappedAt + 5_000
        while (api.downloads().isEmpty() && SystemClock.uptimeMillis() < deadline) Thread.sleep(50)
        val first = api.downloads().firstOrNull()
        s.log("the download request came ${first?.let { it.at - tappedAt }} ms after the tap")
        d.settle(2_000)
        api.hits.forEach { h ->
            s.log("R33 request: ${h.method} ${h.url}")
            h.headers.forEach { (name, value) -> s.log("R33 header: $name: $value") }
        }
        val downloads = api.downloads()
        assertTrue("a GET to ${api.downloadLocation} came within 5 s of the tap: ${first?.let { it.at - tappedAt }} ms", first != null && first.at - tappedAt <= 5_000)
        assertEquals("exactly one download request", listOf("GET ${api.downloadPath}?ixid=qa-ixid-r33"), downloads.map { it.requestLine() })
        val hit = downloads.single()
        assertEquals("the download goes to the photo's download_location", api.downloadLocation, hit.url.toString())
        assertEquals("Client-ID test-key", hit.headers["Authorization"])
        assertEquals("v1", hit.headers["Accept-Version"])
        assertEquals("the pick was reported once", listOf(picked.id), FakeCovers.tracked.toList())
        d.await("the sheet gone", 5_000) { if (s.sheetTitle() == null) Unit else null }
        s.awaitCover(QaPhotos.RedRgb)
        val label = d.await("the attribution of ${picked.author}", 10_000) { s.attributionLabel(picked.author) }
        s.log("the cover is set, the attribution ${label.toShortString()}")
        assertEquals("still exactly one download request after the cover is set", 1, api.downloads().size)
        saveQaPng(d.ctx, "r33-cover-set", s.window())
    }
}
