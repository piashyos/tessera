package app.tessera.ui.editor.cover

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.ui.semantics.Role
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.domain.model.NoteCover
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class NoteCoverAttributionTest : AppearanceAppTest() {
    private lateinit var s: CoverScreen
    private val problems = mutableListOf<String>()
    private val noLinkAuthor = "No Link Author"
    private val noLink = NoteCover("qa-nolink", QaPhotos.red.image, QaPhotos.red.color, noLinkAuthor, "")

    @Before
    fun setUpCover() {
        FakeCovers.reset()
        runBlocking { prefs.setClassicMaterial(false) }
        s = CoverScreen(d)
    }

    @After
    fun tearDownCover() {
        runBlocking { prefs.setClassicMaterial(false) }
        FakeCovers.reset()
    }

    private fun expect(ok: Boolean, what: () -> String) {
        val line = what()
        s.log((if (ok) "ok: " else "BROKEN: ") + line)
        if (!ok) problems += line
    }

    private fun verdict() = assertEquals("broken promises", emptyList<String>(), problems)

    @Test
    fun tesseraLight() = links(classic = false, mode = ThemeMode.LIGHT)

    @Test
    fun tesseraDark() = links(classic = false, mode = ThemeMode.DARK)

    @Test
    fun classicLight() = links(classic = true, mode = ThemeMode.LIGHT)

    @Test
    fun classicDark() = links(classic = true, mode = ThemeMode.DARK)

    private fun crop(name: String) {
        val w = s.window()
        val zone = d.await("the attribution zone") { d.byTag(AttributionTestTag).firstOrNull() }.bounds
        val r = Rect(zone).apply { inset(-s.dp(8f), -s.dp(8f)) }
        r.intersect(0, 0, w.width, w.height)
        saveQaPng(d.ctx, name, Bitmap.createBitmap(w, r.left, r.top, r.width(), r.height()))
        saveQaPng(d.ctx, "$name-full", w)
        s.log("$name: zone ${zone.toShortString()}, crop ${r.toShortString()}")
    }

    private fun above(n: UiNode, label: Rect) = n.bounds.centerX() to label.top - s.dp(6f)

    private fun links(classic: Boolean, mode: ThemeMode) {
        theme(mode, gradient = false)
        runBlocking { prefs.setClassicMaterial(classic) }
        val look = "${if (classic) "classic" else "tessera"}-${mode.name.lowercase()}"
        val brandText = s.s(R.string.cover_attribution_brand)
        val homeLink = UnsplashHomeUrl
        seedNote(noteDao, tagDao, "attr-link", "A cover with a linked author\nSecond line", QaPhotos.red.cover(), 2_000)
        seedNote(noteDao, tagDao, "attr-nolink", "A cover without the author's link\nSecond line", noLink, 1_000)
        d.launch()

        s.open("attr-link")
        s.awaitCover(QaPhotos.RedRgb, classic)
        d.settle(1_000)
        val name = d.await("the author's name") { s.attributionPart(QaPhotos.red.author) }
        val brand = d.await("the word $brandText") { s.attributionPart(brandText) }
        val label = s.attributionLabel(QaPhotos.red.author) ?: error("no attribution label")
        val parts = s.attributionTexts()
        val whole = s.s(R.string.cover_attribution, QaPhotos.red.author, brandText)
        s.log("$look parts ${parts.map { "\"${it.text}\" ${it.bounds.toShortString()} role ${it.role} clickable ${it.clickable}" }}")
        expect(parts.joinToString("") { it.text } == whole) { "$look: the attribution reads \"${parts.joinToString("") { it.text }}\", want \"$whole\"" }
        expect(name.role == Role.Button && name.clickable) { "$look: the author's name is a button for TalkBack: role ${name.role}, clickable ${name.clickable}" }
        expect(brand.role == Role.Button && brand.clickable) { "$look: \"$brandText\" is a button for TalkBack: role ${brand.role}, clickable ${brand.clickable}" }
        crop("c8-attribution-$look")
        s.watchingOpens { m ->
            d.tap(name, 1_500)
            expect(m.opened.toList() == listOf(QaPhotos.AuthorLink)) { "$look: a tap on the author's name opened ${m.opened}, want ${QaPhotos.AuthorLink}" }
            m.opened.clear()
            d.tap(brand, 1_500)
            expect(m.opened.toList() == listOf(homeLink)) { "$look: a tap on \"$brandText\" opened ${m.opened}, want $homeLink" }
            m.opened.clear()
            val (nx, ny) = above(name, label)
            d.tap(nx, ny, 1_500)
            expect(m.opened.toList() == listOf(QaPhotos.AuthorLink)) { "$look: a tap 6 dp above the author's name opened ${m.opened}, want ${QaPhotos.AuthorLink}" }
            m.opened.clear()
            val (bx, by) = above(brand, label)
            d.tap(bx, by, 1_500)
            expect(m.opened.toList() == listOf(homeLink)) { "$look: a tap 6 dp above \"$brandText\" opened ${m.opened}, want $homeLink" }
            m.opened.clear()
            for (plain in parts.filter { it.text != QaPhotos.red.author && it.text != brandText }) {
                d.tap(plain, 1_200)
                expect(m.opened.isEmpty()) { "$look: a tap on the plain text \"${plain.text}\" opened ${m.opened}" }
                m.opened.clear()
            }
        }
        s.backToList()

        s.open("attr-nolink")
        s.awaitCover(QaPhotos.RedRgb, classic)
        d.settle(1_000)
        val bare = d.await("the author's name without a link") { s.attributionPart(noLinkAuthor) }
        val brand2 = d.await("the word $brandText") { s.attributionPart(brandText) }
        val label2 = s.attributionLabel(noLinkAuthor) ?: error("no attribution label")
        expect(bare.role == null && !bare.clickable) { "$look: a name without a link is not a button: role ${bare.role}, clickable ${bare.clickable}" }
        expect(brand2.role == Role.Button && brand2.clickable) { "$look: without the author's link \"$brandText\" is still a button" }
        crop("c8-attribution-$look-nolink")
        s.watchingOpens { m ->
            d.tap(brand2, 1_500)
            expect(m.opened.toList() == listOf(homeLink)) { "$look: without the author's link a tap on \"$brandText\" opened ${m.opened}, want $homeLink" }
            m.opened.clear()
            d.tap(bare, 1_500)
            expect(m.opened.isEmpty()) { "$look: a tap on a name without a link opened ${m.opened}" }
            val (nx, ny) = above(bare, label2)
            d.tap(nx, ny, 1_500)
            expect(m.opened.isEmpty()) { "$look: a tap 6 dp above a name without a link opened ${m.opened}" }
        }
        verdict()
    }
}
