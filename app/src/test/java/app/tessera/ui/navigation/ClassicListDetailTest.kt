package app.tessera.ui.navigation

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteId
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

internal class ProbeViewModel : ViewModel() {
    override fun onCleared() {
        cleared += 1
    }

    companion object {
        var cleared = 0
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp")
class ClassicListDetailTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val twoPanes = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2)
    private val onePane = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 1)

    private val log = mutableListOf<String>()
    private var host: ListHostActions? = null
    private val opened = mutableListOf<String>()
    private var directive by mutableStateOf(twoPanes)
    private var gate: CompletableDeferred<Unit>? = null
    private var listHandlesBack by mutableStateOf(false)
    private var shownProbe: ProbeViewModel? = null

    @Composable
    private fun Host(createdId: String = "draft-1") {
        ClassicListDetail(
            createDraft = { NoteId(createdId) },
            onOpenEditor = { id, draft -> opened += "$id/$draft" },
            directive = directive,
            listHandlesBack = listHandlesBack,
            editorEntry = { id, _, onClose, _, onHandle, backEnabled ->
                val probe = viewModel<ProbeViewModel>()
                shownProbe = probe
                DisposableEffect(id) {
                    onHandle(
                        EditorEntryHandle(
                            noteId = id,
                            close = {
                                log += "close $id"
                                gate?.await()
                            },
                            flush = { log += "flush $id" },
                        ),
                    )
                    log += "enter $id"
                    onDispose {
                        log += "leave $id"
                        onHandle(null)
                    }
                }
                BackHandler(enabled = backEnabled) { onClose() }
                Text("editor $id ${probe.hashCode() != 0}", Modifier.clickable { log += "detail tap $id" })
            },
        ) { actions ->
            host = actions
            val drawerScope = rememberCoroutineScope()
            val drawer = actions.drawerState!!
            BackHandler(enabled = listHandlesBack) { listHandlesBack = false }
            ModalNavigationDrawer(
                drawerState = drawer,
                drawerContent = { ModalDrawerSheet(drawerState = drawer) { Text("drawer content") } },
            ) {
                Column {
                    Button(onClick = { drawerScope.launch { drawer.open() } }) { Text("open drawer") }
                    Button(onClick = { actions.openNote(NoteId("n1"), false) }) { Text("open n1") }
                    Button(onClick = { actions.openNote(NoteId("n2"), false) }) { Text("open n2") }
                    Button(onClick = { actions.createNote() }) { Text("new") }
                }
            }
        }
    }

    private fun show() {
        composeRule.setContent { TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) { Host() } }
    }

    @Test
    fun expandedShowsThePlaceholderUntilANoteIsOpened() {
        show()

        composeRule.onNodeWithText("Select a note").assertExists()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("editor n1 true").assertExists()
        composeRule.onNodeWithText("Select a note").assertDoesNotExist()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aNewDraftOpensInTheDetailPane() {
        show()

        composeRule.onNodeWithText("new").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("editor draft-1 true").assertExists()
    }

    @Test
    fun changingTheNoteFlushesTheOldOneAndPopsItsEntry() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        val clearedBefore = ProbeViewModel.cleared

        composeRule.onNodeWithText("open n2").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("editor n2 true").assertExists()
        composeRule.onNodeWithText("editor n1 true").assertDoesNotExist()
        val closeIndex = log.indexOf("close n1")
        assertTrue("the old note is flushed before the new one is shown", closeIndex >= 0 && closeIndex < log.indexOf("enter n2"))
        assertTrue("the old entry is popped", "leave n1" in log)
        assertTrue("the old entry's ViewModel is cleared", ProbeViewModel.cleared > clearedBefore)
    }

    @Test
    fun aGuardedListActionRunsAfterTheDetailWasClosed() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardNote(NoteId("n1")) { log += "action" } }
        composeRule.waitForIdle()

        assertEquals(listOf("close n1", "action"), log.take(2))
        composeRule.onNodeWithText("Select a note").assertExists()
    }

    @Test
    fun aGuardedActionOnAnotherNoteDoesNotCloseTheDetail() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardNote(NoteId("n2")) { log += "action" } }
        composeRule.waitForIdle()

        assertEquals(listOf("action"), log)
        composeRule.onNodeWithText("editor n1 true").assertExists()
    }

    @Test
    fun leavingTheListRouteClosesTheOpenDetailFirst() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardLeave { log += "settings" } }
        composeRule.waitForIdle()

        assertEquals(listOf("close n1", "settings"), log.take(2))
    }

    @Test
    fun expandedToCompactWithAnOpenPaneShowsOnlyTheDetailAndBackReturnsToTheList() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()

        composeRule.runOnUiThread { directive = onePane }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("editor n1 true").assertExists()
        composeRule.onNodeWithText("open n1").assertDoesNotExist()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("open n1").assertExists()
        composeRule.onNodeWithText("editor n1 true").assertDoesNotExist()
    }

    @Test
    fun compactOpensTheRouteAndKeepsItWhenTheWindowGrows() {
        directive = onePane
        show()

        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("n1/false"), opened)
        composeRule.onNodeWithText("editor n1 true").assertDoesNotExist()

        composeRule.runOnUiThread { directive = twoPanes }
        composeRule.waitForIdle()

        assertEquals(listOf("n1/false"), opened)
        composeRule.onNodeWithText("editor n1 true").assertDoesNotExist()
        composeRule.onNodeWithText("Select a note").assertExists()
    }

    @Test
    fun theOpenNoteSurvivesRecreation() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) { Host() } }
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        val probeBefore = shownProbe
        val clearedBefore = ProbeViewModel.cleared

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("editor n1 true").assertExists()
        assertTrue("same entry ViewModel", probeBefore === shownProbe)
        assertEquals("the entry's ViewModel is not cleared", clearedBefore, ProbeViewModel.cleared)
    }

    @Test
    fun guardLeaveClosesTheOpenNoteBeforeTheAction() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardLeave { log += "leave action" } }
        composeRule.waitForIdle()

        assertEquals(listOf("close n1", "leave action"), log.take(2))
    }

    @Test
    fun theLastOpenedNoteStillClosesBeforeAGuardedAction() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("open n2").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardNote(NoteId("n2")) { log += "action" } }
        composeRule.waitForIdle()

        assertEquals(listOf("close n2", "action"), log.take(2))
    }

    @Test
    fun theActionWaitsForTheWriteOfTheClosingNote() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()
        val release = CompletableDeferred<Unit>()
        gate = release

        composeRule.runOnUiThread { host!!.guardNote(NoteId("n1")) { log += "action" } }
        composeRule.waitForIdle()
        assertTrue("the action is held back", "action" !in log)
        assertTrue("close started", "close n1" in log)

        release.complete(Unit)
        composeRule.waitForIdle()

        assertEquals(listOf("close n1", "action"), log.take(2))
    }

    @Test
    fun flushingTheOpenNoteKeepsThePanelOpenAndRunsTheActionAfterTheFlush() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.flushNote(NoteId("n1")) { log += "pin" } }
        composeRule.waitForIdle()

        assertEquals(listOf("flush n1", "pin"), log.take(2))
        composeRule.onNodeWithText("editor n1 true").assertExists()
    }

    @Test
    fun twoQuickOpensLeaveASingleDetailEntryInTheHistory() {
        show()
        composeRule.runOnUiThread {
            host!!.openNote(NoteId("n1"), false)
            host!!.openNote(NoteId("n2"), false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("editor n2 true").assertExists()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Select a note").assertExists()
        composeRule.onNodeWithText("editor n1 true").assertDoesNotExist()
    }

    @Test
    fun backLeavesTheSelectionOfTheListBeforeClosingTheNote() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { listHandlesBack = true }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(false, listHandlesBack)
        composeRule.onNodeWithText("editor n1 true").assertExists()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Select a note").assertExists()
    }

    @Test
    fun anOpenDrawerCoversTheDetailAndATapThereOnlyClosesIt() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("open drawer").performClick()
        composeRule.waitForIdle()
        assertEquals(DrawerValue.Open, host!!.drawerState!!.currentValue)
        log.clear()

        composeRule.onNodeWithText("editor n1 true").performClick()
        composeRule.waitForIdle()

        assertEquals(DrawerValue.Closed, host!!.drawerState!!.currentValue)
        assertTrue("the editor got no tap", log.none { it.startsWith("detail tap") })
        composeRule.onNodeWithText("editor n1 true").assertExists()
    }

    @Test
    fun backWithARealDrawerOpenClosesTheDrawerAndKeepsThePanel() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("open drawer").performClick()
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(DrawerValue.Closed, host!!.drawerState!!.currentValue)
        composeRule.onNodeWithText("editor n1 true").assertExists()
        assertEquals(NoteId("n1"), host!!.openedNoteId)
        assertTrue("the entry was not popped: $log", "leave n1" !in log)
    }

    @Test
    fun afterTheDrawerIsClosedBackClosesThePaneAndTheNoteOpensAgain() {
        show()
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("open drawer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("editor n1 true").performClick()
        composeRule.waitForIdle()
        assertEquals(DrawerValue.Closed, host!!.drawerState!!.currentValue)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Select a note").assertExists()
        assertEquals(null, host!!.openedNoteId)
        composeRule.onNodeWithText("open n1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("editor n1 true").assertExists()
    }

    @Test
    fun reopeningADraftAsANoteKeepsTheHandleOfTheNewEntry() {
        show()
        composeRule.runOnUiThread { host!!.createNote() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("editor draft-1 true").assertExists()
        composeRule.runOnUiThread { host!!.openNote(NoteId("draft-1"), false) }
        composeRule.waitForIdle()
        log.clear()

        composeRule.runOnUiThread { host!!.guardNote(NoteId("draft-1")) { log += "action" } }
        composeRule.waitForIdle()

        assertEquals(listOf("close draft-1", "action"), log.take(2))
    }
}
