package app.tessera.ui.editor.cover

import android.graphics.Rect
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.UiTestTags
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.model.NoteCover
import app.tessera.ui.editor.components.CoverAddBackdropAlpha
import app.tessera.ui.editor.components.CoverAttributionBackdropAlpha
import app.tessera.ui.editor.components.CoverBackdropAlpha
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

@HiltAndroidTest
class NoteCoverShotsTest : AppearanceAppTest() {
    private lateinit var s: CoverScreen
    private val problems = mutableListOf<String>()
    private val tags = listOf("travel", "ideas", "work")

    @Before
    fun setUpCover() {
        FakeCovers.reset()
        runBlocking { prefs.setClassicMaterial(false) }
        s = CoverScreen(d)
    }

    @After
    fun tearDownCover() {
        d.shell("cmd connectivity airplane-mode disable")
        d.shell("settings put system font_scale 1.0")
        runBlocking { prefs.setClassicMaterial(false); prefs.setAmoled(false) }
        FakeCovers.reset()
    }

    private fun expect(ok: Boolean, what: () -> String) {
        val line = what()
        s.log((if (ok) "ok: " else "BROKEN: ") + line)
        if (!ok) problems += line
    }

    private fun verdict() = assertEquals("broken promises", emptyList<String>(), problems)

    private fun look(mode: ThemeMode, classic: Boolean, palette: ThemePalette = ThemePalette.Default, amoled: Boolean = false) {
        theme(mode, palette = palette, gradient = true)
        runBlocking {
            prefs.setClassicMaterial(classic)
            prefs.setAmoled(amoled)
        }
    }

    private fun skin(classic: Boolean) = if (classic) "classic" else "tessera"
    private fun modeName(mode: ThemeMode) = mode.name.lowercase()

