package app.tessera.ui.notes

import app.tessera.R
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class SearchScopeAppTest : SectionBackHarness() {

    @Test
    fun searchOpensCleanFromAFolderWithAChipTessera() = searchOpensClean(classicMaterial = false)

    @Test
    fun searchOpensCleanFromAFolderWithAChipClassic() = searchOpensClean(classicMaterial = true)

    @Test
    fun aSearchFolderFromTheTrashGivesLiveActions() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openSystem(R.string.drawer_trash)
        d.awaitTrue("in Trash") { inSection(s(R.string.drawer_trash), "n-trash") }
        openSearch()
        pickFolder("Home")
        d.awaitTrue("the search shows Home's live notes") { d.card("n-home") != null && d.card("n-trash") == null }
        openActions("n-home")
        d.save("search-scope-trash-home-actions")
        assertNotNull("a live note found from the trash has Archive: ${d.visibleTexts()}", action(R.string.note_action_archive))
        assertNotNull("a live note found from the trash has Select: ${d.visibleTexts()}", action(R.string.note_action_select))
        assertNull("a live note found from the trash has no Restore: ${d.visibleTexts()}", action(R.string.note_action_restore))
        d.tap(action(R.string.note_action_delete)!!)
        d.awaitTrue("Delete moved the note to the trash", 8_000) { noteRow("n-home")?.deletedAt != null }
        assertNotNull("Delete of a live note found from the trash keeps the note in the trash, not erased", noteRow("n-home"))
    }

    @Test
    fun aTagOnlySearchFromTheTrashKeepsTrashActions() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openSystem(R.string.drawer_trash)
        d.awaitTrue("in Trash") { inSection(s(R.string.drawer_trash), "n-trash") }
        openSearch()
        pickTag("old")
        d.awaitTrue("the search shows the trashed note") { d.card("n-trash") != null && d.card("n-home") == null }
        openActions("n-trash")
        d.save("search-scope-trash-tag-actions")
        assertNotNull("a trashed note found by a tag has Restore: ${d.visibleTexts()}", action(R.string.note_action_restore))
        assertNull("a trashed note found by a tag has no Archive: ${d.visibleTexts()}", action(R.string.note_action_archive))
        assertNull("a trashed note found by a tag has no Select: ${d.visibleTexts()}", action(R.string.note_action_select))
        d.tap(action(R.string.note_action_restore)!!)
        d.awaitTrue("Restore took the note out of the trash", 8_000) { noteRow("n-trash")?.deletedAt == null }
    }

    @Test
    fun aTagOnlySearchFromTheTrashDeletesForever() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openSystem(R.string.drawer_trash)
        d.awaitTrue("in Trash") { inSection(s(R.string.drawer_trash), "n-trash") }
        openSearch()
        pickTag("old")
        d.awaitTrue("the search shows the trashed note") { d.card("n-trash") != null && d.card("n-home") == null }
        openActions("n-trash")
        assertNotNull("a trashed note found by a tag has Restore: ${d.visibleTexts()}", action(R.string.note_action_restore))
        d.tap(action(R.string.note_action_delete)!!)
        d.awaitTrue("Delete erased the trashed note", 8_000) { noteRow("n-trash") == null }
        d.save("search-scope-trash-tag-deleted")
    }

    @Test
    fun aDrawerMoveToTheTrashDropsTheSelection() {
        design(classicMaterial = false)
        seed()
        d.launch()
        assertTrue("start: All Notes", atAllNotes())
        select("n-plain")
        d.save("search-scope-selection-before-drawer")
        swipeDrawerOpen()
        assertTrue("the selection is still there with the drawer open: ${d.visibleTexts()}", selectionShown())
        d.tap(row(s(R.string.drawer_trash)))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
        d.awaitTrue("in Trash", 8_000) { inSection(s(R.string.drawer_trash), "n-trash") }
        d.save("search-scope-selection-after-trash")
        assertFalse("no selection after the drawer moved to the trash: ${d.visibleTexts()}", selectionShown())
    }

    @Test
    fun aChipIsDroppedWhenTheDrawerGoesToAnotherFolder() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }
        selectChip("urgent")
        d.awaitTrue("Work filtered by #urgent") { d.card("n-work-tag") != null && d.card("n-work") == null }
        openFolder("Home")
        d.awaitTrue("in Home with its untagged note", 8_000) { inSection("Home", "n-home-plain") && d.card("n-home") != null }
        d.save("search-scope-chip-home")
        assertFalse("the chip #urgent is not selected in Home", chipSelected("urgent"))
    }

    @Test
    fun aChipStaysWhenTheDrawerGoesToTheSameFolder() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }
        selectChip("urgent")
        d.awaitTrue("Work filtered by #urgent") { d.card("n-work-tag") != null && d.card("n-work") == null }
        openFolder("Work")
        d.settle(800)
        d.save("search-scope-chip-work-again")
        assertTrue("still in Work: ${d.visibleTexts()}", header("Work") && d.card("n-work-tag") != null)
        assertTrue("the chip #urgent stays selected", chipSelected("urgent"))
        assertNull("Work stays filtered by #urgent", d.card("n-work"))
    }

    @Test
    fun aChipIsDroppedByBackToAllNotes() {
        design(classicMaterial = false)
        seed()
        d.launch()
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }
        selectChip("urgent")
        d.awaitTrue("Work filtered by #urgent") { d.card("n-work-tag") != null && d.card("n-work") == null }
        d.back()
        d.awaitTrue("back: All Notes with its untagged note", 8_000) { atAllNotes() }
        d.save("search-scope-chip-back")
        assertFalse("the chip #urgent is not selected in All Notes", chipSelected("urgent"))
    }

    private fun searchOpensClean(classicMaterial: Boolean) {
        design(classicMaterial)
        seed()
        d.launch()
        val name = if (classicMaterial) "classic" else "tessera"
        openFolder("Work")
        d.awaitTrue("in Work") { inSection("Work", "n-work") }
        selectChip("urgent")
        d.awaitTrue("Work filtered by #urgent") { d.card("n-work-tag") != null && d.card("n-work") == null }
        openSearch()
        d.save("search-scope-clean-$name-open")
        assertEquals("the search folder: ${d.visibleTexts()}", s(R.string.search_filter_all_folders), filterRowValue(R.string.search_filter_folder))
        assertEquals("the search tag: ${d.visibleTexts()}", s(R.string.search_filter_none), filterRowValue(R.string.search_filter_tag))
        assertTrue(
            "no results, the suggestions are shown: ${d.visibleTexts()}",
            d.nodes().any { it.text.equals(s(R.string.search_popular_tags), ignoreCase = true) && d.onScreen(it) && !it.inCard },
        )
        closeSearchWithBack()
        d.awaitTrue("after the search: Work with the chip, filtered", 8_000) {
            header("Work") && chipSelected("urgent") && d.card("n-work-tag") != null && d.card("n-work") == null
        }
        d.save("search-scope-clean-$name-closed")
    }
}
