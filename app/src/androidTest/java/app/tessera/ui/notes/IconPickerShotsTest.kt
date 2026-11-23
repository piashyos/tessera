package app.tessera.ui.notes

import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.UiTestTags
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test

/**
 * Screens of the appearance popup's icon picker and of "Add tag" for the QA report (spec 2026-11-20-links-and-icon-picker §6; there is no
 * mockup) — not assertions: the new folder popup (Icons tab, top and the end of the grid), the tag popup (Emoji tab, three categories),
 * "Add tag" in the editor; light and dark, the four palettes, font ×1.3. Grain and the live background on, as the user sees the app.
 *
 * Run in the mockup's frame (`wm size 1125x2436`, `wm density 480` = 375×812 dp), set and reset around the run with adb.
 * Shots go to [AppearanceDevice.ShotDir] on the device, named `lip-*` (`adb pull` them).
 */
@HiltAndroidTest
class IconPickerShotsTest : AppearanceAppTest() {

    private fun seed() {
        folder("f-garden", "Garden", color = "green", icon = "lucide:leaf")
        folder("f-trips", "Trips", color = "blue", icon = "emoji:✈️")
        note("n-3", "Packing list", tags = listOf("travel", "todo"), folder = "f-trips", body = "Passport, charger, sunscreen")
        note("n-2", "Tomato seedlings", tags = listOf("garden"), folder = "f-garden", body = "Water every two days")
        note("n-1", "Reading list", tags = listOf("ideas"), body = "Three books for the winter")
        tagStyle("garden", "green", "emoji:🌱") // 🌱, "Animals & nature"
        tagStyle("travel", "orange", "lucide:plane")
        tagStyle("ideas", "purple", "lucide:lightbulb")
    }

    private fun launch(mode: ThemeMode, palette: ThemePalette = ThemePalette.Default) {
        theme(mode, palette, grain = true, gradient = true)
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        showTagRow("garden")
    }

    @Test
    fun light() = everything("light", ThemeMode.LIGHT)

    @Test
    fun dark() = everything("dark", ThemeMode.DARK)

    private fun everything(t: String, mode: ThemeMode) {
        seed()
        launch(mode)
        tagPopupEmoji("lip-shot-$t", categories = listOf(R.string.emoji_category_food, R.string.emoji_category_symbols))
        newFolderPopup("lip-shot-$t", keyboard = true)
        addTag("lip-shot-$t")
    }

    @Test
    fun paletteWarm() = palette(ThemePalette.WARM)

    @Test
    fun paletteNeutral() = palette(ThemePalette.NEUTRAL)

    @Test
    fun paletteSlate() = palette(ThemePalette.SLATE)

    @Test
    fun paletteSage() = palette(ThemePalette.SAGE)

    private fun palette(palette: ThemePalette) {
        seed()
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val name = "lip-palette-${palette.name.lowercase()}-${mode.name.lowercase()}"
            launch(mode, palette)
            tagPopupEmoji(name, categories = emptyList())
            newFolderPopup(name, keyboard = false)
            d.close()
        }
    }

    @Test
    fun fontScale130() {
        seed()
        try {
            d.shell("settings put system font_scale 1.3")
            launch(ThemeMode.LIGHT)
            tagPopupEmoji("lip-font130", categories = listOf(R.string.emoji_category_food))
            newFolderPopup("lip-font130", keyboard = true)
            addTag("lip-font130")
        } finally {
            d.close()
            d.shell("settings put system font_scale 1.0")
        }
    }

    // ------------------------------------------------------------------ the states

    /** #garden (🌱): opens on the Emoji tab, "Animals & nature"; then [categories]; then scrolled to the preview. */
    private fun tagPopupEmoji(name: String, categories: List<Int>) {
        d.longPress(chip("garden")!!)
        d.await("the tag popup") { d.nodes().firstOrNull { it.inPopup && it.text == "#garden" } }
        d.settle(800)
        d.save("$name-tag-emoji")
        logRow(name)
        for (label in categories) {
            val slot = d.descs(s(label)).singleOrNull { it.inPopup } ?: error("no category ${s(label)}")
            val card = d.byTag(UiTestTags.PopupCard).first().bounds
            if (slot.bounds.left < card.left || slot.bounds.right > card.right) {
                d.log("$name: the slot ${s(label)} ${slot.bounds} is outside the card $card — not tapped")
                continue
            }
            d.tap(slot)
            d.save("$name-tag-emoji-${s(label).substringBefore(' ').lowercase()}")
        }
        revealInPopup("the tag preview") { d.nodes().lastOrNull { it.inPopup && it.text == "garden" } }
        d.save("$name-tag-emoji-scrolled")
        d.back()
        d.awaitTrue("the popup closed") { !d.popupOpen() }
    }

    /** "Create folder" in the drawer: the Icons tab at the top and scrolled to the end of the grid. */
    private fun newFolderPopup(name: String, keyboard: Boolean) {
        openDrawer()
        d.tap(d.descs(s(R.string.folders_create)).first { d.onScreen(it) })
        d.await("the new folder popup") { d.nodes().firstOrNull { it.inPopup && it.text == s(R.string.folders_new) } }
        d.settle(800)
        d.save("$name-folder-icons-top")
        revealInPopup("the last icon") { d.descs(s(R.string.icon_sparkles)).singleOrNull { it.inPopup } }
        d.save("$name-folder-icons-end")
        if (keyboard) {
            d.back()
            d.awaitTrue("the popup closed") { !d.popupOpen() }
            d.tap(d.descs(s(R.string.folders_create)).first { d.onScreen(it) })
            d.await("the new folder popup") { d.nodes().firstOrNull { it.inPopup && it.text == s(R.string.folders_new) } }
            d.tap(nameField())
            d.awaitIme()
            d.save("$name-folder-keyboard")
            keyboardDown()
        }
        d.back()
        d.awaitTrue("the popup closed") { !d.popupOpen() }
        // Back with the drawer open leaves the app (TesseraDrawerShell has no back handling): the drawer is closed by a tap on its scrim
        d.tap(d.screenWidth() - d.dp(24f), d.screenHeight() / 2)
        d.awaitTrue("the drawer closed") { !drawerOpen() }
    }

    /** The editor of "Reading list" → "Add tag": the popup, then a tag typed with the keyboard up. */
    private fun addTag(name: String) {
        d.tap(d.await("the card of Reading list") { d.card("n-1") })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        d.settle(1_000)
        keyboardDown()
        d.tap(d.descs(s(R.string.editor_add_tag)).first { d.onScreen(it) && !it.inPopup })
        d.await("the Add tag popup") { d.nodes().firstOrNull { it.inPopup && it.editable } }
        d.settle(800)
        d.save("$name-add-tag")
        d.tap(d.nodes().single { it.inPopup && it.editable })
        d.awaitIme()
        d.type("urgent")
        d.awaitTrue("the tag typed") { d.nodes().single { it.inPopup && it.editable }.text == "urgent" }
        d.save("$name-add-tag-typed")
    }

    /** Where the category row's slots are against the card (the row scrolls when it is wider). */
    private fun logRow(name: String) {
        val card = d.byTag(UiTestTags.PopupCard).first().bounds
        val slots = d.nodes().filter { it.inPopup && it.selected != null && it.bounds.width() in d.dp(39f)..d.dp(41f) && it.bounds.top > card.top }
        d.log("$name: window ${d.screenWidth()}x${d.screenHeight()}, card $card, 40 dp slots: ${slots.joinToString { "${it.desc} ${it.bounds.left}..${it.bounds.right}" }}")
    }
}
