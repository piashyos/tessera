package app.tessera.data.repository

import app.tessera.data.remote.parseCoverPhotos
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.repository.CoverPhotoRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

class CoverPhotoRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val accessKey: String,
) : CoverPhotoRepository {
    override suspend fun search(query: String): CoverPhotosResult {
        if (accessKey.isBlank()) return CoverPhotosResult.NotConfigured
        val url =
            baseUrl.toHttpUrl().newBuilder()
                .addPathSegments("search/photos")
                .addQueryParameter("query", query)
                .addQueryParameter("orientation", "landscape")
                .addQueryParameter("per_page", PER_PAGE)
                .addQueryParameter("content_filter", "high")
                .build()
        return try {
            execute(url) { response -> toResult(response) } ?: CoverPhotosResult.Failed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CoverPhotosResult.Failed
        }
    }

    override suspend fun trackDownload(photo: CoverPhoto) {
        if (accessKey.isBlank()) return
        val base = baseUrl.toHttpUrlOrNull() ?: return
        val target = photo.downloadLocation.toHttpUrlOrNull() ?: return
        if (!sameOrigin(base, target)) return
        try {
            execute(target) { }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Unit
        }
    }

    private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun toResult(response: Response): CoverPhotosResult =
        when {
            response.isSuccessful ->
                response.body?.string()?.let(::parseCoverPhotos)?.let { CoverPhotosResult.Photos(it) }
                    ?: CoverPhotosResult.Failed
            response.code == 401 -> CoverPhotosResult.NotConfigured
            response.code == 429 -> CoverPhotosResult.RateLimited
            response.code == 403 && response.header("X-Ratelimit-Remaining") == "0" -> CoverPhotosResult.RateLimited
            else -> CoverPhotosResult.Failed
        }

    private suspend fun <T : Any> execute(url: HttpUrl, read: (Response) -> T): T? {
        val request =
            Request.Builder().url(url)
                .header("Authorization", "Client-ID $accessKey")
                .header("Accept-Version", "v1")
                .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resume(null)

                override fun onResponse(call: Call, response: Response) {
                    val value =
                        try {
                            response.use(read)
                        } catch (e: Exception) {
                            null
                        }
                    cont.resume(value)
                }
            })
        }
    }

    private companion object {
        const val PER_PAGE = "30"
    }
}
