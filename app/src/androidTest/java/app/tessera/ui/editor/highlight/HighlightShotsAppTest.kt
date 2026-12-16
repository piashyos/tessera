package app.tessera.ui.editor.highlight

import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

@HiltAndroidTest
class HighlightShotsAppTest : HighlightApp() {

    private val body = listOf(
        "# Heading <mark class=\"purple\">marked</mark> here",
        "Five: <mark class=\"purple\">purple</mark> <mark class=\"pink\">pink</mark> <mark class=\"orange\">orange</mark> <mark class=\"mint\">mint</mark> <mark class=\"blue\">blue</mark> words",
        "A <mark class=\"pink\">marked phrase that runs long enough to wrap onto the second line</mark> of the paragraph",
        "- Item with <mark class=\"orange\">a marked part</mark>",
        "- [x] Done item <mark class=\"mint\">marked</mark> too",
        "> Quote with <mark class=\"blue\">marked words</mark> inside",
        "Link <mark class=\"pink\">[under the marker](https://example.com) and `code` too</mark> end",
        "| Cell | Other |",
        "| --- | --- |",
        "| a <mark class=\"pink\">marked</mark> cell | <mark class=\"blue\">[link](https://example.com)</mark> `x` |",
        "Plain closing line",
    ).joinToString("\n")

    private fun shots(name: String, classic: Boolean, mode: ThemeMode, palette: ThemePalette = ThemePalette.Default) {
        skin(classic, mode, palette)
        val e = openNote("shot-$name", body)
        shot("design-$name-1-reading")
        focusFirstLine(e)
        selectWord(e, "pink")
        pressHighlight()
        d.settle(600)
        shot("design-$name-2-card-pink-selection")
        choose(HighlightColor.Blue, "$name: blue")
        d.settle(600)
        shot("design-$name-3-recolored-selected")
        d.log("design $name: ${md(e).lines()[1]}")
    }

    @Test fun tesseraLightWarm() = shots("tessera-light-warm", false, ThemeMode.LIGHT, ThemePalette.WARM)
    @Test fun tesseraLightNeutral() = shots("tessera-light-neutral", false, ThemeMode.LIGHT, ThemePalette.NEUTRAL)
    @Test fun tesseraLightSlate() = shots("tessera-light-slate", false, ThemeMode.LIGHT, ThemePalette.SLATE)
    @Test fun tesseraLightSage() = shots("tessera-light-sage", false, ThemeMode.LIGHT, ThemePalette.SAGE)
    @Test fun tesseraDarkWarm() = shots("tessera-dark-warm", false, ThemeMode.DARK, ThemePalette.WARM)
    @Test fun tesseraDarkNeutral() = shots("tessera-dark-neutral", false, ThemeMode.DARK, ThemePalette.NEUTRAL)
    @Test fun tesseraDarkSlate() = shots("tessera-dark-slate", false, ThemeMode.DARK, ThemePalette.SLATE)
    @Test fun tesseraDarkSage() = shots("tessera-dark-sage", false, ThemeMode.DARK, ThemePalette.SAGE)
    @Test fun classicLight() = shots("classic-light", true, ThemeMode.LIGHT)
    @Test fun classicDark() = shots("classic-dark", true, ThemeMode.DARK)

    private fun withFontScale(block: () -> Unit) {
        d.shell("settings put system font_scale 1.3")
        try { block() } finally { d.shell("settings put system font_scale 1.0") }
    }

    @Test fun tesseraLightFont13() = withFontScale { shots("tessera-light-font13", false, ThemeMode.LIGHT) }
    @Test fun classicDarkFont13() = withFontScale { shots("classic-dark-font13", true, ThemeMode.DARK) }

    private fun sixDotsAt360dp(name: String, classic: Boolean, mode: ThemeMode) {
        d.shell("wm size 1080x2400")
        d.shell("settings put system font_scale 1.3")
        d.settle(4_000)
        try {
            skin(classic, mode)
            val e = openNote("r8-$name", "Hello world here")
            assertEquals("R8: the window is 360dp wide", 360, d.ui { (e.rootView.width / e.resources.displayMetrics.density).roundToInt() })
            focusFirstLine(e)
            selectWord(e, "world")
            pressHighlight()
            d.settle(600)
            shot("design-r8-$name")
            val card = d.byTag(UiTestTags.PopupCard).first().bounds
            val dots = (listOf<HighlightColor?>(null) + HighlightColor.entries).map { dot(it) }
            d.log("R8 $name: card $card, dots ${dots.map { "${it.desc} ${it.bounds}" }}")
            val size = dots.maxOf { it.bounds.width() }
            dots.forEach {
                assertTrue("R8 $name: \"${it.desc}\" is whole: ${it.bounds}, full width $size", it.bounds.width() == size && it.bounds.height() >= size)
                assertTrue("R8 $name: \"${it.desc}\" is inside the card $card and the screen: ${it.bounds}", card.contains(it.bounds) && it.bounds.right <= d.screenWidth())
            }
        } finally {
            d.shell("settings put system font_scale 1.0")
            d.shell("wm size reset")
        }
    }

    @Test fun sixDotsAt360dpFont13Tessera() = sixDotsAt360dp("tessera-light", false, ThemeMode.LIGHT)
    @Test fun sixDotsAt360dpFont13Classic() = sixDotsAt360dp("classic-dark", true, ThemeMode.DARK)

    @Test
    fun theListPreviewAndTheSearchShowTheTextWithoutMarkup() {
        skin(classic = false)
        note("shot-list", "Marked note", body = "Search <mark class=\"pink\">findme</mark> word and <mark class=\"blue\">more</mark> text")
        note("shot-other", "Other", body = "Nothing here")
        d.launch()
        val card = d.await("the card") { d.card("shot-list") }
        val texts = d.nodes().filter { card.bounds.contains(it.bounds) && it.text.isNotEmpty() }.map { it.text }
        d.log("list card texts: $texts")
        shot("design-list-preview")
        assertTrue("the preview shows the colored words: $texts", texts.any { it.contains("findme") })
        assertFalse("the preview has no markup: $texts", texts.any { it.contains("<mark") || it.contains("class=") })
        val label = s(R.string.search_hint)
        d.tap(d.await("the search entry") { d.nodes().firstOrNull { (it.text == label || it.desc == label) && d.onScreen(it) && !it.inCard } })
        d.settle(800)
        d.type("findme")
        d.awaitTrue("the search finds the note by the colored word") { d.card("shot-list") != null && d.card("shot-other") == null }
        shot("design-search-findme")
        d.clearField(10)
        d.type("pink")
        d.settle(1_500)
        shot("design-search-pink")
        d.log("search \"pink\": marked note ${d.card("shot-list") != null}, other ${d.card("shot-other") != null}")
        assertTrue("\"pink\" (only in the markup) does not find the note", d.card("shot-list") == null)
    }
}
