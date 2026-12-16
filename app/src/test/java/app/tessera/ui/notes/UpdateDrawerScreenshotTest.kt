package app.tessera.ui.notes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import app.tessera.ui.notes.components.TesseraNotesDrawer
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.available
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
class UpdateDrawerScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun folders(count: Int) =
        List(count) { FolderTreeNode(Folder(id = FolderId("f$it"), name = "Folder $it", parentId = null, createdAt = it.toLong()), emptyList()) }

    private fun capture(
        name: String,
        darkTheme: Boolean,
        classic: Boolean = false,
        tree: List<FolderTreeNode> = classicFolderTree(),
        fontScale: Float? = null,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            val provided = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(
                LocalDensity provides provided,
                LocalAppUpdate provides AppUpdateUi(available()) {},
            ) {
                TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = classic) {
                    TesseraNotesDrawer(
                        drawerState = rememberDrawerState(DrawerValue.Open),
                        folderTree = tree,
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
        }
        rule.onRoot().captureRoboImage("ui/update/$name.png")
    }

    @Test fun drawerLight() = capture("update_drawer_light", darkTheme = false)

    @Test fun drawerDark() = capture("update_drawer_dark", darkTheme = true)

    @Test fun classicDrawerLight() = capture("classic_update_drawer_light", darkTheme = false, classic = true)

    @Test fun classicDrawerDark() = capture("classic_update_drawer_dark", darkTheme = true, classic = true)

    @Test fun drawerThirtyFoldersLight() = capture("update_drawer_30_folders_light", darkTheme = false, tree = folders(30))

    @Test
    fun classicDrawerThirtyFoldersLight() =
        capture("classic_update_drawer_30_folders_light", darkTheme = false, classic = true, tree = folders(30))

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun drawerLargeFontLight() = capture("update_drawer_font13_light", darkTheme = false, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun classicDrawerLargeFontLight() =
        capture("classic_update_drawer_font13_light", darkTheme = false, classic = true, fontScale = 1.3f)

    @Test
    fun drawerLargeFontWideLight() = capture("update_drawer_font13_w411_light", darkTheme = false, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-port-xxhdpi")
    fun drawerLargeFontRuLight() = capture("update_drawer_font13_ru_w360_light", darkTheme = false, fontScale = 1.3f)
}
