package app.tessera.ui.notes

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.notes.components.TesseraNotesDrawer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class JournalDrawerEntryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var highlight = 0
    private var clicks = 0

    private fun show(classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                highlight = MaterialTheme.colorScheme.secondaryContainer.toArgb()
                TesseraNotesDrawer(
                    drawerState = rememberDrawerState(DrawerValue.Open),
                    folderTree = emptyList(),
                    selectedFolderId = null,
                    selectedSystemKey = "all",
                    showSharedSection = false,
                    onSystemSelect = {},
                    onFolderSelect = {},
                    onCreateRootFolder = {},
                    onCreateSubfolder = {},
                    onDeleteFolder = {},
                    onSettingsClick = {},
                    onJournalClick = { clicks++ },
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {}
                }
            }
        }
    }

    private fun row(labelRes: Int) =
        rule.onNodeWithTag(TesseraDrawerItemTags.row(context.getString(labelRes)))

    private fun assertJournalFollowsAllNotes() {
        val all = row(R.string.folders_all_notes).fetchSemanticsNode().boundsInWindow
        val journal = row(R.string.journal_title).fetchSemanticsNode().boundsInWindow
        val pinned = row(R.string.drawer_pinned).fetchSemanticsNode().boundsInWindow
        assertTrue("journal below all notes: $all $journal", journal.top >= all.bottom - 1f)
        assertTrue("pinned below journal: $journal $pinned", pinned.top >= journal.bottom - 1f)
        assertTrue("journal sits right under all notes: $all $journal", journal.top - all.bottom < journal.height)
        val window = rule.activity.window.decorView.drawToBitmap()
        val allPixel = window.getPixel((all.right - 12).toInt(), all.center.y.toInt())
        val journalPixel = window.getPixel((journal.right - 12).toInt(), journal.center.y.toInt())
        assertEquals("all notes is the selected one", highlight, allPixel)
        assertNotEquals("journal is never selected", highlight, journalPixel)
        row(R.string.journal_title).performClick()
        assertEquals(1, clicks)
    }

    @Test fun tesseraDrawerListsJournalRightAfterAllNotes() {
        show(classic = false)
        assertJournalFollowsAllNotes()
    }

    @Test fun classicDrawerListsJournalRightAfterAllNotes() {
        show(classic = true)
        assertJournalFollowsAllNotes()
    }
}
