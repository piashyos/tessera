package app.tessera.ui.notes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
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
@Config(sdk = [34], qualifiers = "ru-w411dp-h891dp-port-xxhdpi")
class JournalDrawerScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    private fun capture(name: String, classic: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                TesseraNotesDrawer(
                    drawerState = rememberDrawerState(DrawerValue.Open),
                    folderTree = classicFolderTree(),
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
        composeRule.onRoot().captureRoboImage("ui/journal/$name.png")
    }

    @Test fun drawerWithJournalTessera() = capture("drawer_journal_tessera", classic = false)

    @Test fun drawerWithJournalClassic() = capture("drawer_journal_classic", classic = true)
}
