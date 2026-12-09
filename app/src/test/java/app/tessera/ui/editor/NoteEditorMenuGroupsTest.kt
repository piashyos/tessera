package app.tessera.ui.editor

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.tessera.TesseraMenuTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.ShareRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteEditorMenuGroupsTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun s(id: Int) = context.getString(id)

    private val cover = NoteCover("p", "https://images.unsplash.com/p", "#336699", "Ann", "https://unsplash.com/@ann")
    private var error = Color.Unspecified

    private fun open(state: NoteEditorState, classic: Boolean = false) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                error = MaterialTheme.colorScheme.error
                NoteEditorScreen(
                    state = state.copy(isLoading = false),
                    onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                )
            }
        }
        rule.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        rule.waitForIdle()
    }

    private fun groups(count: Int) = rule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(count)

    private fun textColor(node: SemanticsNodeInteraction): Color {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    private fun itemColor(id: Int) = textColor(rule.onNodeWithText(s(id)))

    @Test fun a_private_note_without_a_cover_has_cover_share_and_delete_groups() {
        open(NoteEditorState(isOwner = true))
        groups(3)
    }

    @Test fun a_private_note_with_a_cover_keeps_three_groups() {
        open(NoteEditorState(isOwner = true, cover = cover))
        groups(3)
    }

    @Test fun the_owner_of_a_shared_note_has_cover_access_and_delete_for_all_groups() {
        open(NoteEditorState(isShared = true, myRole = ShareRole.OWNER, cover = cover))
        groups(3)
    }

    @Test fun an_editor_of_a_shared_note_has_cover_and_leave_groups() {
        open(NoteEditorState(isShared = true, myRole = ShareRole.EDITOR, cover = cover))
        groups(2)
    }

    @Test fun a_viewer_has_a_single_leave_group() {
        open(NoteEditorState(isShared = true, myRole = ShareRole.VIEWER, cover = cover))
        groups(1)
    }

    @Test fun a_note_that_is_going_away_drops_the_cover_group() {
        open(NoteEditorState(isOwner = true, noteGone = true))
        groups(2)
    }

    @Test fun delete_is_destructive_and_the_rest_is_not() {
        open(NoteEditorState(isOwner = true, cover = cover))
        assertEquals(error, itemColor(R.string.editor_delete))
        assertNotEquals(error, itemColor(R.string.editor_cover_change))
        assertNotEquals(error, itemColor(R.string.editor_cover_remove))
        assertNotEquals(error, itemColor(R.string.editor_make_shared))
    }

    @Test fun delete_is_destructive_in_classic_too() {
        open(NoteEditorState(isOwner = true), classic = true)
        assertEquals(error, itemColor(R.string.editor_delete))
        assertNotEquals(error, itemColor(R.string.editor_make_shared))
    }

    @Test fun delete_for_all_is_destructive() {
        open(NoteEditorState(isShared = true, myRole = ShareRole.OWNER))
        assertEquals(error, itemColor(R.string.editor_delete_for_all))
        assertNotEquals(error, itemColor(R.string.editor_manage_access))
        assertNotEquals(error, itemColor(R.string.editor_make_private))
    }
}
