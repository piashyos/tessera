package app.tessera.ui.editor.cover

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareRole
import app.tessera.ui.editor.components.CoverAttributionPillTag
import app.tessera.ui.editor.NoteEditorScreen
import app.tessera.ui.editor.NoteEditorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NoteCoverViewerTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun s(id: Int) = compose.activity.getString(id)

    private val labels get() = listOf(R.string.editor_cover_add, R.string.editor_cover_change, R.string.editor_cover_remove, R.string.editor_leave).map(::s)

    private fun shared(role: ShareRole) = NoteEditorState(
        noteId = "qa-shared",
        content = "A shared note with a cover\nSecond line",
        cover = QaPhotos.mountains.cover(),
        isShared = true,
        myRole = role,
        updatedAt = 1_000,
        isLoading = false,
    )

    private fun menuOf(name: String, state: NoteEditorState): List<String> {
        compose.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                NoteEditorScreen(
                    state = state,
                    onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(2_500)
        compose.waitForIdle()
        assertEquals("the cover is drawn for $name", 1, compose.onAllNodesWithTag(CoverLayerTestTag).fetchSemanticsNodes().size)
        assertTrue(
            "the attribution is there for $name",
            compose.onAllNodes(hasText(QaPhotos.mountains.author) and hasAnyAncestor(hasTestTag(CoverAttributionPillTag)), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        compose.waitForIdle()
        Thread.sleep(600)
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("no screenshot")
        saveQaPng(compose.activity, "viewer-menu-$name", shot)
        return labels.filter { compose.onAllNodes(hasText(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aViewerSeesTheCoverButNoCoverItems() {
        assertEquals(listOf(s(R.string.editor_leave)), menuOf("viewer", shared(ShareRole.VIEWER)))
    }

    @Test
    fun anEditorOfTheSameNoteCanChangeAndRemoveIt() {
        val shown = menuOf("editor", shared(ShareRole.EDITOR))
        assertTrue("change and remove for an editor: $shown", shown.containsAll(listOf(s(R.string.editor_cover_change), s(R.string.editor_cover_remove))))
        assertTrue("no add for a note with a cover: $shown", s(R.string.editor_cover_add) !in shown)
    }
}
