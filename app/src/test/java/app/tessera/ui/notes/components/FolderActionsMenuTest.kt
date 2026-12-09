package app.tessera.ui.notes.components

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraMenuTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class FolderActionsMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun s(id: Int) = context.getString(id)

    private var error = Color.Unspecified
    private val deleted = mutableListOf<FolderId>()
    private val subfolders = mutableListOf<FolderId>()

    private fun folder(name: String, parent: String? = null) =
        Folder(FolderId(name), name, parent?.let(::FolderId), 0L)

    private fun show(classic: Boolean) {
        val tree = listOf(FolderTreeNode(folder("Alpha"), listOf(folder("A1", "Alpha"))))
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                error = MaterialTheme.colorScheme.error
                TesseraNotesDrawer(
                    drawerState = rememberDrawerState(DrawerValue.Open),
                    folderTree = tree,
                    selectedFolderId = null,
                    selectedSystemKey = "all",
                    showSharedSection = false,
                    onSystemSelect = {},
                    onFolderSelect = {},
                    onCreateRootFolder = {},
                    onCreateSubfolder = { subfolders += it },
                    onDeleteFolder = { deleted += it },
                    onSettingsClick = {},
                    onReorderFolder = {},
                    reorderTick = 0,
                ) {}
            }
        }
        rule.waitForIdle()
    }

    private fun openMenu(row: Int) {
        rule.onAllNodesWithContentDescription(s(R.string.folders_more))[row].performClick()
        rule.waitForIdle()
    }

    private fun textColor(node: SemanticsNodeInteraction): Color {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    private fun itemColor(id: Int) = textColor(rule.onNodeWithText(s(id)))

    private fun menuHasTwoGroupsWithDeleteAlone(classic: Boolean) {
        show(classic)
        openMenu(0)
        rule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
        rule.onNodeWithText(s(R.string.folders_edit)).assertExists()
        rule.onNodeWithText(s(R.string.folders_create_subfolder)).assertExists()
        rule.onNodeWithText(s(R.string.folders_delete)).assertExists()
        assertEquals(error, itemColor(R.string.folders_delete))
        assertNotEquals(error, itemColor(R.string.folders_edit))
        assertNotEquals(error, itemColor(R.string.folders_create_subfolder))
    }

    @Test fun a_root_folder_menu_has_two_groups_and_a_red_delete_in_tessera() = menuHasTwoGroupsWithDeleteAlone(false)

    @Test fun a_root_folder_menu_has_two_groups_and_a_red_delete_in_classic() = menuHasTwoGroupsWithDeleteAlone(true)

    @Test fun a_subfolder_menu_has_no_create_subfolder_item() {
        show(classic = false)
        openMenu(1)
        rule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
        rule.onAllNodesWithText(s(R.string.folders_create_subfolder)).assertCountEquals(0)
        assertEquals(error, itemColor(R.string.folders_delete))
    }

    @Test fun delete_closes_the_menu_and_deletes_the_folder() {
        show(classic = false)
        openMenu(0)
        rule.onNodeWithText(s(R.string.folders_delete)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(FolderId("Alpha")), deleted)
        rule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(0)
    }

    @Test fun create_subfolder_closes_the_menu_and_reports_the_parent() {
        show(classic = true)
        openMenu(0)
        rule.onNodeWithText(s(R.string.folders_create_subfolder)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(FolderId("Alpha")), subfolders)
        rule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(0)
    }
}
