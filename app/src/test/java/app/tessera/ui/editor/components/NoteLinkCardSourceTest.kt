package app.tessera.ui.editor.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import app.tessera.domain.model.LinkPreview
import app.tessera.test.fakes.FakeLinkPreviewRepository
import app.tessera.ui.editor.engine.LinkCardContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The host's [NoteLinkCardSource] (link spec §4.5): up to two updates, none after a cancel, the memory, the thumbnail as a `DENSITY_NONE` drawable. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteLinkCardSourceTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val url = "https://x.io/p"
    private val repo = FakeLinkPreviewRepository(mapOf(url to LinkPreview(url, "A page", "X", "https://x.io/i.png")))
    private val thumbRequests = mutableListOf<String>()
    private var thumb: Bitmap? = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    private val source = NoteLinkCardSource(repo, scope) { thumbRequests += it; thumb }
    private val updates = mutableListOf<LinkCardContent>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun metadataFirstThenThePicture() {
        source.load(url) { updates += it }
        scope.runCurrent()
        assertEquals(listOf("A page" to null), updates.take(1).map { it.title to it.thumbnail })
        assertEquals(2, updates.size)
        val picture = updates[1].thumbnail as BitmapDrawable
        assertEquals("the pixels are the same on every density", Bitmap.DENSITY_NONE, picture.bitmap.density)
        assertEquals(listOf("https://x.io/i.png"), thumbRequests)
        assertEquals(updates[1], source.peek(url))
    }

    @Test fun nothingComesBeforeThePageAndACancelKeepsItSo() {
        repo.gate = CompletableDeferred()
        val cancel = source.load(url) { updates += it }
        scope.runCurrent()
        assertTrue(updates.isEmpty())
        cancel()
        repo.gate!!.complete(Unit)
        scope.runCurrent()
        assertTrue(updates.isEmpty())
        assertNull(source.peek(url))
    }

    @Test fun aCancelBetweenTheMetadataAndThePictureStopsTheSecondUpdate() {
        var cancel: () -> Unit = {}
        cancel = source.load(url) { updates += it; cancel() }
        scope.runCurrent()
        assertEquals(1, updates.size)
    }

    @Test fun aPageWithoutAPictureIsOneUpdateAndRemembered() {
        repo.previews[url] = LinkPreview(url, "T", null, null)
        source.load(url) { updates += it }
        scope.runCurrent()
        assertEquals(1, updates.size)
        assertEquals(LinkCardContent("T", null, null), source.peek(url))
        assertTrue(thumbRequests.isEmpty())
    }

    @Test fun aPictureThatCannotBeHadLeavesTheMetadata() {
        thumb = null
        source.load(url) { updates += it }
        scope.runCurrent()
        assertEquals(1, updates.size)
        assertNotNull(source.peek(url))
        assertNull(source.peek(url)!!.thumbnail)
    }

    @Test fun noDataIsNoUpdateAndNotRemembered() {
        repo.previews.remove(url)
        source.load(url) { updates += it }
        scope.runCurrent()
        assertTrue(updates.isEmpty())
        assertNull(source.peek(url))
    }

    @Test fun aFailingPictureDoesNotLoseThePage() {
        val failing = NoteLinkCardSource(repo, scope) { error("decode") }
        failing.load(url) { updates += it }
        scope.runCurrent()
        assertEquals(1, updates.size)
    }

    @Test fun aPictureOnTheLocalNetworkIsNeverAskedFor() {
        for (bad in listOf("https://192.168.1.1/x.png", "https://10.0.0.5/x.png", "https://127.0.0.1/x.png", "https://[::1]/x.png", "https://localhost/x.png", "https://printer.local/x.png", "http://x.io/i.png", "file:///etc/passwd", "not a url")) {
            thumbRequests.clear()
            updates.clear()
            repo.previews[url] = LinkPreview(url, "A page", "X", bad)
            val s = NoteLinkCardSource(repo, scope) { thumbRequests += it; thumb }
            s.load(url) { updates += it }
            scope.runCurrent()
            assertTrue("<$bad> was asked for", thumbRequests.isEmpty())
            assertEquals("<$bad>: the card keeps the metadata", listOf(LinkCardContent("A page", "X", null)), updates)
            assertEquals(LinkCardContent("A page", "X", null), s.peek(url))
        }
    }

    @Test fun aPublicPictureIsAskedFor() {
        for (good in listOf("https://x.io/i.png", "https://cdn.example.com/a/b.jpg?w=64", "https://8.8.8.8/x.png")) assertTrue(good, isPublicImageUrl(good))
    }

    @Test fun theMemoryIsBoundedByBytesNotByCount() {
        val big = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888) // 256 KB
        val small = NoteLinkCardSource(repo, scope, maxCacheBytes = 600_000) { big }
        val urls = (0 until 5).map { "https://x.io/p$it" }
        for (u in urls) repo.previews[u] = LinkPreview(u, "T", "X", "https://x.io/i.png")
        for (u in urls) { small.load(u) { }; scope.runCurrent() }
        val kept = urls.count { small.peek(it) != null }
        assertTrue("at most two 256 KB pictures fit in 600 KB, kept $kept", kept in 1..2)
        assertNotNull("the newest is kept", small.peek(urls.last()))
        assertNull("the oldest went", small.peek(urls.first()))
        // many cards without a picture are cheap: all stay
        val plain = NoteLinkCardSource(repo, scope, maxCacheBytes = 600_000) { null }
        for (i in 0 until 200) { val u = "https://y.io/$i"; repo.previews[u] = LinkPreview(u, "T", null, null); plain.load(u) { }; scope.runCurrent() }
        assertNotNull(plain.peek("https://y.io/0"))
    }

    @Test fun theRequestForAPictureIsBoundedAndNeverEnlarges() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val r = thumbnailRequest(context, "https://x.io/i.png", 168)
        assertEquals(coil.size.Scale.FIT, r.scale)
        assertEquals(coil.size.Precision.INEXACT, r.precision)
        val size = kotlinx.coroutines.runBlocking { r.sizeResolver.size() }
        assertEquals(coil.size.Size(336, 336), size)
        assertEquals(false, r.allowHardware)
    }

    @Test fun aPictureLargerThanTheRequestIsDroppedAndTheCardKeepsItsMetadata() {
        val px = 288 // a density above 4: 2·px = 576, a square of that size is 1.3 MB and must pass
        fun run(w: Int, h: Int): List<LinkCardContent> {
            val got = mutableListOf<LinkCardContent>()
            NoteLinkCardSource(repo, scope, thumbnailPx = px) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.load(url) { got += it }
            scope.runCurrent()
            return got
        }
        assertEquals("a square of 2·px passes", 2, run(2 * px, 2 * px).size)
        assertEquals("a smaller picture passes", 2, run(100, 40).size)
        for ((w, h) in listOf(2 * px + 1 to 10, 10 to 2 * px + 1, 20000 to 20, 600 to 600 + 1)) {
            val got = run(w, h)
            assertEquals("${w}x$h: the metadata only", 1, got.size)
            assertNull("${w}x$h", got.single().thumbnail)
        }
    }
}
