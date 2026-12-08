package app.tessera.ui.editor.cover

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Rect
import app.tessera.R
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

private const val SlowScale = 10
private const val SlowWaitMs = 12_000L

@HiltAndroidTest
class NoteCoverMotionTest : AppearanceAppTest() {
    private lateinit var s: CoverScreen
    private val problems = mutableListOf<String>()

    @Before
    fun setUpCover() {
        FakeCovers.reset()
        runBlocking { prefs.setClassicMaterial(false) }
        s = CoverScreen(d)
    }

    @After
    fun tearDownCover() {
        slowMotion(false)
        runBlocking { prefs.setClassicMaterial(false) }
        FakeCovers.reset()
    }

    private fun slowMotion(on: Boolean) {
        d.shell("settings put global animator_duration_scale ${if (on) SlowScale else 1}")
        Thread.sleep(500)
        s.log("animator_duration_scale ${d.shell("settings get global animator_duration_scale").trim()}, ValueAnimator ${ValueAnimator.getDurationScale()}")
    }

    private fun expect(ok: Boolean, what: () -> String) {
        val line = what()
        s.log((if (ok) "ok: " else "BROKEN: ") + line)
        if (!ok) problems += line
    }

    private fun verdict() = assertEquals("broken promises", emptyList<String>(), problems)

    private data class OpenFrame(val inkTop: Int?, val inkDarkest: Float, val cover: Rgb)

    private fun isInk(p: Rgb) = p.r < 120f && p.g < 120f && p.b < 120f

    private fun openFrame(b: Bitmap, fromX: Int, fromY: Int, coverX: Int, coverY: Int): OpenFrame {
        var top: Int? = null
        var darkest = 255f
        for (y in fromY until b.height) {
            var n = 0
            for (x in fromX until b.width) {
                val p = Rgb.of(b.getPixel(x, y))
                if (isInk(p)) {
                    n++
                    darkest = minOf(darkest, (p.r + p.g + p.b) / 3f)
                }
            }
            if (n >= 2 && top == null) top = y
        }
        return OpenFrame(top, darkest, b.rgb(coverX, coverY, 1))
    }

    @Test
    fun aNoteWithACoverOpensWithTheCoverAndTheTextAlreadyInPlace() {
        seedNote(noteDao, tagDao, "mo-open", "Opening a note with a cover\n$LongBody", QaPhotos.red.cover(), 1_000)
        d.launch()
        s.open("mo-open")
        s.awaitCover(QaPhotos.RedRgb)
        val bg = s.pixel(s.marginX(), s.bgY())
        s.backToList()
        val card = s.card("mo-open")
        val strip = Rect(0, s.scrimBottom(false), s.dp(180f), s.firstLineSpec() + s.dp(40f))
        val coverY = s.pureY(false) - strip.top
        var tapped = 0L
        val frames = Recording(d, "m1-open-with-cover").use {
            val sampler = PixelSampler(s, strip) { b -> openFrame(b, s.dp(52f), 0, s.marginX(), coverY) }
            tapped = System.nanoTime()
            d.tap(card, 3_000)
            sampler.stop()
        }
        val afterTransition = tapped + 900_000_000L
        val withInk = frames.filter { it.value.inkTop != null && it.nanos >= afterTransition }
        expect(withInk.isNotEmpty()) { "${frames.size} frames sampled, text seen in ${withInk.size}" }
        if (withInk.isNotEmpty()) {
            val final = withInk.last().value
            val finalTop = final.inkTop!!
            val jumps = withInk.filter { kotlin.math.abs(it.value.inkTop!! - finalTop) > s.dp(2f) }
            expect(jumps.isEmpty()) {
                "the first line's ink stays at ${s.toDp(finalTop + strip.top)} dp in every frame with text: off in ${jumps.size} of ${withInk.size} " +
                    jumps.take(5).map { s.toDp(it.value.inkTop!! + strip.top) }
            }
            val full = withInk.first { it.value.inkDarkest <= final.inkDarkest + 12f }
            val share = full.value.cover.share(bg, QaPhotos.RedRgb)
            expect(share >= 0.93f) { "when the text is first fully drawn the cover is fully there: share $share (${full.value.cover})" }
            val fadingAfterText = withInk.filter { it.nanos >= full.nanos }.map { it.value.cover.share(bg, QaPhotos.RedRgb) }.filter { it < 0.93f }
            expect(fadingAfterText.isEmpty()) { "the cover does not fade in after the text: shares $fadingAfterText" }
            s.log("open: ${frames.size} samples, ${withInk.size} with ink after the transition, ink top ${s.toDp(finalTop + strip.top)} dp")
        }
        Recording(d, "m1-recreate-with-cover").use {
            s.recreate("mo-open")
            d.settle(1_500)
        }
        s.awaitCover(QaPhotos.RedRgb)
        verdict()
    }

