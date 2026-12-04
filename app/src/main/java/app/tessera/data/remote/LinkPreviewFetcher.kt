package app.tessera.data.remote

import app.tessera.domain.model.LinkPreview
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

fun interface LinkPreviewFetcher {
    /** `null` on any failure; never throws. */
    suspend fun fetch(url: String): LinkPreview?
}

internal const val MAX_PREVIEW_BYTES = 256L * 1024

/**
 * A link-preview crawler's, no user data: YouTube puts its `og:*` and `<title>` within [MAX_PREVIEW_BYTES] only for crawlers.
 * Wikimedia answers 403 to OkHttp's default, an empty one and `facebookexternalhit`.
 */
internal const val PREVIEW_USER_AGENT = "Twitterbot/1.0"

/**
 * The client for page fetches: no cookies, no auth (never the Drive client), and every hop —
 * including redirects — must satisfy [allow] before a request is sent. [allow], [dns] and [socketFactory] are the
 * public-https rule in production; tests pass looser ones because MockWebServer is plain http on localhost.
 */
fun newLinkPreviewClient(
    allow: (HttpUrl) -> Boolean = ::isPublicHttpsUrl,
    dns: Dns = PublicOnlyDns(),
    socketFactory: SocketFactory = PublicOnlySocketFactory(),
): OkHttpClient =
    OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .dns(dns)
        .socketFactory(socketFactory)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        // One User-Agent for the page and for Coil's thumbnail requests, which share this client.
        .addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(
                if (request.header("User-Agent") == null) request.newBuilder().header("User-Agent", PREVIEW_USER_AGENT).build() else request,
            )
        }
        .addNetworkInterceptor { chain ->
            if (!allow(chain.request().url)) throw IOException("blocked hop: ${chain.request().url.host}")
            chain.proceed(chain.request())
        }
        .build()

class OkHttpLinkPreviewFetcher(
    private val client: OkHttpClient,
    private val allow: (HttpUrl) -> Boolean = ::isPublicHttpsUrl,
) : LinkPreviewFetcher {
    override suspend fun fetch(url: String): LinkPreview? {
        val httpUrl = url.toHttpUrlOrNull()?.takeIf(allow) ?: return null
        val request = Request.Builder().url(httpUrl)
            .header("Accept", "text/html")
            .build()
        return try {
            suspendCancellableCoroutine { cont ->
                val call = client.newCall(request)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = cont.resume(null)

                    override fun onResponse(call: Call, response: Response) {
                        val preview = try {
                            response.use { read(url, it) }
                        } catch (e: Exception) {
                            null
                        }
                        cont.resume(preview)
                    }
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun read(requested: String, response: Response): LinkPreview? {
        if (!response.isSuccessful || !allow(response.request.url)) return null
        val body = response.body ?: return null
        val type = body.contentType()
        if (type == null || !type.type.equals("text", true) || !type.subtype.equals("html", true)) return null
        val buffer = Buffer()
        val source = body.source()
        while (buffer.size < MAX_PREVIEW_BYTES && source.read(buffer, MAX_PREVIEW_BYTES - buffer.size) != -1L) Unit
        val bytes = buffer.readByteArray()
        val html = String(bytes, type.charset() ?: sniffCharset(bytes) ?: Charsets.UTF_8)
        return parseLinkPreview(html, response.request.url.toString()).copy(url = requested)
    }

    private fun sniffCharset(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val name = Regex("<meta[^>]+charset\\s*=\\s*[\"']?([-\\w]+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
        return name?.let { runCatching { Charset.forName(it) }.getOrNull() }
    }
}
