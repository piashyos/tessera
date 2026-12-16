package app.tessera.ui.update

import android.content.Context
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.core.di.AppUpdateNetworkModule
import app.tessera.core.di.GitHubHttp
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Singleton
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONObject

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AppUpdateNetworkModule::class])
object FakeGitHubModule {
    @Provides
    @Singleton
    @GitHubHttp
    fun provideGitHubClient(): OkHttpClient = OkHttpClient.Builder().addInterceptor(FakeGitHub).build()
}

object FakeGitHub : Interceptor {
    const val Version = "99.0.0"
    const val LatestPath = "/repos/piashyos/tessera/releases/latest"
    const val AssetUrl = "https://github.com/piashyos/tessera/releases/download/v$Version/tessera-$Version.apk"

    val latestRequests = AtomicInteger()
    val assetRequests = AtomicInteger()
    val servedBytes = AtomicLong()

    private val latestWithoutAnswer = AtomicInteger()

    @Volatile private var served: ServedApk? = null

    @Volatile var downloadMs: Long = defaultDownloadMs()
        private set

    @Volatile var breakAtFraction: Float? = null

    val apk: File? get() = served?.file

    fun serve(file: File, downloadMs: Long = defaultDownloadMs()) {
        check(file.isFile && file.length() > 0) { "fixture APK missing or empty: $file" }
        this.downloadMs = downloadMs
        served = ServedApk(file, releaseJson(file.length(), sha256Hex(file)))
    }

    fun serveOwnApk(context: Context, downloadMs: Long = defaultDownloadMs()): File {
        val info = context.applicationInfo
        check(info.splitSourceDirs.isNullOrEmpty()) {
            "app.tessera is installed as split APKs ${info.splitSourceDirs?.toList()}: base.apk alone is not a whole fixture"
        }
        return File(info.sourceDir).also { serve(it, downloadMs) }
    }

    fun dropNextLatestRequests(count: Int = 1) {
        latestWithoutAnswer.set(count)
    }

    fun reset() {
        served = null
        downloadMs = defaultDownloadMs()
        breakAtFraction = null
        latestWithoutAnswer.set(0)
        latestRequests.set(0)
        assetRequests.set(0)
        servedBytes.set(0)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val current = served
        return when {
            request.url.encodedPath == LatestPath -> {
                val attempt = latestRequests.incrementAndGet()
                if (latestWithoutAnswer.getAndUpdate { (it - 1).coerceAtLeast(0) } > 0) {
                    throw IOException("fixture: releases/latest request $attempt dropped without an answer")
                }
                if (current == null) json(request, 404, NotFoundJson) else json(request, 200, current.releaseJson)
            }
            request.url.toString() == AssetUrl && current != null -> {
                assetRequests.incrementAndGet()
                servedBytes.set(0)
                asset(request, current.file)
            }
            else -> json(request, 404, NotFoundJson)
        }
    }

    private fun asset(request: Request, file: File): Response {
        val size = file.length()
        val limit = breakAtFraction?.let { (size * it).toLong() }
        val body: ResponseBody =
            PacedSource(FileInputStream(file).source(), size, downloadMs, limit, servedBytes)
                .buffer()
                .asResponseBody(ApkMimeType.toMediaType(), size)
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", ApkMimeType)
            .body(body)
            .build()
    }

    private fun json(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Not Found")
            .body(body.toResponseBody(JsonType.toMediaType()))
            .build()

    private fun releaseJson(size: Long, sha256: String): String =
        JSONObject()
            .put("tag_name", "v$Version")
            .put("name", "Tessera $Version")
            .put("draft", false)
            .put("prerelease", false)
            .put("body", ReleaseBody)
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "tessera-$Version.apk")
                        .put("content_type", ApkMimeType)
                        .put("size", size)
                        .put("digest", "sha256:$sha256")
                        .put("browser_download_url", AssetUrl),
                ),
            )
            .toString()

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun defaultDownloadMs(): Long =
        InstrumentationRegistry.getArguments().getString("downloadMs")?.toLongOrNull() ?: 20_000L

    private class ServedApk(val file: File, val releaseJson: String)

    private class PacedSource(
        delegate: Source,
        private val total: Long,
        private val durationMs: Long,
        private val breakAt: Long?,
        private val served: AtomicLong,
    ) : ForwardingSource(delegate) {
        private val startedAt = SystemClock.elapsedRealtime()
        private var read = 0L

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (breakAt != null && read >= breakAt) throw IOException("fixture: connection reset at $read of $total bytes")
            val count = super.read(sink, byteCount)
            if (count > 0) {
                read += count
                served.set(read)
                val due = startedAt + durationMs * read / total
                val wait = due - SystemClock.elapsedRealtime()
                if (wait > 0) Thread.sleep(wait)
            }
            return count
        }
    }

    private const val JsonType = "application/json; charset=utf-8"
    private const val NotFoundJson =
        """{"message":"Not Found","documentation_url":"https://docs.github.com/rest/releases/releases#get-the-latest-release","status":"404"}"""

    private val ReleaseBody =
        """
        This release adds photo covers for notes and redraws the menus and icons across the app. Versions 0.15.1 to 0.17.0 were not published here, so their changes ship in this release as well.

        ## What's new

        - **Note covers from Unsplash.** In a note's menu, choose Add cover and pick a landscape photo: search Unsplash or start from presets like Nature, Mountains and Ocean. The cover runs edge to edge under the status bar, and the page fades over it. As you scroll, the photo slides away and the header fills in smoothly. Change cover and Remove cover are in the same menu. Covers sync with your notes, shared notes included.
        - **Photo credit.** Each cover reads "Photo by *author* on Unsplash"; the name opens the author's profile and "Unsplash" opens the site.
        - **Cover gradient switch.** Turn it off in settings and the photo sits as a block under the header instead of fading into the page.
        - **Grouped menus.** Menus show their items in rounded groups with space between them, and destructive items such as Delete are red. This covers the note menu, the folder menu and the role menus for shared notes.
        - **New icons.** Icons across the app are now filled Fluent System Icons.
        - **Hidden settings.** Tap the version row in settings ten times to open a sheet with an option to hide the photo credit on covers.

        ## Fixes

        - The header over a cover no longer shows a hard line at its lower edge while scrolling, and the tag chips lose their backdrop once the photo is gone.
        - Image selection handles sit on the rounded corner and are no longer cut off at the edge of the text column.
        - Inline images have rounded corners and smaller handles, checkboxes are round, and the image selection frame stays inside the editor.

        ## Install

        Download `tessera-$Version.apk` below and open it on the phone (Android 8.0 or newer).
        """.trimIndent()
}
