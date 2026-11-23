package app.tessera.ui.editor.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import app.tessera.core.di.LinkPreviewHttp
import app.tessera.data.remote.isPublicHttpsUrl
import app.tessera.domain.repository.LinkPreviewRepository
import app.tessera.ui.editor.engine.LinkCardContent
import app.tessera.ui.editor.engine.LinkCardSource
import coil.ImageLoader
import coil.disk.DiskCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds a [NoteLinkCardSource] bound to a coroutine scope (the owning ViewModel's); the thumbnails come through Coil.
 *
 * The address of a picture (`og:image`) is someone else's input, as the address of the page is, so the cards have a Coil `ImageLoader` of their own
 * (one for the app, the factory is a singleton) that goes out through the client of the page fetches: https on every hop, no local network, no cookies.
 * Its disk cache is a directory of its own (`cacheDir/link_thumbs`): what untrusted pages sent does not mix with the pictures of the app's own loader,
 * has its own size limit and can be wiped alone.
 */
@Singleton
class NoteLinkCardSourceFactory @Inject constructor(
    private val repository: LinkPreviewRepository,
    @ApplicationContext private val context: Context,
    @LinkPreviewHttp private val client: OkHttpClient,
) {
    private val loader by lazy {
        ImageLoader.Builder(context)
            .okHttpClient(client)
            .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("link_thumbs")).maxSizeBytes(THUMBS_CACHE_BYTES).build() }
            .build()
    }

    fun create(scope: CoroutineScope): NoteLinkCardSource {
        val px = (THUMBNAIL_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        return NoteLinkCardSource(repository, scope, thumbnailPx = px) { url ->
            val result = loader.execute(thumbnailRequest(context, url, px))
            (result as? SuccessResult)?.drawable?.toBitmap()
        }
    }

    private companion object {
        const val THUMBNAIL_DP = 64
        const val THUMBS_CACHE_BYTES = 32L * 1024 * 1024
    }
}

/**
 * [LinkCardSource] over [LinkPreviewRepository] (link spec §4.5). A load asks the repository (it never throws and caches in Room), delivers the
 * metadata at once and the thumbnail ([thumbnail]: the picture of the address, `null` when it cannot be had) when it comes: up to two updates on the
 * main thread, none after a cancel. What a load found is kept in memory (up to a few MB of pictures) for [peek]. The picture is a
 * `BitmapDrawable` of a `DENSITY_NONE` bitmap, so its pixel size is the same on every screen density.
 */
class NoteLinkCardSource(
    private val repository: LinkPreviewRepository,
    private val scope: CoroutineScope,
    /** May the picture at this address be asked for at all (https, not the local network); the loader's client checks every hop again. */
    private val allowImage: (String) -> Boolean = ::isPublicImageUrl,
    maxCacheBytes: Int = CACHE_BYTES,
    /** The size of the square the picture is drawn in; the request decodes at most `2·thumbnailPx` a side ([thumbnailRequest]). */
    private val thumbnailPx: Int = 168,
    private val thumbnail: suspend (String) -> Bitmap?,
) : LinkCardSource {
    // by bytes: a picture of a card is up to ~0.5 MB when its page sent a big one (the 64dp square is drawn from the middle of it)
    private val cache = object : LruCache<String, LinkCardContent>(maxCacheBytes) {
        override fun sizeOf(key: String, value: LinkCardContent): Int =
            ENTRY_OVERHEAD + ((value.thumbnail as? BitmapDrawable)?.bitmap?.allocationByteCount ?: 0)
    }

    override fun peek(url: String): LinkCardContent? = cache.get(url)

    override fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit {
        var cancelled = false
        val job = scope.launch(Dispatchers.Main) {
            val preview = repository.get(url) ?: return@launch
            val meta = LinkCardContent(preview.title, preview.siteName, null)
            val imageUrl = preview.imageUrl
            if (imageUrl == null) cache.put(url, meta)
            if (!cancelled) onUpdate(meta)
            if (imageUrl == null) return@launch
            val bitmap = (if (!allowImage(imageUrl)) null else try { thumbnail(imageUrl) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null })
                ?.takeIf { it.width <= 2 * thumbnailPx && it.height <= 2 * thumbnailPx } // a last guard: what the request gives; not by bytes (they grow with the density)
            val full = if (bitmap == null) meta else meta.copy(thumbnail = BitmapDrawable(null, bitmap.apply { density = Bitmap.DENSITY_NONE }))
            cache.put(url, full)
            if (bitmap != null && !cancelled) onUpdate(full)
        }
        return { cancelled = true; job.cancel() }
    }

    private companion object {
        const val CACHE_BYTES = 4 * 1024 * 1024
        const val ENTRY_OVERHEAD = 256 // the strings and the objects of an entry without a picture
    }
}

/**
 * The request for the picture of a card (a page's `og:image`, someone else's input). The decode is bounded on both sides and never enlarges: at most
 * `2·px` square (the centre crop to the 64dp square is done by the card's `drawCard`), so a 20000×20 picture cannot become a 100 MB bitmap. Without
 * `Precision.INEXACT` Coil 2 scales to the exact size asked for, up as well as down.
 */
internal fun thumbnailRequest(context: Context, url: String, px: Int): ImageRequest =
    ImageRequest.Builder(context).data(url).size(2 * px, 2 * px).scale(Scale.FIT).precision(Precision.INEXACT).allowHardware(false).build()

/** The rule for the picture of a card: the one for the page (https, not `localhost`, `*.local`, nor an IP literal of the local network). */
internal fun isPublicImageUrl(url: String): Boolean = url.toHttpUrlOrNull()?.let(::isPublicHttpsUrl) == true
