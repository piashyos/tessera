package app.tessera.ui.notes

import android.graphics.Color
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.data.local.entity.NoteEntity
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class SectionBackAppTest : AppearanceAppTest() {

    private var classic = false
    private var at = System.currentTimeMillis() - 600_000

    @After
    fun classicOff() {
        runBlocking { prefs.setClassicMaterial(false) }
    }

    private fun design(classicMaterial: Boolean, mode: ThemeMode = ThemeMode.LIGHT) {
        classic = classicMaterial
        theme(mode)
        runBlocking { prefs.setClassicMaterial(classicMaterial) }
    }

    private data class Section(val label: String, val open: () -> Unit, val only: String?)

    @Test
    fun backFromEverySectionGoesToAllNotesTessera() = everySectionBack(classicMaterial = false, ThemeMode.LIGHT)

    @Test
    fun backFromEverySectionGoesToAllNotesClassic() = everySectionBack(classicMaterial = true, ThemeMode.DARK)

    @Test
    fun backFromEmptySectionsGoesToAllNotes() {
        design(classicMaterial = false)
        folder("f-spare", "Spare")
        d.launch()
        val sections = listOf(
            Section(s(R.string.drawer_pinned), { openSystem(R.string.drawer_pinned) }, null),
            Section(s(R.string.notes_archive), { openSystem(R.string.notes_archive) }, null),
            Section(s(R.string.drawer_trash), { openSystem(R.string.drawer_trash) }, null),
            Section("Spare", { openFolder("Spare") }, null),
        )
        sections.forEach { section ->
            section.open()
            d.awaitTrue("the empty section ${section.label}") { header(section.label) }
            d.save("section-back-empty-${section.label.lowercase()}-before")
            d.back()
            d.awaitTrue("back from the empty ${section.label}: All Notes", 8_000) { atAllNotes(probe = null) }
            d.save("section-back-empty-${section.label.lowercase()}-after")
            assertDrawerMarksAllNotes(section.label)
        }
    }

    @Test
    fun backInAllNotesLeavesTheApp() {
        design(classicMaterial = false)
        seed()
        d.launch()
        assertTrue("start: All Notes", atAllNotes())
        val activity = d.activity() ?: error("no resumed activity")
        d.back()
        d.awaitTrue("back in All Notes: the app leaves the screen", 8_000) { d.activity() == null }
        val stage = d.ui { ActivityLifecycleMonitorRegistry.getInstance().getLifecycleStageOf(activity) }
        val finishing = d.ui { activity.isFinishing }
        d.log("after back in All Notes: stage $stage, finishing $finishing")
        assertTrue("after back in All Notes the activity is not resumed (stage $stage)", stage.name != "RESUMED")
    }

    @Test
    fun searchTagAndFolderEndWithTheSearchFromAllNotesTessera() = searchFromAllNotes(classicMaterial = false)

    @Test
    fun searchTagAndFolderEndWithTheSearchFromAllNotesClassic() = searchFromAllNotes(classicMaterial = true)

    @Test
    fun searchFromAFolderReturnsToThatFolder() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }
        openSearch()
        pickTag("urgent")
        pickFolder("Home")
        d.awaitTrue("the search shows only Home's tagged note") { d.card("n-home") != null && d.card("n-work") == null }
        d.save("section-back-search-in-work")
        closeSearchWithBack()
        d.awaitTrue("after the search: back in Work, untagged notes too", 8_000) {
            inSection("Work", "n-work") && d.card("n-work-tag") != null && d.card("n-home") == null
        }
        d.save("section-back-search-in-work-closed")
        d.back()
        d.awaitTrue("then back: All Notes", 8_000) { atAllNotes() }
    }

    @Test
    fun searchFromTheTrashReturnsToTheTrash() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openSystem(R.string.drawer_trash)
        d.awaitTrue("in Trash") { inSection(s(R.string.drawer_trash), "n-trash") }
        openSearch()
        pickFolder("Home")
        d.awaitTrue("the search filter is Home") { filterValue("Home") }
        closeSearchWithBack()
        d.awaitTrue("after the search: back in Trash", 8_000) { inSection(s(R.string.drawer_trash), "n-trash") }
        d.back()
        d.awaitTrue("then back: All Notes", 8_000) { atAllNotes() }
    }

    @Test
    fun selectionMadeInTheSearchEndsWithTheSearch() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openSearch()
        pickTag("urgent")
        d.awaitTrue("the search shows the tagged notes") { d.card("n-home") != null && d.card("n-plain") == null }
        select("n-home")
        closeSearchWithBack()
        d.awaitTrue("after the search: All Notes without a selection", 8_000) { atAllNotes() }
        assertFalse(
            "no selection after the search closed: ${d.visibleTexts()}",
            d.texts(ctx.getString(R.string.notes_selection_count, 1)).any { d.onScreen(it) },
        )
    }

    @Test
    fun backTakesTheSelectionTheSearchAndTheDrawerFirstInAFolder() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }

        select("n-work")
        d.save("section-back-selection-in-work")
        d.back()
        d.awaitTrue("back takes the selection, the list stays in Work", 8_000) {
            inSection("Work", "n-work") && d.texts(ctx.getString(R.string.notes_selection_count, 1)).none { d.onScreen(it) }
        }

        openSearch()
        closeSearchWithBack()
        d.awaitTrue("back takes the search, the list stays in Work", 8_000) { inSection("Work", "n-work") }

        openDrawer()
        d.back()
        d.awaitTrue("back takes the drawer, the list stays in Work", 8_000) { !drawerOpen() && inSection("Work", "n-work") }

        d.back()
        d.awaitTrue("the next back: All Notes", 8_000) { atAllNotes() }
    }

    private fun everySectionBack(classicMaterial: Boolean, mode: ThemeMode) {
        design(classicMaterial, mode)
        seed()
        d.launch()
        val name = if (classicMaterial) "classic" else "tessera"
        assertTrue("start: All Notes", atAllNotes())
        val sections = listOf(
            Section(s(R.string.drawer_pinned), { openSystem(R.string.drawer_pinned) }, "n-pinned"),
            Section(s(R.string.notes_archive), { openSystem(R.string.notes_archive) }, "n-archive"),
            Section(s(R.string.drawer_trash), { openSystem(R.string.drawer_trash) }, "n-trash"),
            Section(s(R.string.drawer_shared), { openSystem(R.string.drawer_shared) }, "n-shared"),
            Section("Work", { openFolder("Work") }, "n-work"),
            Section("Drafts", { openFolder("Drafts") }, "n-draft"),
        )
        sections.forEach { section ->
            section.open()
            d.awaitTrue("in ${section.label}") { inSection(section.label, section.only!!) }
            d.save("section-back-$name-${section.label.lowercase()}-before")
            d.back()
            d.awaitTrue("back from ${section.label}: All Notes", 8_000) { atAllNotes() }
            d.save("section-back-$name-${section.label.lowercase()}-after")
            assertDrawerMarksAllNotes(section.label)
        }
    }

    private fun searchFromAllNotes(classicMaterial: Boolean) {
        design(classicMaterial)
        seed()
        d.launch()
        val name = if (classicMaterial) "classic" else "tessera"
        assertTrue("start: All Notes", atAllNotes())
        openSearch()
        pickTag("urgent")
        pickFolder("Home")
        d.awaitTrue("the search shows only Home's tagged note") { d.card("n-home") != null && d.card("n-plain") == null }
        d.save("section-back-search-$name-filters")
        closeSearchWithBack()
        d.awaitTrue("after the search: All Notes with every note", 8_000) {
            atAllNotes() && d.card("n-work") != null && d.card("n-home") != null
        }
        d.save("section-back-search-$name-closed")

        openDrawer()
        assertEquals("the drawer marks All Notes after the search", listOf(s(R.string.folders_all_notes)), marked())
        d.tap(row(s(R.string.folders_all_notes)))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
        d.awaitTrue("All Notes from the drawer: no tag filter", 8_000) { atAllNotes() && d.card("n-work") != null }

        openFolder("Work")
        d.awaitTrue("Work from the drawer: its untagged note too", 8_000) {
            inSection("Work", "n-work") && d.card("n-work-tag") != null
        }
        d.save("section-back-search-$name-work-after")
    }

    private fun seed() {
        folder("f-work", "Work")
        folder("f-home", "Home")
        folder("f-drafts", "Drafts", parent = "f-work")
        runBlocking {
            noteDao.upsert(entity("n-pinned", "Pinned note", pinned = true))
            noteDao.upsert(entity("n-archive", "Archived note", archived = true))
            noteDao.upsert(entity("n-trash", "Trashed note", deleted = true))
            noteDao.upsert(entity("n-shared", "Shared note", shared = true))
        }
        note("n-draft", "Draft idea", folder = "f-drafts")
        note("n-work", "Work plan", folder = "f-work")
        note("n-work-tag", "Work urgent", tags = listOf("urgent"), folder = "f-work")
        note("n-home", "Home urgent", tags = listOf("urgent"), folder = "f-home")
        note("n-plain", "Plain note")
    }

    private fun entity(id: String, title: String, pinned: Boolean = false, archived: Boolean = false, deleted: Boolean = false, shared: Boolean = false) =
        (at++).let { t ->
            NoteEntity(
                id = id, title = title, content = "Body of $title", isPinned = pinned, createdAt = t, updatedAt = t,
                deletedAt = if (deleted) t else null, syncedAt = t, ownerId = null, isArchived = archived,
                shareState = if (shared) NoteEntity.SHARE_STATE_SHARED else NoteEntity.SHARE_STATE_PRIVATE,
                myRole = if (shared) "OWNER" else null,
            )
        }

    private fun header(label: String) = d.texts(label).any { d.onScreen(it) && !it.inCard && !it.inPopup }

    private fun atAllNotes(probe: String? = "n-plain"): Boolean {
        if (d.activity() == null || drawerOpen()) return false
        val top = if (classic) header(s(R.string.search_hint)) else header(s(R.string.notes_all_notes))
        return top && (probe == null || d.card(probe) != null)
    }

    private fun inSection(label: String, only: String) =
        d.activity() != null && !drawerOpen() && header(label) && d.card(only) != null && d.card("n-plain") == null

    private fun row(label: String): UiNode =
        d.byTag(TesseraDrawerItemTags.row(label)).firstOrNull { d.onScreen(it) }
            ?: folderRowLabel(label)
            ?: error("no drawer row \"$label\": ${d.visibleTexts()}")

    private fun openSystem(label: Int) {
        openDrawer()
        d.tap(row(s(label)))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
    }

    private fun openFolder(name: String) {
        openDrawer()
        d.tap(row(name))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
    }

    private fun openSearch() {
        val label = s(R.string.search_hint)
        d.tap(d.await("the search entry") { d.nodes().firstOrNull { (it.text == label || it.desc == label) && d.onScreen(it) && !it.inCard } })
        d.awaitTrue("the search open") { filterRowShown() }
        keyboardDown()
    }

    private fun filterRowShown() = d.texts(s(R.string.search_filter_folder)).any { d.onScreen(it) }

    private fun filterValue(value: String) = d.texts(value).any { d.onScreen(it) && !it.inCard && !it.inPopup }

    private fun pickTag(tag: String) {
        d.tap(d.texts(s(R.string.search_filter_tag)).first { d.onScreen(it) })
        val option = d.await("the tag option #$tag") { d.nodes().firstOrNull { it.inPopup && it.text == "#$tag" && d.onScreen(it) } }
        d.settle(400)
        d.tap(option)
        d.awaitTrue("the tag picker closed, the filter is #$tag") { !d.popupOpen() && filterValue("#$tag") }
    }

    private fun pickFolder(name: String) {
        d.tap(d.texts(s(R.string.search_filter_folder)).first { d.onScreen(it) })
        val option = d.await("the folder option $name") { d.nodes().firstOrNull { it.inPopup && it.text == name && d.onScreen(it) } }
        d.settle(400)
        d.tap(option)
        d.awaitTrue("the folder picker closed, the filter is $name") { !d.popupOpen() && filterValue(name) }
    }

    private fun closeSearchWithBack() {
        keyboardDown()
        d.back()
        d.awaitTrue("the search closed", 8_000) { !filterRowShown() }
    }

    private fun select(id: String) {
        d.longPress(d.await("the card $id") { d.card(id)?.takeIf { d.onScreen(it) } })
        val select = d.await("Select in the note's actions") { d.texts(s(R.string.note_action_select)).firstOrNull { d.onScreen(it) } }
        d.settle(400)
        d.tap(select)
        d.awaitTrue("selection mode") {
            d.nodes().any { it.text == ctx.getString(R.string.notes_selection_count, 1) } && !d.popupOpen()
        }
    }

    private fun assertDrawerMarksAllNotes(from: String) {
        openDrawer()
        d.save("section-back-drawer-after-${from.lowercase()}")
        assertEquals("after back from $from the drawer marks All Notes", listOf(s(R.string.folders_all_notes)), marked())
        d.back()
        d.awaitTrue("back closes the drawer, the list stays on All Notes", 8_000) { !drawerOpen() && atAllNotes(probe = null) }
    }

    private fun marked(): List<String> {
        val system = listOf(R.string.folders_all_notes, R.string.drawer_pinned, R.string.notes_archive, R.string.drawer_trash, R.string.drawer_shared)
            .map(::s)
            .filter { label -> d.byTag(TesseraDrawerItemTags.row(label)).any { d.onScreen(it) } }
        val folders = listOf("Work", "Home", "Drafts", "Spare").filter { folderRowLabel(it) != null }
        val labels = system + folders
        if (classic) {
            return labels.filter { label -> row(label).selected == true }
        }
        val shot = d.screenshot()
        val px = labels.associateWith { label ->
            val r = row(label).bounds
            val inset = if (label in system) d.dp(12f) else d.dp(6f)
            shot.getPixel(r.right - inset, r.centerY())
        }
        val sheet = px.values.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
        d.log("drawer rows' right ends: ${px.mapValues { hex(it.value) }}, the sheet ${hex(sheet)}")
        return px.filter { (_, c) -> step(c, sheet) > 2 }.keys.toList()
    }

    private fun step(a: Int, b: Int) =
        maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
}
