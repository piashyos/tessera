package app.tessera.ui.editor.cover

import android.graphics.Rect
import app.tessera.R
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.ui.editor.components.CoverAttributionGap
import app.tessera.ui.editor.components.CoverBlockHeight
import app.tessera.ui.editor.components.CoverHeaderFadeTail
import app.tessera.ui.editor.components.CoverTextGap
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class NoteCoverAppTest : AppearanceAppTest() {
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
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setCoverGradient(true)
        }
        FakeCovers.reset()
    }

    private fun expect(ok: Boolean, what: () -> String) {
        val line = what()
        s.log((if (ok) "ok: " else "BROKEN: ") + line)
        if (!ok) problems += line
    }

    private fun verdict() = assertEquals("broken promises", emptyList<String>(), problems)

    private fun row(id: String) = runBlocking { noteDao.getById(id) } ?: error("no row $id")

    private fun noCover(what: String) {
        val bg = s.pixel(s.marginX(), s.bgY())
        val at = s.pixel(s.marginX(), s.pureY(false))
        expect(at.maxDiff(bg) <= 6f) { "$what: the cover band is $at, the page $bg" }
        expect(s.attributionLabel(QaPhotos.red.author) == null) { "$what: no attribution on the screen" }
    }

    @Test
    fun theCoverRunsFromTheTopEdgeUnderTheBarsAndDissolvesByTheSpecStops() {
        seedNote(noteDao, tagDao, "cov-geo", "Hi\n$LongBody", QaPhotos.red.cover(), 1_000)
        d.launch()
        val e = s.open("cov-geo")
        s.awaitCover(QaPhotos.RedRgb)
        d.settle(1_000)
        val w = s.window()
        val x = s.marginX()
        val bg = w.rgb(x, s.bgY())
        val photo = w.rgb(x, s.pureY(false))
        val sb = s.statusBar()
        val scrim = s.scrimBottom(false)
        s.log("window ${w.width}x${w.height}, density ${d.density}, status bar $sb px, page $bg, photo $photo")
        expect(photo.maxDiff(QaPhotos.RedRgb) <= 10f) { "between the scrim and 150 dp the cover is the photo itself: $photo" }
        for (y in listOf(1, sb / 2, sb - 2)) {
            val want = photo.lerp(bg, scrimAlpha(y.toFloat() / scrim))
            val got = w.rgb(x, y)
            expect(got.maxDiff(want) <= 10f) {
                "under the status bar y=$y px (${s.toDp(y)} dp): $got, want $want = the photo under the page colour at ${scrimAlpha(y.toFloat() / scrim)}"
            }
        }
        val scrimEnd = (sb until s.dp(200f)).firstOrNull { w.rgb(x, it).maxDiff(photo) <= 3f }
        expect(scrimEnd != null && abs(scrimEnd - scrim) <= s.dp(3f)) {
            "the top scrim ends at ${scrimEnd?.let { s.toDp(it) }} dp, spec ${s.toDp(scrim)} dp (status bar ${s.toDp(sb)} + 56 + 24)"
        }
        val coverPx = s.dp(300f)
        for (f in listOf(0.5f, 0.65f, 0.8f, 0.92f, 1.0f)) {
            val y = if (f >= 1f) coverPx + 2 else (coverPx * f).roundToInt()
            val a = dissolveAlpha(y.toFloat() / coverPx)
            val want = bg.lerp(photo, a)
            val got = w.rgb(x, y)
            expect(got.maxDiff(want) <= 10f) { "dissolve at $f of the cover (${s.toDp(y)} dp): $got, want $want (alpha $a)" }
        }
        val crossings = listOf(0.85f, 0.45f, 0.12f).associateWith { a ->
            (s.dp(150f) until s.dp(330f)).firstOrNull { w.rgb(x, it, 0).share(bg, photo) <= a }?.let { s.toDp(it) }
        }
        s.log("dissolve alpha crossings (dp from the top): $crossings; spec 195 / 240 / 276")
        val first = s.lineTop(e, 0)
        val firstSpec = s.firstLineSpec()
        expect(abs(s.toDp(first) - s.toDp(firstSpec)) <= 1.5f) {
            "the first line's top is at ${s.toDp(first)} dp, spec ${s.toDp(firstSpec)} dp (cover bottom ${s.toDp(s.coverBottom())} + gap ${CoverTextGap.value})"
        }
        val label = s.attributionLabel(QaPhotos.red.author)
        expect(label != null) { "the attribution pill is on the screen" }
        if (label != null) {
            val (pill, contrast) = s.pillBackdrop(w, label)
            s.log("pill label ${label.toShortString()} px, backdrop ${pill.toShortString()} px (edge contrast $contrast): height ${s.toDp(pill.height())} dp, width ${s.toDp(pill.width())} dp, padding ${s.toDp(label.left - pill.left)} / ${s.toDp(label.top - pill.top)} dp")
            expect(abs(s.toDp(pill.bottom) - s.toDp(s.pillBottomSpec())) <= 1f) {
                "the pill's backdrop ends at ${s.toDp(pill.bottom)} dp, spec ${s.toDp(s.pillBottomSpec())} dp (cover bottom − ${CoverAttributionGap.value}); the first line is ${s.toDp(first - pill.bottom)} dp below it"
            }
            expect(abs(pill.right - s.textRight(e)) <= s.dp(1f)) {
                "the pill's backdrop right edge ${s.toDp(pill.right)} dp, the text column's right edge ${s.toDp(s.textRight(e))} dp"
            }
        }
        saveQaPng(d.ctx, "app-geometry", w)
        verdict()
    }

    private fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun stripShare(y: Int, sy: Int, editorTop: Int, p: Float, scrim: Int): Float {
        val tail = s.dp(CoverHeaderFadeTail.value).toFloat()
        val inStrip = if (y < editorTop) 1f - p else 1f - p * (1f - smoothstep((y - editorTop) / tail))
        val photo = dissolveAlpha((y + sy).toFloat() / s.coverBottom()) * inStrip
        val k = ((s.coverBottom() - sy).toFloat() / scrim).coerceIn(0f, 1f)
        return photo * (1f - scrimAlpha(y.toFloat() / scrim) * k * (1f - p))
    }

    @Test
    fun scrollingTakesTheCoverUpAndOnceItIsGoneTheTopIsAsWithoutACover() {
        seedNote(noteDao, tagDao, "cov-scroll", "Scrolled\n$LongBody", QaPhotos.red.cover(), 2_000, listOf("qa"))
        seedNote(noteDao, tagDao, "cov-plain", "Scrolled\n$LongBody", null, 1_000, listOf("qa"))
        d.launch()
        val e = s.open("cov-scroll")
        s.awaitCover(QaPhotos.RedRgb)
        d.settle(1_000)
        val pillBefore = d.await("the attribution pill") { s.attributionLabel(QaPhotos.red.author) }
        val fullFade = d.ui { e.totalPaddingTop }
        val editorTop = s.editorTop(e)
        val scrim = s.scrimBottom(false)
        val x = s.marginX()
        val (cx, y0) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            loc[0] + e.width / 2 to loc[1] + e.height * 3 / 4
        }
        d.drag(cx, y0, y0 - s.dp(90f))
        d.settle(1_000)
        val sy = d.ui { e.scrollY }
        val w = s.window()
        val bg = w.rgb(x, s.bgY())
        val photo = QaPhotos.RedRgb
        expect(sy in s.dp(30f)..s.dp(140f)) { "a 90 dp drag scrolled the text by ${s.toDp(sy)} dp" }
        val p = (sy.toFloat() / fullFade).coerceIn(0f, 1f)
        s.log("scrolled ${s.toDp(sy)} dp, editor top ${s.toDp(editorTop)} dp, full fade at ${s.toDp(fullFade)} dp of scroll, p = $p")
        for (y in listOf(editorTop - s.dp(6f), editorTop + s.dp(6f), editorTop + s.dp(24f), editorTop + s.dp(CoverHeaderFadeTail.value) + s.dp(6f))) {
            val wantShare = stripShare(y, sy, editorTop, p, scrim)
            val got = w.rgb(x, y).share(bg, photo)
            expect(abs(got - wantShare) <= 0.06f) {
                "R23: at ${s.toDp(y)} dp (${if (y < editorTop) "header strip, photo × ${1f - p}" else "below the header strip, in the fade tail or past it"}) the cover share is $got, want $wantShare"
            }
        }
        expect(p >= 0.1f) { "p = $p is too small for the seam check below" }
        val seamX = s.marginX()
        val seamRows = (editorTop - s.dp(24f))..(editorTop + s.dp(CoverHeaderFadeTail.value) + s.dp(8f))
        val seam = seamRows.map { w.rowRgb(seamX, it, 20).share(bg, photo) }
        val jump = seam.zipWithNext { a, b -> abs(b - a) }.max()
        val jumpRow = seamRows.first + seam.zipWithNext { a, b -> abs(b - a) }.indexOf(jump)
        expect(jump <= 0.04f) {
            "no seam at the header's lower edge: the largest step of the cover share between neighbouring rows is $jump at ${s.toDp(jumpRow)} dp (p = $p, editor top ${s.toDp(editorTop)} dp)"
        }
        val pillAfter = s.attributionLabel(QaPhotos.red.author)
        expect(pillAfter != null && abs(pillBefore.bottom - sy - pillAfter.bottom) <= s.dp(1f)) {
            "R25: the attribution rides with the scroll: bottom ${s.toDp(pillBefore.bottom)} → ${pillAfter?.let { s.toDp(it.bottom) }} dp after ${s.toDp(sy)} dp of scroll"
        }
        val moved = s.dp(240f) - sy
        val want = bg.lerp(photo, stripShare(moved, sy, editorTop, p, scrim))
        expect(w.rgb(x, moved).maxDiff(want) <= 12f) {
            "after ${s.toDp(sy)} dp of scroll the 0.80 point of the cover is at ${s.toDp(moved)} dp: ${w.rgb(x, moved)}, want $want"
        }
        expect(w.rgb(x, s.dp(240f)).share(bg, photo) < 0.40f) {
            "the cover did not stay put at 240 dp: ${w.rgb(x, s.dp(240f))} (share ${w.rgb(x, s.dp(240f)).share(bg, photo)})"
        }
        repeat(8) { if (d.ui { e.scrollY } < s.dp(420f)) d.drag(cx, y0, y0 - s.dp(260f)) }
        d.settle(1_000)
        val far = d.ui { e.scrollY }
        expect(far > s.dp(310f) && far >= fullFade) { "scrolled past the cover and past the full fade (${s.toDp(fullFade)} dp): ${s.toDp(far)} dp" }
        val band = Rect(0, 0, w.width, editorTop)
        val covered = s.window(band)
        saveQaPng(d.ctx, "app-scrolled-past-cover", s.window())
        s.backToList()
        val plainEditor = s.open("cov-plain")
        d.ui { plainEditor.scrollTo(0, far) }
        d.settle(1_000)
        val plain = s.window(band)
        saveQaPng(d.ctx, "app-scrolled-plain", s.window())
        var differ = 0
        for (yy in 0 until band.height()) for (xx in 0 until band.width()) {
            if (Rgb.of(covered.getPixel(xx, yy)).maxDiff(Rgb.of(plain.getPixel(xx, yy))) > 4f) differ++
        }
        expect(differ <= band.width() * band.height() / 500) {
            "scrolled ${s.toDp(far)} dp, the top ${s.toDp(band.height())} dp differ from a note without a cover in $differ px"
        }
        verdict()
    }

    @Test
    fun aRemovedCoverIsGoneAfterTheActivityIsRecreatedAndAfterANewLaunch() {
        seedNote(noteDao, tagDao, "cov-rm", "Remove the cover\nSecond line", QaPhotos.red.cover(), 1_000)
        d.launch()
        s.open("cov-rm")
        s.awaitCover(QaPhotos.RedRgb)
        expect(s.coverItems() == setOf(s.s(R.string.editor_cover_change), s.s(R.string.editor_cover_remove))) {
            "a note with a cover offers Change and Remove: ${s.coverItems()}"
        }
        s.pick(R.string.editor_cover_remove)
        d.settle(2_500)
        noCover("removed")
        expect(s.coverItems() == setOf(s.s(R.string.editor_cover_add))) { "after Remove the menu offers Add: ${s.coverItems()}" }
        s.recreate("cov-rm")
        noCover("removed, activity recreated")
        s.backToList()
        val r = row("cov-rm")
        expect(listOf(r.coverPhotoId, r.coverImageUrl, r.coverColor, r.coverAuthorName, r.coverAuthorUrl).all { it == null }) {
            "the saved row has no cover: ${listOf(r.coverPhotoId, r.coverImageUrl, r.coverColor, r.coverAuthorName, r.coverAuthorUrl)}"
        }
        d.close()
        d.launch()
        s.open("cov-rm")
        d.settle(2_500)
        noCover("removed, launched again")
        verdict()
    }

    @Test
    fun theSheetOpensOnTheFirstPresetSearchesAndAPickedPhotoBecomesACoverThatStays() {
        val nature = listOf(QaPhotos.red, QaPhotos.green, QaPhotos.mountains, QaPhotos.lake)
        val lake = listOf(QaPhotos.lake, QaPhotos.forest)
        FakeCovers.answer = { q ->
            when (q) {
                "nature" -> CoverPhotosResult.Photos(nature.map { it.photo() })
                "lake" -> CoverPhotosResult.Photos(lake.map { it.photo() })
                else -> CoverPhotosResult.Photos(emptyList())
            }
        }
        seedNote(noteDao, tagDao, "cov-add", "Add a cover\nSecond line", null, 1_000)
        d.launch()
        s.open("cov-add")
        d.settle(1_500)
        expect(FakeCovers.queries.isEmpty()) { "opening a note asked Unsplash nothing: ${FakeCovers.queries}" }
        s.openSheet(add = true)
        s.awaitTile(QaPhotos.red)
        expect(FakeCovers.queries.toList() == listOf("nature")) { "the sheet opened on the first preset only: ${FakeCovers.queries}" }
        val natureLabel = s.s(R.string.cover_preset_nature)
        expect(s.chip(natureLabel)?.selected == true) { "the first chip \"$natureLabel\" is selected: ${s.chip(natureLabel)}" }
        expect(s.searchField().text.isEmpty()) { "the search field is empty: \"${s.searchField().text}\"" }
        expect(s.tiles().size >= nature.size) { "the preset's photos are shown: ${s.tiles().map { it.desc }}" }
        d.tap(s.searchField())
        d.type("lake")
        d.await("the search result", 10_000) { s.tile(QaPhotos.lake)?.takeIf { s.tile(QaPhotos.red) == null } }
        d.settle(800)
        expect(FakeCovers.queries.lastOrNull() == "lake") { "typing searched for it: ${FakeCovers.queries}" }
        expect(s.chip(natureLabel)?.selected == false) { "a typed query unselects the chip: ${s.chip(natureLabel)}" }
        d.tap(d.await("the clear button") { d.descs(s.s(R.string.cover_picker_clear)).firstOrNull() })
        s.awaitTile(QaPhotos.red)
        d.settle(800)
        expect(FakeCovers.queries.count { it == "nature" } == 1) { "an emptied field brings the preset back from the cache: ${FakeCovers.queries}" }
        expect(s.chip(natureLabel)?.selected == true) { "the emptied field selects the preset again" }
        d.tap(s.awaitTile(QaPhotos.red))
        d.await("the sheet gone", 5_000) { if (s.sheetTitle() == null) Unit else null }
        s.awaitCover(QaPhotos.RedRgb)
        expect(FakeCovers.tracked.toList() == listOf(QaPhotos.red.id)) { "the pick was reported as a download: ${FakeCovers.tracked}" }
        expect(s.attributionLabel(QaPhotos.red.author) != null) { "the attribution shows the author" }
        s.backToList()
        val r = row("cov-add")
        val want = QaPhotos.red.cover()
        expect(
            r.coverPhotoId == want.photoId && r.coverImageUrl == want.imageUrl && r.coverColor == want.color &&
                r.coverAuthorName == want.authorName && r.coverAuthorUrl == want.authorUrl,
        ) { "the saved row has the picked cover: ${listOf(r.coverPhotoId, r.coverImageUrl, r.coverColor, r.coverAuthorName, r.coverAuthorUrl)}" }
        s.open("cov-add")
        s.recreate("cov-add")
        s.awaitCover(QaPhotos.RedRgb)
        d.close()
        d.launch()
        s.open("cov-add")
        s.awaitCover(QaPhotos.RedRgb)
        expect(s.attributionLabel(QaPhotos.red.author) != null) { "after a new launch the attribution is there" }
        verdict()
    }

    @Test
    fun theSheetShowsItsOwnStateForEveryUnsplashAnswer() {
        seedNote(noteDao, tagDao, "cov-states", "Sheet states\nSecond line", null, 1_000)
        d.launch()
        s.open("cov-states")
        fun state(answer: CoverPhotosResult, text: Int) {
            FakeCovers.answer = { answer }
            s.openSheet(add = true)
            d.await("\"${s.s(text)}\"", 8_000) { d.texts(s.s(text)).firstOrNull() }
            expect(s.tiles().isEmpty()) { "$answer shows no tiles: ${s.tiles().map { it.desc }}" }
        }
        state(CoverPhotosResult.NotConfigured, R.string.cover_picker_not_configured)
        s.closeSheet()
        state(CoverPhotosResult.RateLimited, R.string.cover_picker_rate_limited)
        s.closeSheet()
        state(CoverPhotosResult.Failed, R.string.cover_picker_error)
        val photos = CoverPhotosResult.Photos(listOf(QaPhotos.red, QaPhotos.green).map { it.photo() })
        FakeCovers.answer = { q -> if (q == "zqxj") CoverPhotosResult.Photos(emptyList()) else photos }
        d.tap(d.await("Retry") { d.texts(s.s(R.string.cover_picker_retry)).firstOrNull() })
        s.awaitTile(QaPhotos.red)
        d.tap(s.searchField())
        d.type("zqxj")
        d.await("\"${s.s(R.string.cover_picker_empty)}\"", 8_000) { d.texts(s.s(R.string.cover_picker_empty)).firstOrNull() }
        expect(s.tiles().isEmpty()) { "nothing found shows no tiles" }
        s.closeSheet()
        verdict()
    }

    @Test
    fun aTapOnTheFirstLinePutsTheCaretThereAndATapOnTheAttributionOpensTheAuthor() {
        val body = "Words under the cover run on to the right edge of the text column and wrap onto the next line\nSecond paragraph"
        seedNote(noteDao, tagDao, "cov-tap", body, QaPhotos.red.cover(), 1_000)
        d.launch()
        val e = s.open("cov-tap")
        s.awaitCover(QaPhotos.RedRgb)
        val pill = d.await("the attribution pill") { s.attributionLabel(QaPhotos.red.author) }
        val lineEnd = d.ui { e.layout.getLineEnd(0) }
        s.watchingOpens { m ->
            val (tx, ty) = s.charCenter(e, lineEnd - 3)
            s.log("first line ends at $lineEnd; tap at ($tx, $ty), pill ${pill.toShortString()}")
            d.tap(tx, ty, 1_200)
            val sel = d.ui { e.selectionStart to e.selectionEnd }
            expect(m.opened.isEmpty()) { "a tap on the first line opened ${m.opened}" }
            expect(d.ui { e.isFocused } && sel.first == sel.second && sel.first in (lineEnd - 5)..lineEnd) {
                "a tap at the end of the first line put the caret there: focused ${d.ui { e.isFocused }}, selection $sel, line end $lineEnd"
            }
            val caret = s.caretRect(e)
            val lineSpec = s.toDp(s.firstLineSpec())
            expect(caret != null && s.toDp(caret.top) in lineSpec..lineSpec + 6f) {
                "the caret's top is at ${caret?.let { s.toDp(it.top) }} dp (${caret?.toShortString()}), spec $lineSpec–${lineSpec + 6f} dp"
            }
            val gapY = (pill.bottom + s.lineTop(e, 0)) / 2
            d.tap(pill.centerX(), gapY, 1_200)
            expect(m.opened.isEmpty()) { "a tap in the gap under the pill (${s.toDp(gapY)} dp) opened ${m.opened}" }
            val (rx, ry) = s.charCenter(e, lineEnd - 1)
            d.tap(rx, s.lineTop(e, 0) + s.dp(3f), 1_200)
            expect(m.opened.isEmpty()) { "a tap at the top edge of the first line under the pill ($rx) opened ${m.opened}" }
            s.log("line under the pill: ($rx, $ry)")
            val name = d.await("the author's name in the pill") { s.attributionPart(QaPhotos.red.author) }.bounds
            d.tap(name.centerX(), name.centerY(), 1_500)
            expect(m.opened.toList() == listOf(QaPhotos.AuthorLink)) { "a tap on the author's name opened ${m.opened}, want ${QaPhotos.AuthorLink}" }
            d.tap(name.centerX(), pill.top - s.dp(6f), 1_500)
            expect(m.opened.toList() == listOf(QaPhotos.AuthorLink, QaPhotos.AuthorLink)) {
                "a tap 6 dp above the author's name (inside the 48 dp zone) opened ${m.opened}"
            }
        }
        verdict()
    }

    @Test
    fun withTheCoverGradientOffTheCoverIsABlockUnderTheHeaderAndTheTextStartsBelowIt() {
        runBlocking { prefs.setCoverGradient(false) }
        seedNote(noteDao, tagDao, "cov-block", "Block cover\n$LongBody", QaPhotos.red.cover(), 1_000)
        seedNote(noteDao, tagDao, "cov-block-plain", "Block cover\n$LongBody", null, 500)
        d.launch()
        val plain = s.open("cov-block-plain")
        val plainTop = s.editorTop(plain)
        val plainHeader = s.window(Rect(0, 0, s.windowSize().first, plainTop))
        s.backToList()
        val e = s.open("cov-block")
        val top = s.editorTop(e)
        val x = s.marginX()
        val blockPx = s.dp(CoverBlockHeight.value)
        s.awaitPixel("the block cover", x, top + blockPx / 2, QaPhotos.RedRgb)
        d.settle(1_000)
        val w = s.window()
        fun red(xx: Int, y: Int) = w.rgb(xx, y, 0).maxDiff(QaPhotos.RedRgb) <= 10f
        val photoTop = (0 until w.height).firstOrNull { red(x, it) }
        val photoBottom = photoTop?.let { t -> (t until w.height).firstOrNull { !red(x, it) } }
        s.log("block: editor top ${s.toDp(top)} dp (no cover ${s.toDp(plainTop)} dp), photo ${photoTop?.let(s::toDp)}..${photoBottom?.let(s::toDp)} dp, status bar ${s.toDp(s.statusBar())} dp")
        expect(top == plainTop) { "the header is as without a cover: the editor starts at ${s.toDp(top)} dp, without a cover ${s.toDp(plainTop)} dp" }
        expect(photoTop != null && abs(photoTop - top) <= s.dp(1f)) {
            "the photo starts at the editor's top edge: photo ${photoTop?.let(s::toDp)} dp, editor ${s.toDp(top)} dp"
        }
        expect(photoTop != null && photoTop >= s.statusBar()) { "the photo stays out from under the status bar: ${photoTop?.let(s::toDp)} dp, bar ${s.toDp(s.statusBar())} dp" }
        val headerNow = s.window(Rect(0, 0, w.width, plainTop))
        var differ = 0
        for (yy in 0 until headerNow.height) for (xx in 0 until headerNow.width) {
            if (Rgb.of(headerNow.getPixel(xx, yy)).maxDiff(Rgb.of(plainHeader.getPixel(xx, yy))) > 4f) differ++
        }
        expect(differ <= headerNow.width * headerNow.height / 500) {
            "no scrim, no photo and no backdrops above the editor: the header differs from a note without a cover in $differ px"
        }
        if (photoTop != null && photoBottom != null) {
            expect(abs(s.toDp(photoBottom - photoTop) - CoverBlockHeight.value) <= 1f) {
                "the photo is ${s.toDp(photoBottom - photoTop)} dp tall, spec ${CoverBlockHeight.value} dp"
            }
            val mid = (photoTop + photoBottom) / 2
            expect(red(0, mid) && red(w.width - 1, mid)) { "the photo runs the full width: ${w.rgb(0, mid, 0)} / ${w.rgb(w.width - 1, mid, 0)}" }
            val first = s.lineTop(e, 0)
            expect(abs(s.toDp(first - photoBottom) - CoverTextGap.value) <= 1.5f) {
                "the first line's top is ${s.toDp(first - photoBottom)} dp below the photo, spec ${CoverTextGap.value} dp"
            }
            val label = s.attributionLabel(QaPhotos.red.author)
            expect(label != null) { "the attribution pill is on the screen" }
            if (label != null) {
                val pill = s.backdrop(w, label)
                s.log("block pill label ${label.toShortString()}, backdrop ${pill.toShortString()}")
                expect(abs(s.toDp(photoBottom - pill.bottom) - CoverAttributionGap.value) <= 1f) {
                    "the pill's backdrop ends ${s.toDp(photoBottom - pill.bottom)} dp above the photo's bottom, spec ${CoverAttributionGap.value} dp"
                }
                expect(abs(pill.right - s.textRight(e)) <= s.dp(1f)) {
                    "the pill's backdrop right edge ${s.toDp(pill.right)} dp, the text column's right edge ${s.toDp(s.textRight(e))} dp"
                }
            }
            saveQaPng(d.ctx, "app-block", w)
            val (cx, y0) = d.ui {
                val loc = IntArray(2).also { e.getLocationOnScreen(it) }
                loc[0] + e.width / 2 to loc[1] + e.height * 3 / 4
            }
            d.drag(cx, y0, y0 - s.dp(90f))
            d.settle(1_000)
            val sy = d.ui { e.scrollY }
            val w2 = s.window()
            fun red2(y: Int) = w2.rgb(x, y, 0).maxDiff(QaPhotos.RedRgb) <= 10f
            val top2 = (0 until w2.height).firstOrNull { red2(it) }
            val bottom2 = top2?.let { t -> (t until w2.height).firstOrNull { !red2(it) } }
            s.log("block scrolled ${s.toDp(sy)} dp: photo ${top2?.let(s::toDp)}..${bottom2?.let(s::toDp)} dp")
            expect(sy > s.dp(20f) && sy < blockPx) { "a 90 dp drag scrolled the text by ${s.toDp(sy)} dp" }
            expect(bottom2 != null && abs(photoBottom - sy - bottom2) <= s.dp(1f)) {
                "the photo scrolls 1:1 with the text: bottom ${s.toDp(photoBottom)} → ${bottom2?.let(s::toDp)} dp after ${s.toDp(sy)} dp"
            }
            expect(top2 != null && abs(top2 - top) <= s.dp(1f)) {
                "the scrolled photo is clipped at the editor's top edge: it starts at ${top2?.let(s::toDp)} dp, editor ${s.toDp(top)} dp"
            }
            saveQaPng(d.ctx, "app-block-scrolled", w2)
        }
        verdict()
    }
}
