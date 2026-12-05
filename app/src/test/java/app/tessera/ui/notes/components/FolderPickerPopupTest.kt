package app.tessera.ui.notes.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import dev.chrisbanes.haze.HazeState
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
class FolderPickerPopupTest {
    @get:Rule
    val rule = createComposeRule()

    private fun folder(name: String, parent: String? = null) =
        Folder(id = FolderId(name), name = name, parentId = parent?.let(::FolderId), createdAt = 0L)

    private val tree =
        listOf(
            FolderTreeNode(folder("Zeta"), listOf(folder("Zeta-b", "Zeta"), folder("Zeta-a", "Zeta"))),
            FolderTreeNode(folder("Alpha"), emptyList()),
        )

    private fun show(classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        FolderPickerPopup(
                            visible = true,
                            folders = tree.flatMap { listOf(it.folder) + it.children },
                            onPick = {},
                            onDismiss = {},
                            hazeState = remember { HazeState() },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(name: String) = rule.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun followsTreeOrderAndIndentsSubfolders(classic: Boolean, stepDp: Float) {
        show(classic)
        val order = listOf("Zeta", "Zeta-b", "Zeta-a", "Alpha")
        val tops = order.map { bounds(it).top }
        assertEquals(tops.sorted(), tops)
        val density = rule.density.density
        val step = bounds("Zeta-b").left - bounds("Zeta").left
        assertEquals(stepDp * density, step, 1f)
        assertEquals(bounds("Zeta-b").left, bounds("Zeta-a").left, 0.5f)
        assertEquals(bounds("Zeta").left, bounds("Alpha").left, 0.5f)
        assertTrue(step > 0f)
    }

    @Test fun treeOrderAndIndent_classic() = followsTreeOrderAndIndentsSubfolders(true, 16f)

    @Test fun treeOrderAndIndent_tessera() = followsTreeOrderAndIndentsSubfolders(false, 20f)
}
