package app.tessera.ui.editor.cover

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.Choreographer
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.data.local.dao.NoteDao
import app.tessera.data.local.dao.TagDao
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.TagEntity
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.NoteCover
import app.tessera.ui.editor.components.CoverAttributionGap
import app.tessera.ui.editor.components.CoverAttributionPillTag
import app.tessera.ui.editor.components.CoverHeight
import app.tessera.ui.editor.components.CoverTextGap
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.screen.OpenMonitor
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.notes.UiNode
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking

internal const val QaTag = "NoteCoverQa"
internal const val QaDir = "/data/local/tmp/note-cover-qa"
internal const val CoverLayerTestTag = "note-cover-layer"
internal const val AttributionTestTag = "note-cover-attribution"

internal data class QaPhoto(val id: String, val image: String, val thumb: String, val color: String, val author: String) {
    fun cover() = NoteCover(id, image, color, author, QaPhotos.AuthorUrl)
    fun photo() = CoverPhoto(id, thumb, image, color, author, QaPhotos.AuthorUrl, "https://api.unsplash.com/photos/$id/download")
}

internal object QaPhotos {
    const val AuthorUrl = "https://unsplash.com/@qa_author"
    const val AuthorLink = "$AuthorUrl?utm_source=tessera&utm_medium=referral"
    private const val Mountains = "photo-1506905925346-21bda4d32df4"
    private const val Lake = "photo-1501785888041-af3ef285b470"
    private const val Forest = "photo-1470071459604-3b5ec3a7fe05"

    private fun url(id: String, width: Int, solid: String?) =
        "https://images.unsplash.com/$id?ixlib=rb-4.0.3&q=80&w=$width" + (solid?.let { "&blend=$it&bm=normal&balph=100" } ?: "")

    private fun photo(id: String, key: String, solid: String?, color: String, author: String) =
        QaPhoto(key, url(id, 1080, solid), url(id, 400, solid), color, author)

    val red = photo(Mountains, "qa-red", "ff0000", "#1E40FF", "Red Solid")
    val green = photo(Lake, "qa-green", "00c000", "#FF00FF", "Green Solid")
    val mountains = photo(Mountains, Mountains, null, "#67677A", "Mountains Author")
    val lake = photo(Lake, Lake, null, "#6D9189", "Lake Author")
    val forest = photo(Forest, Forest, null, "#3D6B8C", "Forest Author")

    val RedRgb = Rgb(254f, 0f, 0f)
    val GreenRgb = Rgb(1f, 192f, 0f)
}

internal val LongBody = (1..80).joinToString("\n") { "Line $it of a long note that runs under the cover" }

internal fun seedNote(
    noteDao: NoteDao,
    tagDao: TagDao,
    id: String,
    body: String,
    cover: NoteCover?,
    at: Long,
    tags: List<String> = emptyList(),
) = runBlocking {
    noteDao.upsert(
        NoteEntity(
            id = id, title = "", content = body, isPinned = false, createdAt = at, updatedAt = at, deletedAt = null,
            syncedAt = at, ownerId = null,
            coverPhotoId = cover?.photoId, coverImageUrl = cover?.imageUrl, coverColor = cover?.color,
            coverAuthorName = cover?.authorName, coverAuthorUrl = cover?.authorUrl,
        ),
    )
    if (tags.isNotEmpty()) {
        tagDao.insertTags(tags.map { TagEntity(id = "tag-$it", name = it) })
        tagDao.linkTagsToNote(tagDao.findByNames(tags).map { NoteTagCrossRef(noteId = id, tagId = it.id) })
    }
}

internal data class Rgb(val r: Float, val g: Float, val b: Float) {
    operator fun minus(o: Rgb) = Rgb(r - o.r, g - o.g, b - o.b)
    fun dot(o: Rgb) = r * o.r + g * o.g + b * o.b
    fun norm() = sqrt(dot(this))
    fun lerp(to: Rgb, t: Float) = Rgb(r + (to.r - r) * t, g + (to.g - g) * t, b + (to.b - b) * t)
    fun maxDiff(o: Rgb) = maxOf(abs(r - o.r), abs(g - o.g), abs(b - o.b))
    fun share(bg: Rgb, photo: Rgb): Float = (this - bg).dot(photo - bg) / (photo - bg).dot(photo - bg)
    override fun toString() = "#%02X%02X%02X".format(r.roundToInt(), g.roundToInt(), b.roundToInt())

    companion object {
        fun of(argb: Int) = Rgb(((argb shr 16) and 0xFF).toFloat(), ((argb shr 8) and 0xFF).toFloat(), (argb and 0xFF).toFloat())
        fun hex(s: String) = of(android.graphics.Color.parseColor(s))
    }
}

