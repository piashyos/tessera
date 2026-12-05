package app.tessera.ui.notes.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class FolderLiftSnapshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun folder(name: String, parent: String? = null, color: String? = null) =
        Folder(FolderId(name), name, parent?.let(::FolderId), 0L, color = color)

    private fun capture(name: String, classic: Boolean, dark: Boolean) {
        val tree = mutableStateOf(
            listOf(
                FolderTreeNode(folder("Projects", color = "blue"), listOf(folder("Roadmap", "Projects"), folder("Ideas", "Projects"))),
                FolderTreeNode(folder("Personal", color = "green"), emptyList()),
                FolderTreeNode(folder("Archive"), emptyList()),
            ),
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                TesseraNotesDrawer(
                    drawerState = rememberDrawerState(DrawerValue.Open),
                    folderTree = tree.value,
                    selectedFolderId = null,
                    selectedSystemKey = "all",
                    showSharedSection = true,
                    onSystemSelect = {},
                    onFolderSelect = {},
                    onCreateRootFolder = {},
                    onCreateSubfolder = {},
                    onDeleteFolder = {},
                    onSettingsClick = {},
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {}
                }
            }
        }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(TesseraDrawerItemTags.row("Projects")).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().performTouchInput { moveBy(Offset(0f, 70f), delayMillis = 16) }
        rule.mainClock.advanceTimeBy(1200)
        rule.activity.window.decorView.captureRoboImage("ui/notes/folder_lift_$name.png")
        rule.onRoot().performTouchInput { up() }
    }

    @Test fun classicLight() = capture("classic_light", classic = true, dark = false)

    @Test fun classicDark() = capture("classic_dark", classic = true, dark = true)

    @Test fun tesseraLight() = capture("tessera_light", classic = false, dark = false)

    @Test fun tesseraDark() = capture("tessera_dark", classic = false, dark = true)
}
