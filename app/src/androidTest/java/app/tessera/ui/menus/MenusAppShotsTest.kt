package app.tessera.ui.menus

import android.os.ParcelFileDescriptor
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.tessera.TesseraMenuTags
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteFolderCrossRef
import app.tessera.ui.editor.cover.QaPhotos
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

@HiltAndroidTest
class MenusAppShotsTest : AppearanceAppTest() {
    private val problems = mutableListOf<String>()

    @After
    fun restoreSkin() {
        runBlocking { prefs.setClassicMaterial(false) }
    }

    private fun append(text: String) {
        val fds = d.ua.executeShellCommandRw("tee -a $MenusQaDir/measure.txt")
        ParcelFileDescriptor.AutoCloseOutputStream(fds[1]).use { it.write(text.toByteArray()) }
        ParcelFileDescriptor.AutoCloseInputStream(fds[0]).use { it.readBytes() }
    }

    private fun shoot(name: String, expectedGroups: Int? = null) {
        d.settle(900)
        d.shell("screencap -p $MenusQaDir/$name.png")
        val nodes = d.nodes().filter { d.onScreen(it) }
        val groups = nodes.filter { it.tag == TesseraMenuTags.Group }
        val items = nodes.filter { it.clickable && TesseraMenuTags.Group in it.tags }
        val texts = nodes.filter { it.text.isNotEmpty() && TesseraMenuTags.Group in it.tags }
        fun box(r: android.graphics.Rect) = "${r.left},${r.top},${r.right},${r.bottom}"
        append(
            buildString {
                appendLine("== $name density ${d.density}")
                groups.forEach { appendLine("group ${box(it.bounds)}") }
                items.forEach { appendLine("item ${box(it.bounds)}") }
                texts.forEach { appendLine("text ${box(it.bounds)} ${it.text}") }
            },
        )
        if (expectedGroups != null && groups.size != expectedGroups) {
            problems += "$name: ${groups.size} groups on the screen, expected $expectedGroups"
        }
    }

    private fun seed() = runBlocking {
        folder("f-work", "Work", color = "blue", icon = "lucide:briefcase")
        folder("f-proj", "Projects", parent = "f-work")
        folder("f-home", "Home", color = "green", icon = "lucide:house")
        val now = System.currentTimeMillis()
        val cover = QaPhotos.mountains.cover()
        noteDao.upsert(
            NoteEntity(
                id = "n-cover", title = "Pinned with a cover", content = "Pinned with a cover\nSecond line of the note",
                isPinned = true, createdAt = now, updatedAt = now, deletedAt = null, syncedAt = now, ownerId = null,
                coverPhotoId = cover.photoId, coverImageUrl = cover.imageUrl, coverColor = cover.color,
                coverAuthorName = cover.authorName, coverAuthorUrl = cover.authorUrl,
            ),
        )
        noteDao.upsert(
            NoteEntity(
                id = "n-trash", title = "Old draft", content = "Old draft in the trash", isPinned = false, createdAt = now - 5_000,
                updatedAt = now - 5_000, deletedAt = now - 1_000, syncedAt = now - 5_000, ownerId = null,
            ),
        )
        note("n-plain", "Weekend plan", folder = "f-home", body = "Weekend plan\nMarket and a walk")
        folderDao.assignNote(NoteFolderCrossRef(noteId = "n-cover", folderId = "f-work"))
    }

    private fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            problems += "$name: ${t.message?.take(300)}"
            d.log("step $name FAILED: $t")
            runCatching { d.shell("screencap -p $MenusQaDir/FAILED-$name.png") }
            repeat(3) { if (d.activity() != null && d.byTag(UiTestTags.NotesListRoot).isEmpty()) d.back() }
        }
    }

    private fun pass(classic: Boolean, mode: ThemeMode) {
        d.shell("mkdir -p $MenusQaDir")
        theme(mode)
        runBlocking { prefs.setClassicMaterial(classic) }
        seed()
        val look = "app-${if (classic) "classic" else "tessera"}-${mode.name.lowercase()}"
        d.launch()
        step("$look-drawer") {
            openDrawer()
            shoot("$look-drawer")
            openFolderMenu("Work")
            shoot("$look-folder-menu-root", 2)
            d.back()
            d.settle(600)
            if (!drawerOpen()) openDrawer()
            if (folderRowLabel("Projects") == null) d.tap(folderRowLabel("Work") ?: error("no Work row"))
            d.settle(800)
            if (!drawerOpen()) openDrawer()
            if (folderRowLabel("Projects") != null) {
                openFolderMenu("Projects")
                shoot("$look-folder-menu-sub", 2)
                d.back()
                d.settle(600)
            } else {
                problems += "$look: no Projects row in the drawer"
            }
        }
        step("$look-trash") {
            if (!drawerOpen()) openDrawer()
            d.tap(d.texts(s(R.string.drawer_trash)).first { d.onScreen(it) && !it.inCard })
            d.await("the trashed note") { d.card("n-trash") }
            shoot("$look-trash")
            openDrawer()
            d.tap(d.texts(s(R.string.notes_all_notes)).first { d.onScreen(it) && !it.inCard })
            d.awaitTrue("all notes") { d.card("n-cover") != null && !drawerOpen() }
        }
        step("$look-editor") {
            d.tap(d.await("the pinned card") { d.card("n-cover") })
            d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
            d.settle(4_000)
            shoot("$look-editor-cover")
            d.tap(d.byTag(UiTestTags.EditorOverflow).first { d.onScreen(it) })
            d.await("the menu") { d.texts(s(R.string.editor_delete)).firstOrNull { d.onScreen(it) } }
            shoot("$look-editor-menu-cover")
            d.back()
            d.settle(600)
        }
        d.close()
        assertEquals("problems ($look)", emptyList<String>(), problems)
    }

    @Test
    fun tesseraLight() = pass(classic = false, ThemeMode.LIGHT)

    @Test
    fun tesseraDark() = pass(classic = false, ThemeMode.DARK)

    @Test
    fun classicLight() = pass(classic = true, ThemeMode.LIGHT)

    @Test
    fun classicDark() = pass(classic = true, ThemeMode.DARK)
}