internal fun Bitmap.rgb(x: Int, y: Int, half: Int = 1): Rgb {
    var r = 0f
    var g = 0f
    var b = 0f
    var n = 0
    for (yy in (y - half).coerceAtLeast(0)..(y + half).coerceAtMost(height - 1)) {
        for (xx in (x - half).coerceAtLeast(0)..(x + half).coerceAtMost(width - 1)) {
            val p = Rgb.of(getPixel(xx, yy))
            r += p.r
            g += p.g
            b += p.b
            n++
        }
    }
    return Rgb(r / n, g / n, b / n)
}

internal fun Bitmap.rowRgb(x: Int, y: Int, width: Int): Rgb {
    val px = (x until (x + width).coerceAtMost(this.width)).map { Rgb.of(getPixel(it, y)) }
    return Rgb(px.map { it.r }.average().toFloat(), px.map { it.g }.average().toFloat(), px.map { it.b }.average().toFloat())
}

internal fun scrimAlpha(fraction: Float): Float = when {
    fraction <= 0f -> 0.80f
    fraction <= 0.5f -> 0.80f + (0.55f - 0.80f) * (fraction / 0.5f)
    fraction <= 1f -> 0.55f * (1f - (fraction - 0.5f) / 0.5f)
    else -> 0f
}

internal fun dissolveAlpha(fraction: Float): Float {
    val stops = listOf(0f to 1f, 0.5f to 1f, 0.65f to 0.85f, 0.8f to 0.45f, 0.92f to 0.12f, 1f to 0f)
    if (fraction <= 0f) return 1f
    if (fraction >= 1f) return 0f
    val i = stops.indexOfFirst { it.first >= fraction }
    val (f0, a0) = stops[i - 1]
    val (f1, a1) = stops[i]
    return a0 + (a1 - a0) * (fraction - f0) / (f1 - f0)
}

internal fun saveQaPng(ctx: Context, name: String, b: Bitmap) {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "$name.png")
        put(MediaStore.Downloads.MIME_TYPE, "image/png")
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/note-cover-qa")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
    ctx.contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

internal class CoverScreen(val d: AppearanceDevice) {
    private val pixels = HandlerThread("cover-qa-pixels").apply { start() }
    private val handler = Handler(pixels.looper)

    init {
        d.shell("mkdir -p $QaDir")
    }

    fun s(id: Int, vararg args: Any): String = d.ctx.getString(id, *args)
    fun dp(v: Float) = d.dp(v)
    fun toDp(px: Number) = px.toFloat() / d.density
    fun log(msg: String) = Log.i(QaTag, msg)

    fun editor(): TesseraEditText? = d.ui {
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
            ?.window?.decorView?.let { find(it) }?.takeIf { it.isAttachedToWindow && it.layout != null }
    }

    private fun find(v: View): TesseraEditText? {
        if (v is TesseraEditText) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }

    fun card(id: String): UiNode = d.await("the card of $id", 20_000) { d.card(id)?.takeIf { d.onScreen(it) } }

    fun open(id: String): TesseraEditText {
        val c = card(id)
        d.settle(500)
        d.tap(c)
        val e = d.await("the editor of $id", 15_000) { editor() }
        d.settle(1_500)
        return e
    }

    fun backToList() {
        d.tap(d.await("the editor's back") { d.byTag(UiTestTags.EditorBack).firstOrNull() })
        d.await("the notes list", 15_000) { if (editor() == null) d.byTag(UiTestTags.NotesListRoot).firstOrNull() else null }
        d.settle(800)
    }

    fun recreate(id: String): TesseraEditText {
        val before = d.activity() ?: error("no activity")
        d.ui { before.recreate() }
        d.await("a new activity", 15_000) { d.activity()?.takeIf { it !== before } }
        d.settle(2_000)
        return editor() ?: open(id)
    }

    fun openMenu(): Set<String> {
        d.tap(d.await("the ⋯ button") { d.byTag(UiTestTags.EditorOverflow).firstOrNull() })
        d.await("the ⋯ menu") { d.texts(s(R.string.editor_delete)).firstOrNull() ?: d.texts(s(R.string.editor_leave)).firstOrNull() }
        d.settle(500)
        return d.nodes().filter { d.onScreen(it) }.map { it.text }.toSet()
    }

    fun pick(label: Int) {
        openMenu()
        d.tap(d.await("the menu item ${s(label)}") { d.texts(s(label)).firstOrNull() })
    }

    fun coverItems(): Set<String> {
        val shown = openMenu()
        d.back()
        d.settle(500)
        return listOf(R.string.editor_cover_add, R.string.editor_cover_change, R.string.editor_cover_remove).map(::s).filter { it in shown }.toSet()
    }