    private fun warm(id: String) {
        seedNote(noteDao, tagDao, id, "Warm the image cache\nSecond line", QaPhotos.red.cover(), 500)
    }

    private fun addThenRemove(classic: Boolean) {
        runBlocking { prefs.setClassicMaterial(classic) }
        val skin = if (classic) "classic" else "tessera"
        FakeCovers.answer = { CoverPhotosResult.Photos(listOf(QaPhotos.red, QaPhotos.green).map { it.photo() }) }
        warm("mo-warm-$skin")
        seedNote(noteDao, tagDao, "mo-add-$skin", "Adding a cover in $skin\n$LongBody", null, 1_000)
        d.launch()
        s.open("mo-warm-$skin")
        s.awaitCover(QaPhotos.RedRgb, classic)
        s.backToList()
        val e = s.open("mo-add-$skin")
        val x = s.marginX()
        val bg = s.pixel(x, s.bgY())
        val pure = s.pureY(classic)
        val (_, height) = s.windowSize()
        val column = Rect(0, 0, x + 3, height)
        s.openSheet(add = true)
        val tile = s.awaitTile(QaPhotos.red)
        val topBefore = d.ui { e.totalPaddingTop }
        slowMotion(true)
        val probe = FrameProbe(d, e).start()
        val added = Recording(d, "m2-add-$skin").use {
            val sampler = PixelSampler(s, column) { b -> b.rgb(x, pure, 1) }
            d.tap(tile, SlowWaitMs)
            sampler.stop()
        }
        val addFrames = probe.stop()
        slowMotion(false)
        s.awaitCover(QaPhotos.RedRgb, classic)
        val topAfter = d.ui { e.totalPaddingTop }
        val lineAfter = s.lineTop(e, 0)
        val sliding = addFrames.count { it.top in (topBefore + 1) until topAfter }
        s.log("$skin: animator duration scale ${ValueAnimator.getDurationScale()}, text inset ${s.toDp(topBefore)} → ${s.toDp(topAfter)} dp")
        val lineSpec = s.toDp(s.firstLineSpec())
        expect(abs(s.toDp(lineAfter) - lineSpec) <= 1.5f) { "$skin add: the first line's top lands at ${s.toDp(lineAfter)} dp, spec $lineSpec dp" }
        expect(sliding >= 5) {
            "$skin add: the text slides down over $sliding frames (of ${addFrames.size}, longest gap between frames ${FrameProbe.longestGapMs(addFrames)} ms)"
        }
        val addShares = added.map { it.value.share(bg, QaPhotos.RedRgb) }
        val fadingIn = addShares.count { it in 0.1f..0.9f }
        expect(fadingIn >= 2) { "$skin add: the cover fades in over $fadingIn samples: ${addShares.map { "%.2f".format(it) }}" }
        d.settle(1_000)
        val bgBefore = s.pixel(x, s.bgY())
        s.openMenu()
        val remove = d.await("Remove cover") { d.texts(s.s(R.string.editor_cover_remove)).firstOrNull() }
        slowMotion(true)
        val probe2 = FrameProbe(d, e).start()
        val removed = Recording(d, "m3-remove-$skin").use {
            val sampler = PixelSampler(s, column) { b -> b.rgb(x, pure, 1) to b.rgb(x, b.height - s.dp(140f), 1) }
            d.tap(remove, SlowWaitMs)
            sampler.stop()
        }
        val removeFrames = probe2.stop()
        slowMotion(false)
        val topEnd = d.ui { e.totalPaddingTop }
        val sliding2 = removeFrames.count { it.top in (topEnd + 1) until topAfter }
        expect(topEnd == topBefore) { "$skin remove: the text inset went ${s.toDp(topAfter)} → ${s.toDp(topEnd)} dp, before the cover ${s.toDp(topBefore)} dp" }
        expect(sliding2 >= 5) {
            "$skin remove: the text slides up over $sliding2 frames (of ${removeFrames.size}, longest gap between frames ${FrameProbe.longestGapMs(removeFrames)} ms)"
        }
        val removeShares = removed.map { it.value.first.share(bg, QaPhotos.RedRgb) }
        val fadingOut = removeShares.count { it in 0.1f..0.9f }
        expect(fadingOut >= 2) { "$skin remove: the cover fades out over $fadingOut samples: ${removeShares.map { "%.2f".format(it) }}" }
        val steps = removeShares.zipWithNext { a, b -> a - b }.maxOrNull() ?: 0f
        expect(steps <= 0.6f) { "$skin remove: the largest drop of the cover between two samples is $steps" }
        val bgJumps = removed.map { it.value.second.maxDiff(bgBefore) }.filter { it > 4f }
        expect(bgJumps.isEmpty()) { "$skin remove: the page under the text keeps its colour $bgBefore, off by ${bgJumps.take(5)}" }
        s.log("$skin: add ${added.size} samples / ${addFrames.size} frames, remove ${removed.size} / ${removeFrames.size}")
    }

