package app.tessera.core.ui.tessera

import app.tessera.core.preferences.ThemePalette
import app.tessera.ui.notes.hex
import app.tessera.ui.notes.mode
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionCardDesignShotsDeviceTest : SuggestionCardDeviceTest() {
    private data class Look(val classic: Boolean, val dark: Boolean, val palette: ThemePalette) {
        val label: String get() = (if (classic) "classic" else "tessera-${palette.name.lowercase()}") + if (dark) "-dark" else "-light"
    }

    @Test
    fun designCardInEveryLook() {
        val looks = ThemePalette.entries.flatMap { p -> listOf(false, true).map { Look(classic = false, dark = it, palette = p) } } +
            listOf(false, true).map { Look(classic = true, dark = it, palette = ThemePalette.WARM) }
        val failed = mutableListOf<String>()
        looks.forEach { look ->
            runCatching {
                openSheet(classic = look.classic, dark = look.dark, palette = look.palette)
                focusField()
                d.typeKeys("b")
                val card = awaitCardStill("design ${look.label}: «b»")
                d.settle(400)
                val shot = d.screenshot()
                val cardFill = shot.mode(card)
                val field = d.fieldNode()?.bounds
                d.shotTo("design-${look.label}")
                suggestFact(
                    name,
                    "design ${look.label}: card $card fill ${hex(cardFill)} sheet ${hex(f.sheetColor)} field $field rows ${d.suggestionRows().map { it.first }}",
                )
            }.onFailure { failed += "${look.label}: $it" }
            d.ui { f.close() }
            d.settle(800)
        }
        assertTrue("design shots failed for: $failed", failed.isEmpty())
    }
}
