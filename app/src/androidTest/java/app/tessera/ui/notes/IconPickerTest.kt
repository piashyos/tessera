package app.tessera.ui.notes

import android.graphics.Rect
import app.tessera.R
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.tessera.EmojiCatalog
import app.tessera.core.ui.tessera.availableEmojiCategories
import app.tessera.core.ui.tessera.emojiMatches
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.paletteColors
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The icon picker of the tag/folder appearance popup (spec 2026-11-20-links-and-icon-picker §6), on the device, the way the user meets it:
 * - an emoji picked on the Emoji tab is stored as `emoji:…` and shows in the folder's drawer row (the tag chip: [TagFolderAppearanceTest]);
 * - an icon of the extended Lucide set is stored as `lucide:<key>` and drawn on the tag chip and in the folder row;
 * - "No icon" clears an emoji (Emoji tab) and a Lucide icon (Icons tab);
 * - the popup opens on the tab and the category of the stored icon: `emoji:✈` (an older version, no U+FE0F) and `emoji:✈️` both open
 *   on "Travel & places" with the plane selected, and Save without touching the icon hands the stored string back unchanged;
 * - a stored emoji the set does not have is the selected cell right after "No icon", in every category;
 * - the category row and the grid show exactly what the device font draws (`Paint.hasGlyph`), in the spec's sizes and colours;
 * - "Add tag" in the editor: the new input field takes typed text and adds the tag.
 *
 * Emoji are written as escapes: an editor silently adds or drops U+FE0F, and the two plane cases would become one.
 * The tests run in the light theme of the default palette, grain and the live background off (pixels are compared).
 */
@HiltAndroidTest
class IconPickerTest : AppearanceAppTest() {
    private val dark = false
    private val scheme = paletteColors(ThemePalette.Default, dark)

    // ------------------------------------------------------------------ emoji → folder row

    @Test
    fun anEmojiPickedForANewFolderIsStoredAndShowsInItsDrawerRow() {
        d.launch()
        openDrawer()
        d.tap(d.descs(s(R.string.folders_create)).first { d.onScreen(it) })
        d.await("the new folder popup") { d.nodes().firstOrNull { it.inPopup && it.text == s(R.string.folders_new) } }
        d.settle(500)
        measureNameField("new folder")
        assertTrue("a new folder opens on the Icons tab", tabSelected(s(R.string.appearance_tab_icons)))
        assertTrue("…with \"No icon\" selected", noIconCell().selected == true)

        d.tap(nameField())
        d.awaitIme()
        d.type("Trips")
        d.awaitTrue("the name typed") { nameField().text == "Trips" }
        keyboardDown()

        d.tap(revealInPopup("the Emoji tab") { d.texts(s(R.string.appearance_emoji)).singleOrNull { it.inPopup } })
        assertTrue("the Emoji tab is on", tabSelected(s(R.string.appearance_emoji)))
        d.tap(revealInPopup("the Travel category") { categorySlot(R.string.emoji_category_travel) })
        assertEquals("Travel is the picked category", true, categorySlot(R.string.emoji_category_travel)?.selected)
        d.tap(revealInPopup("the plane") { planeCells().singleOrNull() })
        assertEquals("the plane is selected", true, planeCells().single().selected)
        assertEquals("\"No icon\" is not", false, noIconCell().selected)
        d.save("lip-folder-new-emoji-picked")
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }

        val stored = folderIconByName("Trips")
        d.log("new folder Trips stored icon ${stored?.let(::codePoints)}")
        assertNotNull("the folder is stored with an icon", stored)
        assertTrue("stored as emoji:… ($stored)", stored!!.startsWith("emoji:"))
        assertTrue("the stored emoji is the plane (${codePoints(stored)})", emojiMatches(stored.removePrefix("emoji:"), PlaneBare))