    fun sheetTitle(): UiNode? = d.texts(s(R.string.cover_picker_title)).firstOrNull()
    fun tile(p: QaPhoto): UiNode? = d.descs(s(R.string.cover_photo_description, p.author)).firstOrNull { d.onScreen(it) }
    fun awaitTile(p: QaPhoto): UiNode = d.await("the tile of ${p.author}", 15_000) { tile(p) }
    fun tiles(): List<UiNode> = d.nodes().filter { it.desc.startsWith(s(R.string.cover_photo_description, "")) }

    fun openSheet(add: Boolean) {
        pick(if (add) R.string.editor_cover_add else R.string.editor_cover_change)
        d.await("the cover sheet") { sheetTitle() }
        d.settle(900)
    }

    fun closeSheet() {
        repeat(3) {
            if (sheetTitle() == null) return
            d.back()
            d.settle(900)
        }
        check(sheetTitle() == null) { "the sheet did not close" }
    }

    fun searchField(): UiNode = d.await("the search field") { d.nodes().firstOrNull { it.editable } }

    fun chip(label: String): UiNode? {
        val all = d.nodes()
        val labels = all.filter { it.text == label && d.onScreen(it) }
        return all.filter { n -> n.selected != null && labels.any { n.bounds.contains(it.bounds) } }.minByOrNull { it.bounds.width() * it.bounds.height() }
    }

    fun attributionTexts(): List<UiNode> = d.nodes().filter { CoverAttributionPillTag in it.tags && it.text.isNotEmpty() }

    fun attributionPart(text: String): UiNode? = attributionTexts().firstOrNull { it.text == text }

    fun attributionLabel(author: String): Rect? {
        val parts = attributionTexts()
        if (parts.none { it.text == author }) return null
        return Rect(parts.first().bounds).apply { parts.forEach { union(it.bounds) } }
    }

    fun window(rect: Rect? = null, win: Window? = null): Bitmap {
        val w = win ?: (d.activity() ?: error("no activity")).window
        val r = rect ?: d.ui { Rect(0, 0, w.decorView.width, w.decorView.height) }
        val b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        val done = CountDownLatch(1)
        var result = -1
        PixelCopy.request(w, r, b, { result = it; done.countDown() }, handler)
        check(done.await(5, TimeUnit.SECONDS)) { "PixelCopy timed out" }
        check(result == PixelCopy.SUCCESS) { "PixelCopy failed: $result" }
        return b
    }

    fun windowSize(): Pair<Int, Int> {
        val w = (d.activity() ?: error("no activity")).window
        return d.ui { w.decorView.width to w.decorView.height }
    }

    fun statusBar(): Int = d.statusBarBottom()
    fun scrimBottom(classic: Boolean): Int = statusBar() + dp(if (classic) 64f else 56f) + dp(24f)
    fun marginX(): Int = dp(1f)
    fun pureY(classic: Boolean): Int = (scrimBottom(classic) + dp(150f)) / 2
    fun bgY(): Int = windowSize().second - dp(140f)

    fun pixel(x: Int, y: Int): Rgb = window(Rect(x - 2, y - 2, x + 3, y + 3)).rgb(2, 2, 2)

    fun awaitPixel(what: String, x: Int, y: Int, want: Rgb, tol: Float = 14f, ms: Long = 30_000): Rgb {
        val until = SystemClock.uptimeMillis() + ms
        var last: Rgb? = null
        while (SystemClock.uptimeMillis() < until) {
            last = pixel(x, y)
            if (last.maxDiff(want) <= tol) return last
            Thread.sleep(200)
        }
        error("$what: the pixel ($x, $y) is $last, not $want")
    }

    fun awaitCover(want: Rgb, classic: Boolean = false): Rgb = awaitPixel("the cover", marginX(), pureY(classic), want)

    fun coverBottom(): Int = dp(CoverHeight.value)
    fun firstLineSpec(): Int = coverBottom() + dp(CoverTextGap.value)
    fun pillBottomSpec(): Int = coverBottom() - dp(CoverAttributionGap.value)

    fun editorTop(e: TesseraEditText): Int = d.ui { IntArray(2).also { e.getLocationOnScreen(it) }[1] }