    @Test
    fun addingAndRemovingACoverInTesseraFadesItAndSlidesTheText() {
        addThenRemove(classic = false)
        verdict()
    }

    @Test
    fun addingAndRemovingACoverInClassicFadesItWithoutAJumpOfThePage() {
        addThenRemove(classic = true)
        verdict()
    }

    @Test
    fun changingThePhotoNeverFlashesTheFillColour() {
        FakeCovers.answer = {
            CoverPhotosResult.Photos(listOf(QaPhotos.red, QaPhotos.green, QaPhotos.mountains, QaPhotos.lake).map { it.photo() })
        }
        seedNote(noteDao, tagDao, "mo-change", "Changing the photo\n$LongBody", QaPhotos.red.cover(), 1_000)
        d.launch()
        s.open("mo-change")
        s.awaitCover(QaPhotos.RedRgb)
        val x = s.marginX()
        val pure = s.pureY(false)
        val column = Rect(0, 0, x + 3, s.dp(160f))
        s.openSheet(add = false)
        val green = s.awaitTile(QaPhotos.green)
        val seen = Recording(d, "m4-change-red-to-green").use {
            val sampler = PixelSampler(s, column) { b -> b.rgb(x, pure, 1) }
            d.tap(green, 4_000)
            sampler.stop()
        }
        s.awaitCover(QaPhotos.GreenRgb)
        val flashes = seen.map { it.value }.filter { it.b > 60f }
        expect(flashes.isEmpty()) {
            "between red and green the cover never shows its fill (${QaPhotos.red.color} / ${QaPhotos.green.color}): ${flashes.size} of ${seen.size} samples, ${flashes.take(5)}"
        }
        val mixed = seen.count { it.value.r in 30f..225f && it.value.g in 30f..170f }
        s.log("change red to green: ${seen.size} samples, $mixed mixed")
        s.openSheet(add = false)
        val mountains = s.awaitTile(QaPhotos.mountains)
        Recording(d, "m4-change-green-to-mountains").use {
            d.tap(mountains, 5_000)
        }
        s.openSheet(add = false)
        val lake = s.awaitTile(QaPhotos.lake)
        Recording(d, "m4-change-mountains-to-lake").use {
            d.tap(lake, 5_000)
        }
        verdict()
    }