        val row = d.await("the drawer row Trips") { folderRowLabel("Trips") }
        val emoji = d.nodes().firstOrNull {
            emojiMatches(it.text, PlaneBare) && !it.inPopup && it.bounds.right <= row.bounds.left + 2 &&
                abs(it.bounds.centerY() - row.bounds.centerY()) < d.dp(10f)
        } ?: error("no plane before \"Trips\" in the drawer; on screen: ${d.visibleTexts()}")
        val shot = d.screenshot()
        val bg = shot.mode(Rect(row.bounds.right + d.dp(8f), row.bounds.top, row.bounds.right + d.dp(40f), row.bounds.bottom))
        val own = shot.count(emoji.bounds) { !near(it, bg, 24) }
        d.log("drawer Trips: emoji ${emoji.bounds}, row bg ${hex(bg)}, $own px not the background")
        d.save("lip-folder-new-emoji-drawer")
        assertTrue("the emoji is drawn left of \"Trips\" ($own px in ${emoji.bounds})", own >= 10)
    }

    // ------------------------------------------------------------------ a new Lucide icon → tag chip, folder row

    @Test
    fun anIconOfTheExtendedSetIsStoredAndDrawnOnTheTagChipAndInTheFolderRow() {
        note("n-launch", "Launch plan", tags = listOf("launch"))
        tagStyle("launch", "orange", null)
        folder("f-errands", "Errands", color = "green")
        d.launch()
        showTagRow("launch")

        d.longPress(chip("launch")!!)
        d.await("the popup of #launch") { d.nodes().firstOrNull { it.inPopup && it.text == "#launch" } }
        assertTrue("a tag without an icon opens on the Icons tab", tabSelected(s(R.string.appearance_tab_icons)))
        d.tap(revealInPopup("the rocket") { d.descs(s(R.string.icon_rocket)).singleOrNull { it.inPopup } })
        assertEquals("the rocket is selected", true, d.descs(s(R.string.icon_rocket)).single { it.inPopup }.selected)
        d.save("lip-tag-rocket-picked")
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }
        d.awaitTrue("#launch is stored with the rocket") { tagRow("launch")?.icon == "lucide:rocket" }
        assertEquals("the untouched colour stays", "orange", tagRow("launch")?.color)
        d.settle(800)
        assertLucideBefore("filter row", "launch", AccentColor.Orange.content(dark)) { !it.inCard && !it.inPopup }
        assertLucideBefore("card", "launch", AccentColor.Orange.content(dark)) { it.inCard }
        d.save("lip-tag-rocket-chip")

        // the last icon of the grid: the whole extended set is reachable by scrolling
        openDrawer()
        editFolder("Errands")
        val last = s(R.string.icon_sparkles)
        d.tap(revealInPopup("the last icon") { d.descs(last).singleOrNull { it.inPopup } })
        assertEquals("the last icon is selected", true, d.descs(last).single { it.inPopup }.selected)
        d.save("lip-folder-last-icon-picked")
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }
        assertEquals("lucide:sparkles", folderRow("f-errands")?.icon)
        val row = d.await("the drawer row") { folderRowLabel("Errands") }
        val strokes = d.screenshot().count(iconZone(row)) { near(it, AccentColor.Green.content(dark), 40) }
        d.log("drawer Errands: green strokes in ${iconZone(row)}: $strokes px")
        d.save("lip-folder-last-icon-drawer")
        assertTrue("the sparkles are drawn in green in the row ($strokes px)", strokes >= 8)
    }

    // ------------------------------------------------------------------ "No icon"

    @Test
    fun noIconClearsAnEmojiOnTheEmojiTabAndALucideIconOnTheIconsTab() {
        note("n-beta", "Blueberry", tags = listOf("beta"))
        tagStyle("beta", "blue", "emoji:$House")
        folder("f-garden", "Garden", color = "green", icon = "lucide:leaf")
        d.launch()
        showTagRow("beta")

        d.longPress(chip("beta")!!)
        d.await("the popup of #beta") { d.nodes().firstOrNull { it.inPopup && it.text == "#beta" } }
        assertTrue("an emoji icon opens the Emoji tab", tabSelected(s(R.string.appearance_emoji)))
        assertEquals("…on its category", true, categorySlot(R.string.emoji_category_travel)?.selected)
        assertEquals("…with it selected", true, d.descs(House).single { it.inPopup }.selected)
        d.tap(revealInPopup("No icon") { noIconCell() })
        assertEquals("\"No icon\" is selected", true, noIconCell().selected)
        assertEquals("the house is not", false, d.descs(House).single { it.inPopup }.selected)
        d.save("lip-tag-no-icon-emoji-tab")
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }
        d.awaitTrue("#beta is stored without an icon") { tagRow("beta")?.icon == null }
        assertEquals("the colour stays", "blue", tagRow("beta")?.color)
        d.awaitTrue("the chip reads \"#beta\" again") { chip("beta") != null && d.texts("#beta").any { !it.inCard && !it.inPopup && d.onScreen(it) } }

        openDrawer()
        val coreBefore = core(folderRowLabel("Garden")!!)
        editFolder("Garden")
        assertTrue("a Lucide icon opens the Icons tab", tabSelected(s(R.string.appearance_tab_icons)))
        assertEquals("…with the leaf selected", true, d.descs(s(R.string.icon_leaf)).single { it.inPopup }.selected)
        d.tap(revealInPopup("No icon") { noIconCell() })
        assertEquals("\"No icon\" is selected", true, noIconCell().selected)
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }
        assertNull("the folder is stored without an icon", folderRow("f-garden")?.icon)
        assertEquals("green", folderRow("f-garden")?.color)
        val coreAfter = core(d.await("the drawer row") { folderRowLabel("Garden") })
        d.log("drawer Garden: ink in the icon's middle before (leaf) $coreBefore, after $coreAfter")
        d.save("lip-folder-no-icon-drawer")
        assertTrue("after: the default filled folder (ink in its middle $coreAfter)", coreAfter >= 0.8)
    }

    // ------------------------------------------------------------------ U+FE0F

    @Test
    fun aPlaneStoredWithOrWithoutVs16OpensOnTravelSelectedAndSaveKeepsTheStoredString() {
        folder("f-vs16", "Flights", icon = "emoji:$PlaneVs16")
        folder("f-bare", "Old flights", icon = "emoji:$PlaneBare")
        d.launch()
        openDrawer()
        for ((id, name) in listOf("f-vs16" to "Flights", "f-bare" to "Old flights")) {
            val raw = folderRow(id)!!.icon!!
            editFolder(name)
            d.log("$name: stored ${codePoints(raw)}")
            assertTrue("$name: the Emoji tab is on", tabSelected(s(R.string.appearance_emoji)))
            val selectedCategories = categorySlots().filter { it.selected == true }.map { it.desc }
            assertEquals("$name: Travel is the only picked category", listOf(s(R.string.emoji_category_travel)), selectedCategories)
            val planes = planeCells()
            assertEquals("$name: one plane cell (no extra cell for the form without U+FE0F): ${planes.map { codePoints(it.desc) }}", 1, planes.size)
            assertEquals("$name: the plane is selected", true, planes.single().selected)
            val selectedCells = gridCells().filter { it.selected == true }
            assertEquals("$name: one selected cell", 1, selectedCells.size)
            d.save("lip-plane-${id.removePrefix("f-")}")
            tapPopupButton(s(R.string.folders_save))
            d.awaitTrue("Save closes the popup") { !d.popupOpen() }
            assertEquals("$name: Save without touching the icon keeps the stored string", raw, folderRow(id)?.icon)
        }
    }

    // ------------------------------------------------------------------ a stored emoji outside the set

    @Test
    fun aStoredEmojiOutsideTheSetIsTheSelectedCellAfterNoIconInEveryCategory() {
        assertTrue("the flamingo is not in the set", EmojiCatalog.none { c -> c.emojis.any { emojiMatches(it, Flamingo) } })
        note("n-pink", "Pink things", tags = listOf("pink"))
        tagStyle("pink", null, "emoji:$Flamingo")
        d.launch()
        showTagRow("pink")
        d.longPress(chip("pink")!!)
        d.await("the popup of #pink") { d.nodes().firstOrNull { it.inPopup && it.text == "#pink" } }
        assertTrue("the Emoji tab is on", tabSelected(s(R.string.appearance_emoji)))
        val shown = availableEmojiCategories()
        assertEquals("the first category is picked", true, categorySlot(shown.first().label)?.selected)
        for (category in listOf(shown.first(), shown[3])) {
            d.tap(revealInPopup("category ${s(category.label)}") { categorySlot(category.label) })
            val cells = gridCells()
            d.log("${s(category.label)}: first cells ${cells.take(4).map { codePoints(it.desc) }}")
            assertEquals("${s(category.label)}: \"No icon\" first", s(R.string.appearance_icon_none), cells[0].desc)
            assertEquals("${s(category.label)}: the stored flamingo second", Flamingo, cells[1].desc)
            assertEquals("${s(category.label)}: …selected", true, cells[1].selected)
            assertEquals("${s(category.label)}: then the category", category.emojis, cells.drop(2).map { it.desc })
        }
        d.save("lip-tag-emoji-outside-set")

        d.tap(revealInPopup("the pizza") { d.descs(Pizza).singleOrNull { it.inPopup } })
        d.log("after picking the pizza the flamingo cell is ${if (d.descs(Flamingo).any { it.inPopup }) "still there" else "gone"}")
        tapPopupButton(s(R.string.folders_save))
        d.awaitTrue("Save closes the popup") { !d.popupOpen() }
        d.awaitTrue("#pink is stored with the pizza") { tagRow("pink")?.icon == "emoji:$Pizza" }
    }

    // ------------------------------------------------------------------ the device font, sizes, colours

    @Test
    fun theCategoryRowAndTheGridShowWhatTheDeviceFontDrawsInTheSpecsSizes() {
        val shown = availableEmojiCategories()
        var raw = 0
        var kept = 0
        EmojiCatalog.forEach { c ->
            val k = shown.firstOrNull { it.label == c.label }?.emojis.orEmpty()
            raw += c.emojis.size
            kept += k.size
            val dropped = c.emojis - k.toSet()
            d.log("font filter ${s(c.label)}: ${c.emojis.size} in the set, ${k.size} drawn, dropped ${dropped.map(::codePoints)}")
        }
        d.log("font filter total: ${EmojiCatalog.size} categories / $raw emoji in the set, ${shown.size} categories / $kept emoji drawn by this device's font")
        assertEquals("all 8 categories are drawn by the device font", 8, shown.size)

        note("n-alpha", "Apricot", tags = listOf("alpha"))
        d.launch()
        showTagRow("alpha")
        d.longPress(chip("alpha")!!)
        d.await("the popup of #alpha") { d.nodes().firstOrNull { it.inPopup && it.text == "#alpha" } }
        d.tap(revealInPopup("the Emoji tab") { d.texts(s(R.string.appearance_emoji)).singleOrNull { it.inPopup } })
        val card = d.byTag(UiTestTags.PopupCard).first().bounds

        val slots = categorySlots()
        assertEquals("the row: one slot per drawn category, in order", shown.map { s(it.label) }, slots.map { it.desc })
        d.log("category row: card ${card.left}..${card.right}, slots ${slots.first().bounds.left}..${slots.last().bounds.right}")
        slots.forEach { assertSize("category slot ${it.desc}", it, 40f) }
        assertEquals("no emoji yet: the first category is picked", listOf(s(shown.first().label)), slots.filter { it.selected == true }.map { it.desc })

        shown.forEachIndexed { index, category ->
            d.tap(revealInPopup("category ${s(category.label)}") { categorySlot(category.label) })
            val slot = categorySlot(category.label)!!
            assertEquals("${s(category.label)} picked", true, slot.selected)
            val sample = d.nodes().firstOrNull { it.text == category.emojis.first() && slot.bounds.contains(it.bounds.centerX(), it.bounds.centerY()) }
            assertNotNull("${s(category.label)}: its sample ${category.emojis.first()} sits in the slot", sample)
            if (index == 0) d.log("category sample: slot ${slot.bounds}, sample text node ${sample!!.bounds} (${sample.bounds.width() / d.density} dp)")
            // the picked category sits on a secondaryContainer disc: the ring between the 22 dp sample and the 40 dp slot's edge
            val ring = Rect(slot.bounds.left + d.dp(2f), slot.bounds.centerY() - d.dp(2f), slot.bounds.left + d.dp(7f), slot.bounds.centerY() + d.dp(2f))
            val disc = d.screenshot().mode(ring)
            assertTrue("${s(category.label)}: the disc is secondaryContainer ${hex(scheme.secondaryContainer)}, found ${hex(disc)}", near(disc, scheme.secondaryContainer))
            val cells = gridCells()
            assertEquals("${s(category.label)}: the grid is \"No icon\" + what the font draws", listOf(s(R.string.appearance_icon_none)) + category.emojis, cells.map { it.desc })
            cells.forEach { assertSize("cell ${it.desc}", it, 44f) }
            if (index == 0) d.save("lip-categories-first")
        }
        // the slot of an unpicked category has no disc
        val first = categorySlot(shown.first().label)!!
        val ring = Rect(first.bounds.left + d.dp(2f), first.bounds.centerY() - d.dp(2f), first.bounds.left + d.dp(7f), first.bounds.centerY() + d.dp(2f))
        assertFalse("an unpicked category has no disc", near(d.screenshot().mode(ring), scheme.secondaryContainer))
    }

    // ------------------------------------------------------------------ "Add tag" in the editor

    @Test
    fun addTagInTheEditorTakesTypedTextInTheNewFieldAndAddsTheTag() {
        note("n-note", "Groceries", body = "Milk and bread")
        d.launch()
        d.tap(d.card("n-note")!!)
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        d.settle(1_000)
        keyboardDown()
        d.tap(d.descs(s(R.string.editor_add_tag)).first { d.onScreen(it) && !it.inPopup })
        d.await("the Add tag popup") { d.nodes().firstOrNull { it.inPopup && it.editable } }
        d.settle(500)
        measureNameField("add tag")
        d.save("lip-add-tag-popup")

        d.tap(d.nodes().single { it.inPopup && it.editable })
        d.awaitIme()
        d.type("urgent")
        d.awaitTrue("the tag typed") { d.nodes().single { it.inPopup && it.editable }.text == "urgent" }
        d.save("lip-add-tag-typed")
        val confirm = d.byTag(UiTestTags.AddTagConfirm).single()
        val ime = d.imeTop()
        if (ime != null && confirm.bounds.bottom > ime) keyboardDown()
        d.tap(d.byTag(UiTestTags.AddTagConfirm).single())
        d.awaitTrue("the popup closes") { !d.popupOpen() }
        d.awaitTrue("the tag is stored") { tagRow("urgent") != null }
        d.awaitTrue("the editor shows the tag") { d.texts("#urgent").any { UiTestTags.EditorRoot in it.tags && d.onScreen(it) } }
        d.save("lip-add-tag-added")
    }

    // ------------------------------------------------------------------ helpers

    /** The input field of the open popup (`TesseraInputField`, spec §6): at least 52 dp, `surfaceContainerHigh`, 16 dp corners. */
    private fun measureNameField(where: String) {
        val field = d.nodes().filter { it.inPopup && it.editable }.minByOrNull { it.bounds.top } ?: error("$where: no field")
        val shot = d.screenshot()
        val b = field.bounds
        // The text node may sit inside the field's padding: the field's own shape is found from its pixels, scanning out from its empty
        // right end (the text and the placeholder start on the left).
        val x0 = b.right - d.dp(6f)
        val y0 = b.centerY()
        val fill = shot.mode(Rect(x0 - d.dp(14f), y0 - d.dp(3f), x0, y0 + d.dp(3f)))
        d.log("$where field: text node $b, fill ${hex(fill)} (surfaceContainerHigh ${hex(scheme.surfaceContainerHigh)})")
        assertTrue("$where: the field is surfaceContainerHigh ${hex(scheme.surfaceContainerHigh)}, found ${hex(fill)}", near(fill, scheme.surfaceContainerHigh))
        fun isFill(x: Int, y: Int) = x in 0 until shot.width && y in 0 until shot.height && near(shot.getPixel(x, y), fill, 8)
        var right = x0
        while (isFill(right + 1, y0)) right++
        // top and bottom 20 dp in from the right edge: clear of the rounded corners
        val x1 = right - d.dp(20f)
        var top = y0
        while (isFill(x1, top - 1)) top--
        var bottom = y0
        while (isFill(x1, bottom + 1)) bottom++
        // the corner (of the fill): along the diagonal from the top-right, the first pixel of the fill lies at r·(1 − 1/√2)
        var step = 0
        while (step < d.dp(12f) && !isFill(right - step, top + step)) step++
        // the 1 dp outlineVariant border (spec §6, the user's decision of 2026-11-20) is inside the field's 52 dp: at most 1.5 dp of it
        // above and below the fill (outlineVariant is close to the dimmed backdrop, so the scan is bounded)
        fun isBorder(x: Int, y: Int) = x in 0 until shot.width && y in 0 until shot.height && near(shot.getPixel(x, y), scheme.outlineVariant, 40)
        val fillTop = top
        val maxBorder = d.dp(1.5f)
        var n = 0
        while (n < maxBorder && isBorder(x1, top - 1)) { top--; n++ }
        n = 0
        while (n < maxBorder && isBorder(x1, bottom + 1)) { bottom++; n++ }
        assertTrue("$where: the field has its 1 dp outlineVariant border ${hex(scheme.outlineVariant)}", top < fillTop)
        val heightDp = (bottom - top + 1) / d.density
        val radiusDp = step / (1 - 1 / Math.sqrt(2.0)) / d.density
        d.log("$where field: shape top $top, bottom $bottom, right $right: height ${"%.1f".format(heightDp)} dp, corner radius ≈ ${"%.1f".format(radiusDp)} dp")
        assertTrue("$where: the field is at least 52 dp high (${"%.1f".format(heightDp)} dp)", heightDp >= 51.5f)
        assertTrue("$where: the field's corners are 16 dp (≈ ${"%.1f".format(radiusDp)} dp)", abs(radiusDp - 16) <= 2.5)
    }

    private fun assertSize(what: String, n: UiNode, dp: Float) {
        assertTrue("$what: ${n.bounds.width() / d.density} × ${n.bounds.height() / d.density} dp, expected $dp", abs(n.bounds.width() - d.dp(dp)) <= 2 && abs(n.bounds.height() - d.dp(dp)) <= 2)
    }

    /** A tab chip of the icon section: the selectable node around its label. */
    private fun tabSelected(label: String): Boolean {
        val all = d.nodes()
        val text = all.firstOrNull { it.inPopup && it.text == label } ?: error("no tab \"$label\"")
        val chip = all.filter { it.inPopup && it.selected != null && it.bounds.contains(text.bounds) }.minByOrNull { it.bounds.width() * it.bounds.height() }
            ?: error("the tab \"$label\" is not selectable")
        return chip.selected == true
    }

    private val categoryLabels get() = EmojiCatalog.map { s(it.label) }.toSet()

    private fun categorySlots(): List<UiNode> = d.nodes().filter { it.inPopup && it.selected != null && it.desc in categoryLabels }.sortedBy { it.bounds.left }

    private fun categorySlot(label: Int): UiNode? = d.nodes().singleOrNull { it.inPopup && it.selected != null && it.desc == s(label) }

    private fun noIconCell(): UiNode = d.nodes().single { it.inPopup && it.selected != null && it.desc == s(R.string.appearance_icon_none) }

    /** The cells of the grid on screen, in reading order: "No icon", then emoji (each cell's label is its emoji). */
    private fun gridCells(): List<UiNode> {
        val none = noIconCell()
        return d.nodes().filter { it.inPopup && it.selected != null && it.desc.isNotEmpty() && it.bounds.top >= none.bounds.top - 2 && it.desc !in categoryLabels }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
    }

    private fun planeCells() = d.nodes().filter { it.inPopup && it.selected != null && emojiMatches(it.desc, PlaneBare) }

    private fun folderIconByName(name: String): String? =
        db.openHelper.readableDatabase.query("SELECT icon FROM folders WHERE name = ?", arrayOf(name)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    /** A Lucide icon in [ink] left of the tag's "name" label (no "#"). */
    private fun assertLucideBefore(place: String, tag: String, ink: androidx.compose.ui.graphics.Color, where: (UiNode) -> Boolean) {
        val all = d.nodes()
        assertTrue("$place: \"#$tag\" is still written", all.none { it.text == "#$tag" && where(it) && d.onScreen(it) })
        val label = all.firstOrNull { it.text == tag && where(it) && d.onScreen(it) } ?: error("$place: no \"$tag\"; on screen: ${d.visibleTexts()}")
        val zone = Rect(label.bounds.left - d.dp(22f), label.bounds.centerY() - d.dp(7f), label.bounds.left - 1, label.bounds.centerY() + d.dp(7f))
        val strokes = d.screenshot().count(zone) { near(it, ink, 40) }
        d.log("$place $tag: ${hex(ink)} in $zone: $strokes px")
        assertTrue("$place: a Lucide icon left of \"$tag\" ($strokes px in $zone)", strokes >= 8)
    }

    /** A drawer row's icon: 18 dp, 12 dp left of the name. */
    private fun iconZone(row: UiNode) =
        Rect(row.bounds.left - d.dp(32f), row.bounds.centerY() - d.dp(9f), row.bounds.left - d.dp(10f), row.bounds.centerY() + d.dp(9f))

    /** The share of a 3 dp square in the middle of the row's icon that is not the row's background (the default folder is filled). */
    private fun core(row: UiNode): Double {
        val shot = d.screenshot()
        val bg = shot.mode(iconZone(row))
        val cx = row.bounds.left - d.dp(21f)
        val h = d.dp(1.5f)
        val square = Rect(cx - h, row.bounds.centerY() - h, cx + h, row.bounds.centerY() + h)
        return shot.count(square) { !near(it, androidx.compose.ui.graphics.Color(bg), 24) }.toDouble() / (square.width() * square.height())
    }

    private fun near(a: Int, b: Int, tol: Int) = near(a, androidx.compose.ui.graphics.Color(b), tol)

    private fun codePoints(s: String) = s.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) }

    private companion object {
        const val PlaneBare = "✈"
        const val PlaneVs16 = "✈️"
        const val House = "🏠"
        const val Flamingo = "🦩"
        const val Pizza = "🍕"
    }
}
