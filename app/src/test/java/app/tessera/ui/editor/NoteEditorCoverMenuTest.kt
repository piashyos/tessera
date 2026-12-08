package app.tessera.ui.editor

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.ShareRole
import app.tessera.test.fakes.FakeCoverPhotoRepository
import app.tessera.ui.editor.cover.CoverPickerViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteEditorCoverMenuTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun s(id: Int) = context.getString(id)

    private val cover = NoteCover("p", "https://images.unsplash.com/p", "#336699", "Ann", "https://unsplash.com/@ann")
    private val photo = samplePhoto("a").copy(thumbUrl = "file:///missing.jpg")
    private val tileLabel get() = context.getString(R.string.cover_photo_description, photo.authorName)

    private val covers = FakeCoverPhotoRepository(result = CoverPhotosResult.Photos(listOf(photo)))
    private val picked = mutableListOf<CoverPhoto>()
    private var removed = 0

    private fun show(state: NoteEditorState) = rule.setContent {
        TesseraTheme(darkTheme = false, dynamicColor = false) {
            NoteEditorScreen(
                state = state.copy(isLoading = false),
                onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                coverPicker = CoverPickerViewModel(covers),
                onSetCover = { picked += it },
                onRemoveCover = { removed++ },
            )
        }
    }

    private fun openMenu() = rule.onNodeWithTag(UiTestTags.EditorOverflow).performClick()

    private fun assertItems(shown: List<Int>, hidden: List<Int>) {
        shown.forEach { rule.onNodeWithText(s(it)).assertIsDisplayed() }
        hidden.forEach { rule.onAllNodesWithText(s(it)).assertCountEquals(0) }
    }

    private fun waitForTile() =
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(tileLabel).fetchSemanticsNodes().isNotEmpty() }

    private val coverItems = listOf(R.string.editor_cover_add, R.string.editor_cover_change, R.string.editor_cover_remove)

    @Test fun a_note_without_a_cover_offers_to_add_one() {
        show(NoteEditorState(isOwner = true))
        openMenu()
        assertItems(listOf(R.string.editor_cover_add), coverItems - R.string.editor_cover_add)
    }

    @Test fun a_note_with_a_cover_offers_to_change_and_remove_it() {
        show(NoteEditorState(isOwner = true, cover = cover))
        openMenu()
        assertItems(
            listOf(R.string.editor_cover_change, R.string.editor_cover_remove),
            listOf(R.string.editor_cover_add),
        )
    }

    @Test fun a_viewer_sees_no_cover_items() {
        show(NoteEditorState(isShared = true, myRole = ShareRole.VIEWER, cover = cover))
        openMenu()
        assertItems(listOf(R.string.editor_leave), coverItems)
    }

    @Test fun an_editor_of_a_shared_note_can_change_the_cover() {
        show(NoteEditorState(isShared = true, myRole = ShareRole.EDITOR, cover = cover))
        openMenu()
        assertItems(
            listOf(R.string.editor_cover_change, R.string.editor_cover_remove, R.string.editor_leave),
            listOf(R.string.editor_cover_add),
        )
    }

    @Test fun a_note_that_is_going_away_has_no_cover_items() {
        show(NoteEditorState(isOwner = true, cover = cover, noteGone = true))
        openMenu()
        assertItems(emptyList(), coverItems)
    }

    @Test fun remove_calls_the_handler_and_closes_the_menu() {
        show(NoteEditorState(isOwner = true, cover = cover))
        openMenu()
        rule.onNodeWithText(s(R.string.editor_cover_remove)).performClick()
        rule.waitForIdle()

        assertEquals(1, removed)
        rule.onAllNodesWithText(s(R.string.editor_cover_remove)).assertCountEquals(0)
    }

    @Test fun add_opens_the_sheet_with_the_first_preset_and_its_photos() {
        show(NoteEditorState(isOwner = true))
        assertEquals(0, covers.searchCount)
        openMenu()
        rule.onNodeWithText(s(R.string.editor_cover_add)).performClick()
        waitForTile()

        rule.onNodeWithText(s(R.string.cover_picker_title)).assertIsDisplayed()
        rule.onNodeWithText(s(R.string.cover_preset_nature)).assertIsDisplayed()
        assertEquals(listOf("nature"), covers.searches)
    }

    @Test fun a_tap_on_a_tile_sets_the_cover_and_closes_the_sheet_and_the_next_open_stays_open() {
        show(NoteEditorState(isOwner = true))
        openMenu()
        rule.onNodeWithText(s(R.string.editor_cover_add)).performClick()
        waitForTile()

        rule.onNodeWithContentDescription(tileLabel).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription(tileLabel).fetchSemanticsNodes().isEmpty() }

        assertEquals(listOf(photo), picked)
        rule.onAllNodesWithText(s(R.string.cover_picker_title)).assertCountEquals(0)

        openMenu()
        rule.onNodeWithText(s(R.string.editor_cover_add)).performClick()
        waitForTile()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(tileLabel).assertIsDisplayed()
        assertEquals(1, picked.size)
    }
}
