package app.tessera.ui.notes.components

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.withPlacement
import org.junit.Assert.assertEquals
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
class DrawerFolderListTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val selected = mutableListOf<FolderId>()
    private val placements = mutableListOf<FolderPlacement>()
    private lateinit var drawerState: DrawerState
    private var tree by mutableStateOf<List<FolderTreeNode>>(emptyList())

    private fun folder(name: String, parent: String? = null) =
        Folder(FolderId(name), name, parent?.let(::FolderId), 0L)

    private fun fixture() = listOf(
        FolderTreeNode(folder("Alpha"), listOf(folder("A1", "Alpha"), folder("A2", "Alpha"))),
        FolderTreeNode(folder("Beta"), emptyList()),
        FolderTreeNode(folder("Gamma"), listOf(folder("G1", "Gamma"))),
    )

    private fun place(name: String, parent: String?, index: Int) =
        FolderPlacement(FolderId(name), parent?.let(::FolderId), index)

    private fun show(
        classic: Boolean,
        applyReorder: Boolean = true,
        stopClock: Boolean = false,
        bumpTick: Boolean = true,
    ) {
        tree = fixture()
        if (stopClock) rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                drawerState = androidx.compose.material3.rememberDrawerState(DrawerValue.Open)
                var tick by remember { mutableIntStateOf(0) }
                app.tessera.ui.notes.components.TesseraNotesDrawer(
                    drawerState = drawerState,
                    folderTree = tree,
                    selectedFolderId = null,
                    selectedSystemKey = "all",
                    showSharedSection = false,
                    onSystemSelect = {},
                    onFolderSelect = { it?.let(selected::add) },
                    onCreateRootFolder = {},
                    onCreateSubfolder = {},
                    onDeleteFolder = {},
                    onSettingsClick = {},
                    onReorderFolder = { placement ->
                        placements += placement
                        if (bumpTick) tick++
                        if (applyReorder) tree = tree.withPlacement(placement)
                    },
                    reorderTick = tick,
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {}
                }
            }
        }
        if (stopClock) frames(2) else rule.waitForIdle()
    }

    private fun frames(count: Int) {
        repeat(count) { rule.mainClock.advanceTimeByFrame() }
        rule.activity.window.decorView.drawToBitmap()
    }

    private fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)

    private fun tag(name: String) = rule.onNodeWithTag(TesseraDrawerItemTags.row(name))

    private fun top(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top

    private fun width(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.width

    private fun rowHeight(name: String) = tag(name).fetchSemanticsNode().size.height.toFloat()

    private fun pressAndHold(name: String) {
        tag(name).performTouchInput { down(center) }
        advance(600)
    }

    private fun carry(dy: Float) {
        rule.onRoot().performTouchInput { moveBy(Offset(0f, dy), delayMillis = 16) }
    }

    private fun release() {
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }

    private fun openPresses(log: List<PressInteraction>): Int =
        log.count { it is PressInteraction.Press } - log.count { it !is PressInteraction.Press }

    private fun longPressReleasesThePress(classic: Boolean) {
        val log = mutableListOf<PressInteraction>()
        tree = fixture()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Column {
                    DrawerFolderList(
                        folderTree = tree,
                        selectedFolderId = null,
                        reorderTick = 0,
                        onFolderSelect = { selected += it },
                        onEditFolder = {},
                        onCreateSubfolder = {},
                        onDeleteFolder = {},
                        onReorderFolder = { placements += it },
                        interactionSourceFor = { id ->
                            val source = remember { MutableInteractionSource() }
                            if (id == FolderId("Beta")) {
                                LaunchedEffect(source) { source.interactions.collect { if (it is PressInteraction) log += it } }
                            }
                            source
                        },
                    )
                }
            }
        }
        rule.waitForIdle()
        tag("Beta").performTouchInput { down(center) }
        advance(200)
        assertEquals(log.toString(), 1, openPresses(log))
        advance(500)
        assertTrue("press still open: $log", log.isNotEmpty() && openPresses(log) == 0)
        assertTrue(log.last() is PressInteraction.Cancel)
        release()
        assertTrue(selected.isEmpty())
    }

    private fun longPressOnMoreReleasesItsPress(classic: Boolean) {
        val log = mutableListOf<PressInteraction>()
        tree = fixture()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Column {
                    DrawerFolderList(
                        folderTree = tree,
                        selectedFolderId = null,
                        reorderTick = 0,
                        onFolderSelect = { selected += it },
                        onEditFolder = {},
                        onCreateSubfolder = {},
                        onDeleteFolder = {},
                        onReorderFolder = { placements += it },
                        moreInteractionSourceFor = { id ->
                            val source = remember { MutableInteractionSource() }
                            if (id == FolderId("Beta")) {
                                LaunchedEffect(source) { source.interactions.collect { if (it is PressInteraction) log += it } }
                            }
                            source
                        },
                    )
                }
            }
        }
        rule.waitForIdle()
        val more = context.getString(R.string.folders_more)
        rule.onAllNodesWithContentDescription(more)[3].performTouchInput { down(center) }
        advance(200)
        assertEquals(log.toString(), 1, openPresses(log))
        advance(500)
        assertTrue("press still open: $log", openPresses(log) == 0)
        assertTrue(log.last() is PressInteraction.Cancel)
        release()
        assertTrue(selected.isEmpty())
    }

    private fun tap(classic: Boolean) {
        show(classic)
        tag("Beta").performClick()
        assertEquals(listOf(FolderId("Beta")), selected)
    }

    private fun longPressWithoutMoveDoesNotOpen(classic: Boolean) {
        show(classic)
        pressAndHold("Beta")
        release()
        assertTrue(selected.isEmpty())
        assertTrue(placements.isEmpty())
    }

    private fun longPressOnMoreStartsCarry(classic: Boolean) {
        show(classic)
        val more = context.getString(R.string.folders_more)
        val moreOfBeta = rule.onAllNodesWithContentDescription(more)[3]
        moreOfBeta.performTouchInput { down(center) }
        advance(600)
        rule.onNodeWithText(context.getString(R.string.folders_edit)).assertDoesNotExist()
        val step = rowHeight("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, step * 1.2f), delayMillis = 16) }
        release()
        assertTrue(selected.isEmpty())
        assertEquals(listOf(place("Beta", null, 2)), placements)
    }

    private fun horizontalMoveDuringCarryKeepsDrawerOpen(classic: Boolean) {
        show(classic)
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(-600f, 0f), delayMillis = 16) }
        release()
        assertEquals(DrawerValue.Open, drawerState.currentValue)
    }

    private fun swipeWithoutLongPressClosesDrawer(classic: Boolean) {
        show(classic)
        tag("Beta").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(DrawerValue.Closed, drawerState.targetValue)
    }

    private fun rootCarriesItsSubfolders(classic: Boolean) {
        show(classic)
        pressAndHold("Alpha")
        carry(rowHeight("Beta") * 0.9f)
        release()
        assertEquals(listOf(place("Alpha", null, 1)), placements)
    }

    private fun subfolderGoesIntoEmptyRoot(classic: Boolean) {
        show(classic)
        pressAndHold("A1")
        carry(rowHeight("A2") + rowHeight("Beta"))
        release()
        assertEquals(listOf(place("A1", "Beta", 0)), placements)
    }

    private fun customActionsMoveToNeighbourSlot(classic: Boolean) {
        show(classic)
        val actions = tag("Beta").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val first = tag("A1").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(
            listOf(context.getString(R.string.folders_move_up), context.getString(R.string.folders_move_down)),
            actions.map { it.label },
        )
        rule.runOnIdle { actions[0].action() }
        assertEquals(listOf(place("Beta", null, 0)), placements)
        assertEquals(listOf(context.getString(R.string.folders_move_down)), first.map { it.label })
        rule.runOnIdle { first[0].action() }
        assertEquals(place("A1", "Alpha", 1), placements.last())
    }

    private fun liftStartsAtEarlyFrame(classic: Boolean) {
        show(classic, stopClock = true)
        val before = width("Beta")
        tag("Beta").performTouchInput { down(center) }
        advance(380)
        var early = before
        var guard = 0
        while (early <= before && guard++ < 40) {
            frames(1)
            early = width("Beta")
        }
        assertTrue("early $early before $before", early > before)
        assertTrue("early $early not final", early < before * 1.03f - 0.1f)
        advance(1000)
        assertTrue(width("Beta") > before * 1.02f)
        release()
    }

    private fun releaseInPlaceFadesTheLift(classic: Boolean) {
        show(classic, stopClock = true)
        val before = width("Beta")
        pressAndHold("Beta")
        advance(1000)
        frames(1)
        val raised = width("Beta")
        assertTrue("raised $raised before $before", raised > before * 1.02f)
        rule.onRoot().performTouchInput { up() }
        frames(3)
        val fading = width("Beta")
        assertTrue("fading $fading before $before raised $raised", fading > before + 0.1f && fading < raised - 0.1f)
        advance(1000)
        frames(1)
        assertEquals(before, width("Beta"), 0.5f)
        assertTrue(placements.isEmpty())
        assertTrue(selected.isEmpty())
    }

    private fun neighbourYieldsOverTime(classic: Boolean) {
        show(classic, stopClock = true)
        val betaStart = top("Beta")
        val gammaStart = top("Gamma")
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Gamma") * 0.6f + rowHeight("G1")), delayMillis = 16) }
        frames(3)
        val mid = top("Gamma")
        assertTrue("start $gammaStart mid $mid", mid < gammaStart)
        advance(1500)
        val end = top("Gamma")
        assertEquals(betaStart, end, 3f)
        assertTrue("mid $mid end $end", mid > end)
        release()
    }

    private fun centerY(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.center.y

    private fun blockLandsInItsSlot(classic: Boolean) {
        show(classic, stopClock = true)
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Gamma") * 0.6f + rowHeight("G1")), delayMillis = 16) }
        advance(1500)
        frames(1)
        val released = centerY("Beta")
        rule.onRoot().performTouchInput { up() }
        frames(3)
        val mid = centerY("Beta")
        advance(2000)
        frames(1)
        val landed = centerY("Beta")
        assertEquals(listOf(place("Beta", null, 2)), placements)
        assertTrue("released $released mid $mid landed $landed", released < mid && mid < landed)
    }

    private fun cancelledPointerWritesNothing(classic: Boolean) {
        show(classic, stopClock = true)
        val start = centerY("Beta")
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Beta") * 1.2f), delayMillis = 16) }
        advance(1500)
        rule.onRoot().performTouchInput { cancel() }
        advance(3000)
        frames(1)
        assertTrue(placements.isEmpty())
        assertEquals(start, centerY("Beta"), 2f)
    }

    private fun longPressWhileSettlingDoesNotOpen(classic: Boolean) {
        show(classic, stopClock = true, bumpTick = false)
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Gamma") * 0.6f + rowHeight("G1")), delayMillis = 16) }
        advance(1500)
        rule.onRoot().performTouchInput { up() }
        advance(1500)
        assertEquals(1, placements.size)
        tag("Gamma").performTouchInput { down(center) }
        advance(600)
        rule.onRoot().performTouchInput { up() }
        advance(1000)
        assertTrue(selected.isEmpty())
        assertEquals(1, placements.size)
    }

    private fun failedUseCaseRestoresOrder(classic: Boolean) {
        show(classic, applyReorder = false, stopClock = true)
        val startTop = top("Beta")
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Beta") * 4f), delayMillis = 16) }
        advance(1500)
        rule.onRoot().performTouchInput { up() }
        advance(3000)
        assertEquals(listOf(place("Beta", null, 2)), placements)
        assertEquals(startTop, top("Beta"), 2f)
        assertTrue(top("Alpha") < top("Beta"))
        assertTrue(top("Beta") < top("Gamma"))
    }

    private fun vanishedFolderCancelsWithoutWrite(classic: Boolean) {
        show(classic)
        pressAndHold("Beta")
        rule.onRoot().performTouchInput { moveBy(Offset(0f, rowHeight("Beta") * 2f), delayMillis = 16) }
        rule.runOnIdle { tree = tree.filter { it.folder.id != FolderId("Beta") } }
        rule.waitForIdle()
        release()
        assertTrue(placements.isEmpty())
        rule.onNodeWithText("Beta").assertDoesNotExist()
    }

    @Test fun longPressReleasesPress_classic() = longPressReleasesThePress(true)
    @Test fun longPressReleasesPress_tessera() = longPressReleasesThePress(false)
    @Test fun longPressOnMoreReleasesPress_classic() = longPressOnMoreReleasesItsPress(true)
    @Test fun longPressOnMoreReleasesPress_tessera() = longPressOnMoreReleasesItsPress(false)
    @Test fun tap_classic() = tap(true)
    @Test fun tap_tessera() = tap(false)
    @Test fun longPressWithoutMove_classic() = longPressWithoutMoveDoesNotOpen(true)
    @Test fun longPressWithoutMove_tessera() = longPressWithoutMoveDoesNotOpen(false)
    @Test fun longPressOnMore_classic() = longPressOnMoreStartsCarry(true)
    @Test fun longPressOnMore_tessera() = longPressOnMoreStartsCarry(false)
    @Test fun horizontalDuringCarry_classic() = horizontalMoveDuringCarryKeepsDrawerOpen(true)
    @Test fun horizontalDuringCarry_tessera() = horizontalMoveDuringCarryKeepsDrawerOpen(false)
    @Test fun swipeWithoutLongPress_classic() = swipeWithoutLongPressClosesDrawer(true)
    @Test fun swipeWithoutLongPress_tessera() = swipeWithoutLongPressClosesDrawer(false)
    @Test fun rootCarriesChildren_classic() = rootCarriesItsSubfolders(true)
    @Test fun rootCarriesChildren_tessera() = rootCarriesItsSubfolders(false)
    @Test fun subfolderIntoEmptyRoot_classic() = subfolderGoesIntoEmptyRoot(true)
    @Test fun subfolderIntoEmptyRoot_tessera() = subfolderGoesIntoEmptyRoot(false)
    @Test fun customActions_classic() = customActionsMoveToNeighbourSlot(true)
    @Test fun customActions_tessera() = customActionsMoveToNeighbourSlot(false)
    @Test fun liftEarlyFrame_classic() = liftStartsAtEarlyFrame(true)
    @Test fun liftEarlyFrame_tessera() = liftStartsAtEarlyFrame(false)
    @Test fun releaseInPlace_classic() = releaseInPlaceFadesTheLift(true)
    @Test fun releaseInPlace_tessera() = releaseInPlaceFadesTheLift(false)
    @Test fun neighbourYields_classic() = neighbourYieldsOverTime(true)
    @Test fun neighbourYields_tessera() = neighbourYieldsOverTime(false)
    @Test fun landing_classic() = blockLandsInItsSlot(true)
    @Test fun landing_tessera() = blockLandsInItsSlot(false)
    @Test fun cancelledPointer_classic() = cancelledPointerWritesNothing(true)
    @Test fun cancelledPointer_tessera() = cancelledPointerWritesNothing(false)
    @Test fun longPressWhileSettling_classic() = longPressWhileSettlingDoesNotOpen(true)
    @Test fun longPressWhileSettling_tessera() = longPressWhileSettlingDoesNotOpen(false)
    @Test fun failedUseCase_classic() = failedUseCaseRestoresOrder(true)
    @Test fun failedUseCase_tessera() = failedUseCaseRestoresOrder(false)
    @Test fun vanishedFolder_classic() = vanishedFolderCancelsWithoutWrite(true)
    @Test fun vanishedFolder_tessera() = vanishedFolderCancelsWithoutWrite(false)
}