    fun lineTop(e: TesseraEditText, line: Int): Int = d.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        loc[1] + e.totalPaddingTop - e.scrollY + e.layout.getLineTop(line)
    }

    fun backdrop(w: Bitmap, text: Rect, tol: Float = 24f): Rect {
        val x0 = marginX()
        fun backed(x: Int, y: Int) = w.rgb(x, y, 0).maxDiff(w.rgb(x0, y, 0)) > tol
        val cy = text.centerY()
        val cx = text.centerX()
        val right = (text.right until w.width).firstOrNull { !backed(it, cy) } ?: w.width
        val left = (text.left downTo x0 + 1).firstOrNull { !backed(it, cy) }?.plus(1) ?: x0
        val bottom = (text.bottom - 1 until w.height).firstOrNull { !backed(cx, it) } ?: w.height
        val top = (text.top downTo 0).firstOrNull { !backed(cx, it) }?.plus(1) ?: 0
        return Rect(left, top, right, bottom)
    }

    fun pillBackdrop(w: Bitmap, label: Rect): Pair<Rect, Float> {
        val cy = label.centerY()
        val contrast = w.rgb(label.left - dp(4f), cy, 0).maxDiff(w.rgb(marginX(), cy, 0))
        return backdrop(w, label, minOf(24f, contrast / 2)) to contrast
    }

    fun textRight(e: TesseraEditText): Int = d.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        loc[0] + e.width - e.totalPaddingRight
    }

    fun charCenter(e: TesseraEditText, offset: Int): Pair<Int, Int> = d.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(offset)
        val x = e.totalPaddingLeft - e.scrollX + (l.getPrimaryHorizontal(offset) + l.getPrimaryHorizontal((offset + 1).coerceAtMost(e.length()))) / 2f
        val y = e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        (loc[0] + x).roundToInt() to (loc[1] + y).roundToInt()
    }

    fun caretRect(e: TesseraEditText): Rect? {
        val probe = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.getLineForOffset(e.selectionStart)
            val x = loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(e.selectionStart)
            val top = loc[1] + e.totalPaddingTop - e.scrollY + l.getLineTop(line)
            val bottom = loc[1] + e.totalPaddingTop - e.scrollY + l.getLineBottom(line)
            Rect(x.roundToInt() - dp(8f), top - dp(14f), x.roundToInt() + dp(8f), bottom + dp(14f))
        }
        val win = (d.activity() ?: error("no activity")).window
        val shots = (0 until 12).map { window(probe, win).also { Thread.sleep(110) } }
        var box: Rect? = null
        for (i in 1 until shots.size) {
            for (y in 0 until probe.height()) {
                for (x in 0 until probe.width()) {
                    if (Rgb.of(shots[0].getPixel(x, y)).maxDiff(Rgb.of(shots[i].getPixel(x, y))) > 40f) {
                        box = (box ?: Rect(x, y, x + 1, y + 1)).apply { union(x, y) }
                    }
                }
            }
        }
        return box?.apply { offset(probe.left, probe.top) }
    }

    fun <T> watchingOpens(block: (OpenMonitor) -> T): T {
        val m = OpenMonitor()
        d.instrumentation.addMonitor(m)
        try {
            return block(m)
        } finally {
            d.instrumentation.removeMonitor(m)
        }
    }

    fun shoot(name: String) {
        d.shell("screencap -p $QaDir/$name.png")
        log("shot $name")
    }
}

internal class FrameProbe(private val d: AppearanceDevice, private val e: TesseraEditText) {
    data class Frame(val nanos: Long, val scrollY: Int, val top: Int)

    val frames = CopyOnWriteArrayList<Frame>()

    @Volatile private var on = false

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!on) return
            frames += Frame(System.nanoTime(), e.scrollY, e.totalPaddingTop)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start(): FrameProbe {
        on = true
        d.ui { Choreographer.getInstance().postFrameCallback(callback) }
        return this
    }

    fun stop(): List<Frame> {
        on = false
        d.settle(100)
        return frames.toList()
    }

    companion object {
        fun longestGapMs(frames: List<Frame>): Long = frames.zipWithNext { a, b -> (b.nanos - a.nanos) / 1_000_000 }.maxOrNull() ?: 0
    }
}

internal class PixelSampler<T>(private val s: CoverScreen, private val rect: Rect, private val measure: (Bitmap) -> T) {
    data class Sample<T>(val nanos: Long, val value: T)

    val samples = CopyOnWriteArrayList<Sample<T>>()

    @Volatile private var on = true

    private val win = (s.d.activity() ?: error("no activity")).window

    private val thread = Thread {
        while (on) {
            runCatching { s.window(rect, win) }.onSuccess { samples += Sample(System.nanoTime(), measure(it)) }
        }
    }.apply { start() }

    fun stop(): List<Sample<T>> {
        on = false
        thread.join(5_000)
        return samples.toList()
    }
}

internal class Recording(private val d: AppearanceDevice, name: String) : AutoCloseable {
    private val path = "$QaDir/$name.mp4"
    private val thread: Thread

    init {
        val w = (d.activity() ?: error("no activity")).window
        val (width, height) = d.ui { w.decorView.width to w.decorView.height }
        val size = "${(width / 2) and 0x7FFFFFFE}x${(height / 2) and 0x7FFFFFFE}"
        thread = Thread { d.shell("screenrecord --bit-rate 12000000 --size $size --time-limit 120 $path") }.apply { start() }
        Thread.sleep(1_500)
    }

    override fun close() {
        Thread.sleep(800)
        d.shell("pkill -INT screenrecord")
        thread.join(15_000)
        Log.i(QaTag, "recorded $path")
    }
}
