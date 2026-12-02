package app.tessera.ui.notes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.FolderId
import app.tessera.ui.notes.components.TesseraNotesDrawer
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
class ClassicDrawerScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, selectedFolder: FolderId? = null) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                OpenDrawer(selectedFolder)
            }
        }
        composeRule.onRoot().captureRoboImage("ui/notes/$name.png")
    }

    @Composable
    private fun OpenDrawer(selectedFolder: FolderId?) {
        TesseraNotesDrawer(
            drawerState = rememberDrawerState(DrawerValue.Open),
            folderTree = classicFolderTree(),
            selectedFolderId = selectedFolder,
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

    @Test fun drawerLight() = capture("classic_drawer_light", darkTheme = false)

    @Test fun drawerDark() = capture("classic_drawer_dark", darkTheme = true)

    @Test fun drawerFolderSelectedLight() =
        capture("classic_drawer_folder_light", darkTheme = false, selectedFolder = FolderId("projects"))
}