    private fun skinShots(classic: Boolean) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            look(mode, classic)
            val base = "${skin(classic)}-${modeName(mode)}"
            seedNote(noteDao, tagDao, "$base-plain", "A note with a cover\n$LongBody", QaPhotos.mountains.cover(), 2_000)
            seedNote(noteDao, tagDao, "$base-tags", "A note with a cover and tags\n$LongBody", QaPhotos.lake.cover(), 1_000, tags)
            d.launch()
            for (kind in listOf("plain", "tags")) {
                val e = s.open("$base-$kind")
                d.settle(4_000)
                s.shoot("$base-$kind-top")
                d.ui { e.scrollTo(0, s.dp(150f)) }
                d.settle(1_000)
                s.shoot("$base-$kind-half")
                s.backToList()
            }
            d.close()
        }
    }

    @Test
    fun tesseraLightAndDarkWithAndWithoutTagsAtTheTopAndHalfScrolled() {
        skinShots(classic = false)
    }

    @Test
    fun classicLightAndDarkWithAndWithoutTagsAtTheTopAndHalfScrolled() {
        skinShots(classic = true)
    }

    private fun paletteShots(mode: ThemeMode) {
        for ((i, palette) in ThemePalette.entries.withIndex()) {
            look(mode, classic = false, palette = palette)
            val id = "palette-${palette.name.lowercase()}-${modeName(mode)}"
            seedNote(noteDao, tagDao, id, "Palette ${palette.name}\n$LongBody", QaPhotos.mountains.cover(), 1_000L + i, tags)
            d.launch()
            s.open(id)
            d.settle(3_000)
            s.shoot(id)
            d.close()
        }
    }

    @Test
    fun everyPaletteLight() = paletteShots(ThemeMode.LIGHT)

    @Test
    fun everyPaletteDarkAndAmoled() {
        paletteShots(ThemeMode.DARK)
        look(ThemeMode.DARK, classic = false, amoled = true)
        seedNote(noteDao, tagDao, "amoled", "AMOLED\n$LongBody", QaPhotos.mountains.cover(), 9_000, tags)
        d.launch()
        s.open("amoled")
        d.settle(3_000)
        s.shoot("palette-amoled-dark")
    }

    private fun sheetShots(mode: ThemeMode, classic: Boolean) {
        look(mode, classic)
        val id = "sheet-${skin(classic)}-${modeName(mode)}"
        seedNote(noteDao, tagDao, id, "Cover sheet\n$LongBody", null, 1_000)
        d.launch()
        s.open(id)
        val photos = CoverPhotosResult.Photos(listOf(QaPhotos.mountains, QaPhotos.lake, QaPhotos.forest, QaPhotos.red, QaPhotos.green).map { it.photo() })
        val states = listOf(
            "not-configured" to CoverPhotosResult.NotConfigured,
            "rate-limited" to CoverPhotosResult.RateLimited,
            "failed" to CoverPhotosResult.Failed,
            "loading" to photos,
            "photos" to photos,
        )
        for ((name, answer) in states) {
            FakeCovers.answer = { answer }
            FakeCovers.latencyMs = if (name == "loading") 60_000 else 0
            s.openSheet(add = true)
            d.settle(if (name == "photos") 4_000 else 1_200)
            s.shoot("$id-$name")
            s.closeSheet()
        }
        FakeCovers.latencyMs = 0
        FakeCovers.answer = { q -> if (q == "zqxj") CoverPhotosResult.Photos(emptyList()) else photos }
        s.openSheet(add = true)
        d.tap(s.searchField())
        d.type("zqxj")
        d.await("nothing found", 8_000) { d.texts(s.s(R.string.cover_picker_empty)).firstOrNull() }
        d.settle(800)
        s.shoot("$id-empty")
        s.closeSheet()
    }

    @Test
    fun sheetTesseraLight() = sheetShots(ThemeMode.LIGHT, classic = false)

    @Test
    fun sheetTesseraDark() = sheetShots(ThemeMode.DARK, classic = false)

    @Test
    fun sheetClassicLight() = sheetShots(ThemeMode.LIGHT, classic = true)

    @Test
    fun offlineACachedCoverStaysAPhotoAndAnUncachedOneShowsItsColour() {
        look(ThemeMode.LIGHT, classic = false)
        seedNote(noteDao, tagDao, "offline-cached", "Cached cover offline\n$LongBody", QaPhotos.mountains.cover(), 2_000)
        val forest = QaPhotos.forest
        val neverLoaded = NoteCover(forest.id, forest.image + "&qa=${System.currentTimeMillis()}", forest.color, forest.author, QaPhotos.AuthorUrl)
        seedNote(noteDao, tagDao, "offline-uncached", "Uncached cover offline\n$LongBody", neverLoaded, 1_000)
        d.launch()
        s.open("offline-cached")
        d.settle(4_000)
        s.shoot("offline-cached-online")
        s.backToList()
        d.close()
        d.shell("cmd connectivity airplane-mode enable")
        Thread.sleep(4_000)
        d.launch()
        s.open("offline-cached")
        d.settle(3_000)
        s.shoot("offline-cached-offline")
        val y = s.pureY(false)
        val (width, _) = s.windowSize()
        val row = (1..9).map { s.pixel(width * it / 10, y) }
        val spread = row.maxOf { a -> row.maxOf { b -> (a - b).norm() } }
        expect(spread > 20f) { "offline, a cached cover is still the photo: the band at ${s.toDp(y)} dp varies by $spread ($row)" }
        s.backToList()
        s.open("offline-uncached")
        d.settle(4_000)
        s.shoot("offline-uncached-offline")
        val fill = Rgb.hex(QaPhotos.forest.color)
        val row2 = (1..9).map { s.pixel(width * it / 10, y) }
        val off = row2.map { it.maxDiff(fill) }
        expect(off.all { it <= 8f }) { "offline, an uncached cover is its colour ${QaPhotos.forest.color}: ${row2.zip(off)}" }
        verdict()
    }

    @Test
    fun fontScale13() {
        d.shell("settings put system font_scale 1.3")
        Thread.sleep(1_500)
        for (classic in listOf(false, true)) {
            look(ThemeMode.LIGHT, classic)
            val id = "font13-${skin(classic)}"
            seedNote(noteDao, tagDao, id, "Large font with a cover\n$LongBody", QaPhotos.lake.cover(), 1_000, tags)
            d.launch()
            s.open(id)
            d.settle(4_000)
            s.shoot("$id-note")
            FakeCovers.answer = { CoverPhotosResult.Photos(listOf(QaPhotos.mountains, QaPhotos.lake, QaPhotos.forest).map { it.photo() }) }
            s.openSheet(add = false)
            d.settle(4_000)
            s.shoot("$id-sheet")
            s.closeSheet()
            d.close()
        }
    }

    private fun backdropSamples(classic: Boolean, photo: QaPhoto, id: String): Map<String, Pair<Rgb, Rgb>> {
        val e = s.open(id)
        s.awaitCover(if (photo == QaPhotos.red) QaPhotos.RedRgb else QaPhotos.GreenRgb, classic)
        d.settle(1_200)
        val w = s.window()
        val x0 = s.marginX()
        val out = linkedMapOf<String, Pair<Rgb, Rgb>>()
        fun take(name: String, bounds: Rect, inPadding: Boolean = false) {
            if (bounds.left < 0 || bounds.top < 0 || bounds.right > w.width || bounds.bottom > w.height) {
                s.log("$id: $name is outside the window ${w.width}x${w.height}: ${bounds.toShortString()}")
                return
            }
            val (x, y) = if (inPadding) {
                (bounds.left - s.dp(4f)) to bounds.centerY()
            } else {
                val backdrop = s.backdrop(w, bounds)
                s.log("$id: $name backdrop ${backdrop.toShortString()} (${s.toDp(backdrop.width())}×${s.toDp(backdrop.height())} dp)")
                (backdrop.left + s.dp(3f)) to backdrop.centerY()
            }
            s.log("$id: $name sampled at ($x, $y)")
            out[name] = w.rgb(x, y, 1) to w.rgb(x0, y, 1)
        }
        val add = d.descs(s.s(R.string.editor_add_tag)).firstOrNull()
        if (add != null) take("plus", add.bounds)
        val chip = d.texts("#${tags.first()}").firstOrNull()
        if (chip != null) take("chip", chip.bounds)
        val pill = s.attributionPill(photo.author)
        if (pill != null) take("attribution", pill.bounds, inPadding = true)
        val date = d.byTag(UiTestTags.EditorDate).firstOrNull()
        if (date != null) take("date", date.bounds)
        s.log("$id: plus ${add?.bounds?.toShortString()}, chip ${chip?.bounds?.toShortString()}, pill ${pill?.bounds?.toShortString()}, date ${date?.bounds?.toShortString()}, inset ${d.ui { e.totalPaddingTop }}")
        s.shoot(id)
        s.backToList()
        return out
    }

    @Test
    fun backdropsOverTheCoverLetTheSameShareOfAnyPhotoThrough() {
        for (classic in listOf(false, true)) {
            theme(ThemeMode.LIGHT, gradient = false)
            runBlocking { prefs.setClassicMaterial(classic) }
            val r = "backdrop-${skin(classic)}-red"
            val g = "backdrop-${skin(classic)}-green"
            seedNote(noteDao, tagDao, r, "Backdrops over red\nSecond line", QaPhotos.red.cover(), 2_000, tags)
            seedNote(noteDao, tagDao, g, "Backdrops over green\nSecond line", QaPhotos.green.cover(), 1_000, tags)
            d.launch()
            val overRed = backdropSamples(classic, QaPhotos.red, r)
            val overGreen = backdropSamples(classic, QaPhotos.green, g)
            for ((name, red) in overRed) {
                val green = overGreen[name] ?: continue
                val through = (red.first - green.first).norm() / (red.second - green.second).norm()
                val alpha = 1f - through
                s.log("${skin(classic)} $name: over red ${red.first} (cover ${red.second}), over green ${green.first} (cover ${green.second}); lets ${"%.3f".format(through)} through, effective alpha ${"%.3f".format(alpha)}")
                val spec = when (name) {
                    "plus" -> CoverAddBackdropAlpha
                    "attribution" -> CoverAttributionBackdropAlpha
                    else -> CoverBackdropAlpha
                }
                val ownFillOnTop = !classic && name in setOf("plus", "chip")
                val tol = if (name == "attribution") 0.05f else 0.02f
                val ok = if (ownFillOnTop) alpha >= spec - tol else abs(alpha - spec) <= tol
                expect(ok) {
                    "${skin(classic)} $name: effective alpha ${"%.3f".format(alpha)}, spec backdrop $spec" + if (ownFillOnTop) " under its own fill (at least)" else " ± $tol"
                }
            }
            d.close()
        }
        verdict()
    }
}