    @Test
    fun anOwnChangeWhileScrolledScrollsToTheTopFirst() {
        FakeCovers.answer = { CoverPhotosResult.Photos(listOf(QaPhotos.red, QaPhotos.green).map { it.photo() }) }
        seedNote(noteDao, tagDao, "mo-scrolled-change", "Own change while scrolled\n$LongBody", QaPhotos.red.cover(), 2_000)
        seedNote(noteDao, tagDao, "mo-scrolled-remove", "Own remove while scrolled\n$LongBody", QaPhotos.red.cover(), 1_000)
        d.launch()
        val e = s.open("mo-scrolled-change")
        s.awaitCover(QaPhotos.RedRgb)
        d.ui { e.scrollTo(0, s.dp(600f)) }
        d.settle(800)
        val start = d.ui { e.scrollY }
        s.openSheet(add = false)
        val green = s.awaitTile(QaPhotos.green)
        val x = s.marginX()
        val pure = s.pureY(false)
        slowMotion(true)
        val probe = FrameProbe(d, e).start()
        val seen = Recording(d, "m5-change-while-scrolled").use {
            val sampler = PixelSampler(s, Rect(0, 0, x + 3, s.dp(160f))) { b -> b.rgb(x, pure, 1) }
            d.tap(green, SlowWaitMs)
            sampler.stop()
        }
        val frames = probe.stop()
        slowMotion(false)
        val atTop = frames.firstOrNull { it.scrollY == 0 }
        val between = frames.count { it.scrollY in 1 until start }
        expect(atTop != null) { "change while scrolled ${s.toDp(start)} dp: the text came back to the top" }
        expect(between >= 5) {
            "change: the scroll to the top is smooth: $between frames between ${s.toDp(start)} dp and 0 (longest gap between frames ${FrameProbe.longestGapMs(frames)} ms)"
        }
        val firstGreen = seen.firstOrNull { it.value.g > 120f && it.value.r < 120f }
        expect(firstGreen != null && atTop != null && firstGreen.nanos >= atTop.nanos) {
            "change: the new photo shows only after the scroll reached the top (green at ${firstGreen?.nanos}, top at ${atTop?.nanos})"
        }
        s.backToList()
        val e2 = s.open("mo-scrolled-remove")
        s.awaitCover(QaPhotos.RedRgb)
        d.ui { e2.scrollTo(0, s.dp(600f)) }
        d.settle(800)
        val start2 = d.ui { e2.scrollY }
        val inset = d.ui { e2.totalPaddingTop }
        s.openMenu()
        val remove = d.await("Remove cover") { d.texts(s.s(R.string.editor_cover_remove)).firstOrNull() }
        slowMotion(true)
        val probe2 = FrameProbe(d, e2).start()
        Recording(d, "m5-remove-while-scrolled").use {
            d.tap(remove, SlowWaitMs)
        }
        val frames2 = probe2.stop()
        slowMotion(false)
        val shrink = frames2.firstOrNull { it.top < inset - 1 }
        val between2 = frames2.count { it.scrollY in 1 until start2 }
        expect(shrink != null && shrink.scrollY == 0) {
            "remove while scrolled ${s.toDp(start2)} dp: the inset starts to shrink at scrollY ${shrink?.scrollY}, want 0"
        }
        expect(between2 >= 5) {
            "remove: the scroll to the top is smooth: $between2 frames between ${s.toDp(start2)} dp and 0 (longest gap between frames ${FrameProbe.longestGapMs(frames2)} ms)"
        }
        verdict()
    }
}
