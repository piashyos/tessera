package app.tessera.ui.notes

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import app.tessera.ui.notes.components.TesseraNotesDrawer
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.AppUpdateViewModel
import app.tessera.ui.update.FakeAppUpdateRepository
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.ProvideAppUpdate
import app.tessera.ui.update.SIZE_25_MB
import app.tessera.ui.update.available
import app.tessera.ui.update.testRelease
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
class UpdateDrawerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf<AppUpdateState>(AppUpdateState.None)
    private var updateClicks = 0
    private var drawerState: DrawerState? = null

    private val itemTag get() = TesseraDrawerItemTags.row(rule.activity.getString(R.string.update_available))
    private val settingsTag get() = TesseraDrawerItemTags.row(rule.activity.getString(R.string.settings_title))

    private fun manyFolders(count: Int) =
        List(count) { FolderTreeNode(Folder(id = FolderId("f$it"), name = "Folder $it", parentId = null, createdAt = it.toLong()), emptyList()) }

    @Composable
    private fun Drawer(folders: List<FolderTreeNode>) {
        val drawer = rememberDrawerState(DrawerValue.Open)
        drawerState = drawer
        TesseraNotesDrawer(
            drawerState = drawer,
            folderTree = folders,
            selectedFolderId = null,
            selectedSystemKey = "all",
            showSharedSection = false,
            onSystemSelect = {},
            onFolderSelect = {},
            onCreateRootFolder = {},
            onCreateSubfolder = {},
            onDeleteFolder = {},
            onSettingsClick = {},
            onUpdateClick = { updateClicks++ },
        ) {
            Surface(Modifier.fillMaxSize()) {}
        }
    }

    private fun show(
        initial: AppUpdateState,
        classic: Boolean = false,
        fontScale: Float? = null,
        folders: List<FolderTreeNode> = manyFolders(2),
    ) {
        state.value = initial
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(
                LocalDensity provides provided,
                LocalAppUpdate provides AppUpdateUi(state.value) {},
            ) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) { Drawer(folders) }
            }
        }
    }

    private fun frames(count: Int) = repeat(count) {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    private fun top(tag: String): Dp = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top

    private fun pillNode() = rule.onNode(hasTestTag(AppUpdateTags.Pill), useUnmergedTree = true)

    private fun slotHeight(): Int =
        rule.onAllNodes(hasTestTag(AppUpdateTags.DrawerSlot)).fetchSemanticsNodes().firstOrNull()?.size?.height ?: 0

    private fun height(tag: String): Int = rule.onNodeWithTag(tag).fetchSemanticsNode().size.height

    @Test
    fun itemSitsAboveSettingsWithTheVersionPill() {
        show(available())

        rule.onNodeWithTag(itemTag).assertIsDisplayed()
        pillNode().assertIsDisplayed()
        pillNode().assert(hasText("0.18.0"))
        assertTrue(top(itemTag) < top(settingsTag))
    }

    @Test
    fun itemHasTheSameHeightAsSettings() {
        show(available())

        assertEquals(height(settingsTag), height(itemTag))
    }

    @Test
    fun itemHasTheSameHeightAsSettingsInTheClassicDesign() {
        show(available(), classic = true)

        assertEquals(height(settingsTag), height(itemTag))
    }

    @Test
    fun noUpdateMeansNoItem() {
        show(AppUpdateState.None)

        assertEquals(0, rule.onAllNodes(hasTestTag(itemTag)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(settingsTag).assertIsDisplayed()
    }

    private fun assertBottomItemsPinnedWithManyFolders(classic: Boolean) {
        show(available(), classic = classic, folders = manyFolders(30))
        val rootBottom = rule.onRoot().getUnclippedBoundsInRoot().bottom
        val updateBefore = rule.onNodeWithTag(itemTag).getUnclippedBoundsInRoot()
        val settingsBefore = rule.onNodeWithTag(settingsTag).getUnclippedBoundsInRoot()
        rule.onNodeWithTag(itemTag).assertIsDisplayed()
        rule.onNodeWithTag(settingsTag).assertIsDisplayed()
        assertTrue(settingsBefore.bottom <= rootBottom)

        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Folder 29"))
        rule.waitForIdle()

        rule.onNodeWithTag(itemTag).assertIsDisplayed()
        rule.onNodeWithTag(settingsTag).assertIsDisplayed()
        assertEquals(updateBefore, rule.onNodeWithTag(itemTag).getUnclippedBoundsInRoot())
        assertEquals(settingsBefore, rule.onNodeWithTag(settingsTag).getUnclippedBoundsInRoot())
    }

    @Test
    fun withThirtyFoldersBothBottomItemsStayPutWhileTheListScrolls() = assertBottomItemsPinnedWithManyFolders(classic = false)

    @Test
    fun withThirtyFoldersBothBottomItemsStayPutInTheClassicDesign() = assertBottomItemsPinnedWithManyFolders(classic = true)

    @Test
    fun tapCallsTheCallbackOnce() {
        show(available())

        rule.onNodeWithTag(itemTag).performClick()

        assertEquals(1, updateClicks)
    }

    @Test
    fun itemIsOneNodeWithClickActionAndMergedText() {
        show(available())

        val config = rule.onNodeWithTag(itemTag).fetchSemanticsNode().config
        assertTrue(SemanticsActions.OnClick in config)
        assertEquals(listOf("Update available", "0.18.0"), config[SemanticsProperties.Text].map { it.text })
    }

    @Test
    fun itemAppearingInAnOpenDrawerGrowsFromNothing() {
        rule.mainClock.autoAdvance = false
        show(AppUpdateState.None)
        frames(2)
        val collapsed = slotHeight()

        rule.runOnIdle { state.value = available() }
        frames(4)
        val partial = slotHeight()
        rule.mainClock.advanceTimeBy(2000)
        val full = slotHeight()

        assertTrue("collapsed=$collapsed partial=$partial full=$full", collapsed == 0 && partial in 1 until full)
    }

    @Test
    fun itemLeavingAnOpenDrawerShrinksAwayInsteadOfJumping() {
        rule.mainClock.autoAdvance = false
        show(available())
        frames(2)
        val full = slotHeight()

        rule.runOnIdle { state.value = AppUpdateState.None }
        frames(4)
        val partial = slotHeight()
        rule.mainClock.advanceTimeBy(2000)
        val collapsed = slotHeight()

        assertTrue("collapsed=$collapsed partial=$partial full=$full", collapsed == 0 && partial in 1 until full)
    }

    @Test
    fun itemOfAKnownUpdateIsFullOnTheFirstFrame() {
        rule.mainClock.autoAdvance = false
        show(available())
        frames(2)
        val firstFrame = slotHeight()
        rule.mainClock.advanceTimeBy(2000)

        assertTrue(firstFrame > 0)
        assertEquals(firstFrame, slotHeight())
    }

    private fun assertPillWhole() {
        val pill = pillNode()
        val results = mutableListOf<TextLayoutResult>()
        pill.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        assertEquals(1, layout.lineCount)
        assertTrue(!layout.didOverflowHeight)
        assertTrue((0 until layout.lineCount).none { layout.isLineEllipsized(it) })
        assertTrue(layout.getLineRight(0) <= layout.multiParagraph.width + 0.5f)
        val pillBounds = pill.getUnclippedBoundsInRoot()
        val drawerBounds = rule.onNodeWithTag(itemTag).getUnclippedBoundsInRoot()
        assertTrue("pill=$pillBounds item=$drawerBounds", pillBounds.right <= drawerBounds.right && pillBounds.left >= drawerBounds.left)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun pillStaysWholeInsideTheDrawerAtLargeFont() {
        show(available(), fontScale = 1.3f)

        assertPillWhole()
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun pillStaysWholeInsideTheDrawerAtLargeFontInRussian() {
        show(available(), fontScale = 1.3f)

        assertPillWhole()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun pillStaysWholeInsideTheClassicDrawerAtLargeFont() {
        show(available(), classic = true, fontScale = 1.3f)

        assertPillWhole()
    }

    private fun labelNode(text: String, tag: String) =
        rule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first()
    }

    private fun insets(label: SemanticsNodeInteraction, tag: String): Pair<Dp, Dp> {
        val item = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val text = label.getUnclippedBoundsInRoot()
        return (text.top - item.top) to (item.bottom - text.bottom)
    }

    @Test
    fun atRegularFontTheItemIsAsTallAsSettings() {
        show(available(), fontScale = 1.0f)

        assertEquals(height(settingsTag), height(itemTag))
        assertEquals(1, layoutOf(labelNode("Update available", itemTag)).lineCount)
    }

    @Test
    fun atLargeFontTheLabelWrapsToTwoLinesAndTheItemGrowsWithSettingsInsets() {
        show(available(), fontScale = 1.3f)

        val label = labelNode("Update available", itemTag)
        val layout = layoutOf(label)
        assertEquals(2, layout.lineCount)
        assertTrue((0 until layout.lineCount).none { layout.isLineEllipsized(it) })
        assertTrue(!layout.didOverflowHeight)
        assertTrue(height(itemTag) > height(settingsTag))
        val (updateTop, updateBottom) = insets(label, itemTag)
        val (settingsTop, settingsBottom) = insets(labelNode("Settings", settingsTag), settingsTag)
        assertEquals("top", settingsTop.value, updateTop.value, 1f)
        assertEquals("bottom", settingsBottom.value, updateBottom.value, 1f)
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
    fun russianLabelFollowsTheLocale() {
        show(available())

        rule.onNodeWithTag(TesseraDrawerItemTags.row("Доступно обновление")).assertIsDisplayed()
        pillNode().assert(hasText("0.18.0"))
    }

    @Test
    fun releaseVersionComesFromTheStateOfTheRelease() {
        show(AppUpdateState.Available(testRelease(version = "1.2.3", sizeBytes = SIZE_25_MB)))

        pillNode().assert(hasText("1.2.3"))
        assertEquals("25 MB", Formatter.formatShortFileSize(rule.activity, SIZE_25_MB))
    }

    private var settingsOpened = 0

    private fun showList(repository: FakeAppUpdateRepository) {
        val viewModel = AppUpdateViewModel(repository)
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                ProvideAppUpdate(viewModel, installedVersion = "0.17.1") {
                    val drawer = rememberDrawerState(DrawerValue.Open)
                    drawerState = drawer
                    Surface {
                        NotesListScreen(
                            state = classicContentState(),
                            drawerState = drawer,
                            snackbarHostState = SnackbarHostState(),
                            onQueryChange = {},
                            onTagToggle = {},
                            onToggleViewMode = {},
                            onCreateNote = {},
                            onExpandSearch = {},
                            onToggleSelectAll = {},
                            onExitSelectionMode = {},
                            onRestoreNotes = {},
                            onOpenSettings = { settingsOpened++ },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun sheetCount() = rule.onAllNodes(hasTestTag(AppUpdateTags.Sheet)).fetchSemanticsNodes().size

    @Test
    fun tapOnTheItemClosesTheDrawerAndOpensOneSheetOverTheList() {
        val repository = FakeAppUpdateRepository(available())
        showList(repository)

        rule.onNodeWithTag(itemTag).performClick()
        rule.waitUntil(5_000) { drawerState?.currentValue == DrawerValue.Closed }
        rule.waitForIdle()

        assertEquals(DrawerValue.Closed, drawerState?.currentValue)
        assertEquals(1, sheetCount())
        assertEquals(listOf(true), repository.sheetCalls)
        assertEquals(0, settingsOpened)
    }

    @Test
    fun doubleTapOnTheItemOpensOneSheet() {
        val repository = FakeAppUpdateRepository(available())
        showList(repository)

        rule.onNodeWithTag(itemTag).performClick()
        rule.onNodeWithTag(itemTag).performClick()
        rule.waitUntil(5_000) { drawerState?.currentValue == DrawerValue.Closed }
        rule.waitForIdle()

        assertEquals(1, sheetCount())
        assertEquals(listOf(true), repository.sheetCalls)
    }
}
