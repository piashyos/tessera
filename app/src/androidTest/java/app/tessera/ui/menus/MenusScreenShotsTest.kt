package app.tessera.ui.menus

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.tessera.MembersSheetTags
import app.tessera.core.ui.tessera.TesseraMenuTags
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.NoteEditorScreen
import app.tessera.ui.editor.NoteEditorState
import app.tessera.ui.editor.cover.QaPhotos
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

internal const val MenusQaDir = "/data/local/tmp/menus-icons-qa"

class MenusScreenShotsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val ua get() = InstrumentationRegistry.getInstrumentation().uiAutomation
    private var scene by mutableStateOf<NoteEditorState?>(null)
    private var colors: ColorScheme? = null
    private val problems = mutableListOf<String>()

    private fun s(id: Int) = compose.activity.getString(id)

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }

    private fun append(text: String) {
        val fds = ua.executeShellCommandRw("tee -a $MenusQaDir/measure.txt")
        ParcelFileDescriptor.AutoCloseOutputStream(fds[1]).use { it.write(text.toByteArray()) }
        ParcelFileDescriptor.AutoCloseInputStream(fds[0]).use { it.readBytes() }
    }

    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

    private fun SemanticsNode.box(): String {
        val p = positionOnScreen
        return "${p.x.roundToInt()},${p.y.roundToInt()},${(p.x + size.width).roundToInt()},${(p.y + size.height).roundToInt()}"
    }

    private fun glyphBox(v: ImageVector): Rect {
        fun boxes(g: VectorGroup): List<Rect> = g.flatMap { n ->
            when (n) {
                is VectorPath -> listOf(n.pathData.toPath().getBounds())
                is VectorGroup -> boxes(n)
            }
        }
        val all = boxes(v.root)
        return Rect(all.minOf { it.left }, all.minOf { it.top }, all.maxOf { it.right }, all.maxOf { it.bottom })
    }

    private fun logGlyphs() {
        val glyphs = mapOf(
            "Image" to TesseraIcons.Image, "ImageOff" to TesseraIcons.ImageOff, "Users" to TesseraIcons.Users,
            "Lock" to TesseraIcons.Lock, "Logout" to TesseraIcons.Logout, "Trash" to TesseraIcons.Trash,
            "Pencil" to TesseraIcons.Pencil, "FolderAdd" to TesseraIcons.FolderAdd,
        )
        append(
            glyphs.entries.joinToString("\n", postfix = "\n") { (name, v) ->
                val b = glyphBox(v)
                "glyph $name viewport ${v.viewportWidth}x${v.viewportHeight} default ${v.defaultWidth.value}x${v.defaultHeight.value} " +
                    "bbox ${b.left},${b.top},${b.right},${b.bottom}"
            },
        )
    }

    private fun shoot(name: String, expectedGroups: Int) {
        compose.waitForIdle()
        Thread.sleep(900)
        compose.waitForIdle()
        shell("screencap -p $MenusQaDir/$name.png")
        val groups = compose.onAllNodesWithTag(TesseraMenuTags.Group, useUnmergedTree = true).fetchSemanticsNodes()
        val items = compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(TesseraMenuTags.Group))).fetchSemanticsNodes()
        val c = colors ?: error("no colour scheme")
        append(
            buildString {
                appendLine("== $name density ${compose.activity.resources.displayMetrics.density}")
                appendLine(
                    "color surfaceContainerHigh ${hex(c.surfaceContainerHigh)} surfaceContainerLow ${hex(c.surfaceContainerLow)} " +
                        "surfaceContainer ${hex(c.surfaceContainer)} surface ${hex(c.surface)} background ${hex(c.background)} " +
                        "error ${hex(c.error)} onSurface ${hex(c.onSurface)} onSurfaceVariant ${hex(c.onSurfaceVariant)}",
                )
                groups.forEach { appendLine("group ${it.box()}") }
                items.forEach { appendLine("item ${it.box()} ${it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") ?: ""}") }
            },
        )
        if (groups.size != expectedGroups) problems += "$name: ${groups.size} groups on the screen, expected $expectedGroups"
    }

    private fun show(state: NoteEditorState) {
        scene = state
        compose.waitForIdle()
        Thread.sleep(2_500)
        compose.waitForIdle()
    }

    private fun editorMenu(name: String, state: NoteEditorState, expectedGroups: Int) {
        show(state)
        compose.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        shoot(name, expectedGroups)
    }

    private fun member(id: String, name: String, role: ShareRole, at: Long) =
        ShareMember(UserId(id), name, "$id@example.com", null, role, at)

    private fun note(id: String, updatedAt: Long = 1_000) = NoteEditorState(
        noteId = id,
        content = "A note with a cover\nSecond line of the note",
        isPinned = true,
        cover = QaPhotos.mountains.cover(),
        updatedAt = updatedAt,
        isLoading = false,
    )

    private fun pass(classic: Boolean, dark: Boolean) {
        shell("mkdir -p $MenusQaDir")
        val look = "${if (classic) "classic" else "tessera"}-${if (dark) "dark" else "light"}"
        compose.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                colors = MaterialTheme.colorScheme
                val state = scene
                if (state != null) {
                    key(state) {
                        NoteEditorScreen(
                            state = state,
                            onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                        )
                    }
                }
            }
        }
        logGlyphs()
        editorMenu("$look-editor-private-pinned-cover", note("qa-private").copy(isOwner = true), 3)
        editorMenu("$look-editor-shared-owner-cover", note("qa-owner").copy(isShared = true, myRole = ShareRole.OWNER), 3)
        editorMenu("$look-editor-shared-viewer-cover", note("qa-viewer").copy(isShared = true, myRole = ShareRole.VIEWER), 1)

        val sheet = note("qa-members").copy(
            isShared = true,
            myRole = ShareRole.OWNER,
            currentUserId = "u-owner",
            members = listOf(
                member("u-owner", "Vera Owner", ShareRole.OWNER, 1),
                member("u-ann", "Ann Viewer", ShareRole.VIEWER, 2),
                member("u-ben", "Ben Viewer", ShareRole.VIEWER, 3),
            ),
            membersSheetVisible = true,
        )
        show(sheet)
        compose.onAllNodesWithTag(MembersSheetTags.Root, useUnmergedTree = true).fetchSemanticsNodes().let {
            if (it.isEmpty()) problems += "$look: the members sheet is not on the screen"
        }
        compose.onAllNodesWithText(s(R.string.members_role_viewer)).onFirst().performClick()
        shoot("$look-members-role", 2)

        show(sheet.copy(updatedAt = 2_000))
        compose.onAllNodesWithText(s(R.string.members_role_editor)).onFirst().performClick()
        shoot("$look-members-invite", 1)

        assertEquals("problems ($look)", emptyList<String>(), problems)
    }

    @Test
    fun tesseraLight() = pass(classic = false, dark = false)

    @Test
    fun tesseraDark() = pass(classic = false, dark = true)

    @Test
    fun classicLight() = pass(classic = true, dark = false)

    @Test
    fun classicDark() = pass(classic = true, dark = true)
}
