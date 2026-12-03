package app.tessera.ui.classic

import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteFolderCrossRef
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.TagEntity
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.reveal
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ClassicShotsTest : AppearanceAppTest() {

    private val args = InstrumentationRegistry.getArguments()
    private val mode = if (args.getString("mode") == "dark") ThemeMode.DARK else ThemeMode.LIGHT
    private val style = ThemeStyle.fromName(args.getString("style"))
    private val classicOn = args.getString("classic") != "off"
    private val prefix = args.getString("prefix") ?: "${mode.name.lowercase()}-${style.name.lowercase()}"
    private val failed = mutableListOf<String>()
    private var imeWithHardKeyboard = "0"

    @Before
    fun prepare() {
        imeWithHardKeyboard = d.shell("settings get secure show_ime_with_hard_keyboard").trim().takeIf { it == "1" } ?: "0"
        d.shell("settings put secure show_ime_with_hard_keyboard 1")
        theme(mode)
        runBlocking {
            prefs.setClassicMaterial(classicOn)
            prefs.setThemeStyle(style)
        }
        seed()
    }

    @After
    fun restore() {
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
            prefs.clearRecentSearches()
        }
        d.shell("settings put secure show_ime_with_hard_keyboard $imeWithHardKeyboard")
    }

    private fun seed() {
        folder("f-work", "Work", color = "blue", icon = "lucide:briefcase")
        folder("f-proj", "Projects", parent = "f-work")
        folder("f-home", "Home", color = "green", icon = "emoji:🏡")
        folder("f-read", "Reading")
        noteAt("n-tbl", "Budget table", TableBody, daysAgo = 40)
        noteAt("n-6", "Reading list", "Three books for the winter", daysAgo = 20, tags = listOf("ideas"), folder = "f-read")
        noteAt("n-5", "Meeting notes", "Quarterly plan and the budget", daysAgo = 3, tags = listOf("work"), folder = "f-work")
        noteAt("n-4", "Compost", "Brown and green layers, turn weekly", daysAgo = 1, tags = listOf("garden", "ideas"), folder = "f-home")
        noteAt("n-3", "Sprint review", "Demo, retro, next goals", daysAgo = 0, tags = listOf("work"), folder = "f-proj")
        noteAt("n-2", "Packing list", "Passport, charger, sunscreen", daysAgo = 0, tags = listOf("travel", "todo"), pinned = true)
        noteAt("n-1", "Weekend plan", RichBody, daysAgo = 0, tags = listOf("todo", "travel"), folder = "f-home")
        tagStyle("travel", "orange", "lucide:plane")
        tagStyle("garden", "green", "emoji:🌱")
        tagStyle("ideas", "purple", "lucide:lightbulb")
        runBlocking {
            prefs.clearRecentSearches()
            prefs.addRecentSearch("passport")
            prefs.addRecentSearch("budget")
        }
    }

    private var stamp = System.currentTimeMillis()

    private fun noteAt(
        id: String,
        title: String,
        body: String,
        daysAgo: Int,
        tags: List<String> = emptyList(),
        folder: String? = null,
        pinned: Boolean = false,
    ) = runBlocking {
        val at = stamp - daysAgo * 86_400_000L + (stamp++ % 1000)
        noteDao.upsert(
            NoteEntity(
                id = id, title = title, content = body, isPinned = pinned, createdAt = at, updatedAt = at, deletedAt = null,
                syncedAt = at, ownerId = null,
            ),
        )
        if (tags.isNotEmpty()) {
            tagDao.insertTags(tags.map { TagEntity(id = "tag-$it", name = it) })
            tagDao.linkTagsToNote(tagDao.findByNames(tags).map { NoteTagCrossRef(noteId = id, tagId = it.id) })
        }
        if (folder != null) folderDao.assignNote(NoteFolderCrossRef(noteId = id, folderId = folder))
    }

    private fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            failed += "$name: ${t.message?.take(400)}"
            d.log("step $name FAILED: $t")
            runCatching { d.shot("$prefix-FAILED-$name") }
            runCatching { toList() }
        }
    }

    private fun finish() {
        d.log("$prefix: failed steps $failed")
        assertEquals("steps that failed ($prefix)", emptyList<String>(), failed)
    }

    private fun shot(name: String) {
        d.settle(400)
        d.shot("$prefix-$name")
        val w = d.screenWidth()
        val lines = d.nodes().filter { (it.text.isNotEmpty() || it.desc.isNotEmpty() || it.tag != null) && d.onScreen(it) }
            .distinctBy { Triple(it.text, it.desc, it.bounds) }
            .joinToString("\n") { n ->
                val b = n.bounds
                "  ${n.text.take(40).replace("\n", "⏎")}|${n.desc.take(40)}|${n.tag ?: ""}|${if (n.inPopup) "popup" else ""} " +
                    "${b.left},${b.top},${b.right},${b.bottom} ${b.width()}x${b.height()}"
            }
        d.appendMeasure("== $prefix-$name screen ${w}x${d.screenHeight()} status ${d.statusBarBottom()} nav ${d.navBarBottom()} " +
            "ime ${d.imeTop()}\n$lines\n")
    }

    private fun atList() = d.byTag(UiTestTags.NotesListRoot).isNotEmpty() && !d.popupOpen() && !drawerOpen() &&
        d.descs(s(R.string.search_close)).none { d.onScreen(it) } && d.descs(s(R.string.search_clear)).none { d.onScreen(it) } &&
        d.descs(s(R.string.notes_exit_selection)).none { d.onScreen(it) } &&
        d.byTag(UiTestTags.EditorRoot).isEmpty() && d.byTag(UiTestTags.SettingsRoot).isEmpty()

    private fun toList() {
        repeat(6) {
            if (d.activity() == null) return@repeat
            if (atList()) return
            d.back()
            d.settle(700)
        }
        if (!atList()) {
            d.close()
            d.launch()
        }
    }

    private fun closePopup() {
        if (!d.popupOpen()) return
        keyboardDown()
        if (!d.popupOpen()) return
        d.back()
        d.awaitTrue("the popup closed") { !d.popupOpen() }
    }

    private fun sheetOpen(text: String) = d.texts(text).any { d.onScreen(it) }

    private fun launch() {
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        d.settle(1_000)
    }

    @Test
    fun a_settingsAppearanceThemeLanguageLicenses() {
        runBlocking {
            noteDao.upsert(
                NoteEntity(
                    id = "n-trash", title = "Old draft", content = "Old draft in the trash", isPinned = false, createdAt = stamp,
                    updatedAt = stamp, deletedAt = stamp, syncedAt = stamp, ownerId = null,
                ),
            )
        }
        launch()
        step("settings") {
            openSettings()
            shot("10-settings")
            d.reveal(s(R.string.settings_licenses), bottomDp = 48f)
            shot("10-settings-bottom")
            d.tap(d.reveal(s(R.string.settings_licenses), bottomDp = 48f))
            d.await("the licenses", 15_000) { d.byTag(UiTestTags.LicensesRoot).firstOrNull() }
            d.settle(800)
            shot("10-licenses")
            d.back()
            d.await("Settings") { d.byTag(UiTestTags.SettingsRoot).firstOrNull() }
            d.settle(600)
        }
        step("empty-trash") {
            if (d.byTag(UiTestTags.SettingsRoot).isEmpty()) openSettings()
            d.tap(d.reveal(s(R.string.settings_data_empty_trash), bottomDp = 48f))
            d.await("the empty-trash dialog") { d.texts(s(R.string.settings_empty_trash_dialog_title)).firstOrNull { d.onScreen(it) } }
            d.settle(800)
            shot("09-dialog-empty-trash")
            d.tap(d.texts(s(R.string.settings_empty_trash_cancel)).first { d.onScreen(it) })
            d.settle(600)
        }
        step("language") {
            if (d.byTag(UiTestTags.SettingsRoot).isEmpty()) openSettings()
            d.tap(d.reveal(s(R.string.settings_section_language)).let { n ->
                d.texts(s(R.string.settings_section_language)).filter { d.onScreen(it) }.maxByOrNull { it.bounds.top } ?: n
            })
            d.awaitTrue("the language sheet") { sheetOpen(s(R.string.settings_language_ru)) }
            d.settle(800)
            shot("09-language-sheet")
            d.back()
            d.awaitTrue("the sheet closed") { !sheetOpen(s(R.string.settings_language_ru)) }
        }
        step("appearance") {
            if (d.byTag(UiTestTags.SettingsRoot).isEmpty()) openSettings()
            d.drag(d.screenWidth() / 2, d.screenHeight() / 3, d.screenHeight() * 2 / 3)
            d.drag(d.screenWidth() / 2, d.screenHeight() / 3, d.screenHeight() * 2 / 3)
            openAppearance()
            shot("01-appearance")
            d.tap(d.byTag(UiTestTags.AppearanceThemeRow).first { d.onScreen(it) })
            d.awaitTrue("the theme sheet") { sheetOpen(s(R.string.settings_theme_system)) && d.texts(s(R.string.settings_theme_system)).size >= 1 }
            d.settle(1_000)
            shot("02-theme-sheet")
            d.back()
            d.settle(800)
        }
        finish()
    }

    @Test
    fun b_listTagsTilesSelectionSheetSnackbarEmpty() {
        launch()
        step("list") {
            shot("03-list")
            showTagRow("garden")
            shot("03-list-tags")
            d.tap(chip("todo")!!)
            d.awaitTrue("todo selected") { chip("todo")?.selected == true }
            shot("03-list-tag-filter")
            d.tap(chip("todo")!!)
            d.awaitTrue("todo cleared") { chip("todo")?.selected == false }
            d.tap(d.byTag(UiTestTags.TagFilterToggle).first())
            d.settle(600)
        }
        step("scrolled") {
            d.drag(d.screenWidth() / 2, d.screenHeight() * 3 / 4, d.screenHeight() / 3)
            d.settle(800)
            shot("03-list-scrolled")
            d.drag(d.screenWidth() / 2, d.screenHeight() / 3, d.screenHeight() * 3 / 4)
            d.drag(d.screenWidth() / 2, d.screenHeight() / 3, d.screenHeight() * 3 / 4)
            d.settle(800)
        }
        step("tiles") {
            d.tap(d.descs(s(R.string.notes_toggle_view_mode)).first { d.onScreen(it) })
            d.await("the grid") { d.byTag(UiTestTags.NotesGrid).firstOrNull() }
            d.settle(800)
            shot("03-tiles")
            d.tap(d.descs(s(R.string.notes_toggle_view_mode)).first { d.onScreen(it) })
            d.settle(1_500)
        }
        step("actions-sheet") {
            d.longPress(d.card("n-5")!!)
            d.awaitTrue("the note's sheet") { sheetOpen(s(R.string.note_action_select)) }
            d.settle(800)
            shot("09-note-actions")
            d.tap(d.texts(s(R.string.note_action_select)).first { d.onScreen(it) })
            d.awaitTrue("selection mode") { d.descs(s(R.string.notes_exit_selection)).any { d.onScreen(it) } }
            d.tap(d.card("n-4")!!)
            d.settle(800)
            shot("04-selection")
            d.tap(d.descs(s(R.string.notes_exit_selection)).first { d.onScreen(it) })
            d.awaitTrue("selection mode over") { d.descs(s(R.string.notes_exit_selection)).none { d.onScreen(it) } }
        }
        step("snackbar") {
            d.longPress(d.card("n-3")!!)
            d.awaitTrue("the note's sheet") { sheetOpen(s(R.string.note_action_select)) }
            d.settle(600)
            d.tap(d.texts(s(R.string.note_action_delete)).first { d.onScreen(it) }, settleMs = 300)
            d.await("the snackbar") { d.texts(s(R.string.note_deleted)).firstOrNull { d.onScreen(it) } }
            shot("03-snackbar")
            d.settle(5_000)
        }
        step("empty") {
            openDrawer()
            d.tap(d.texts(s(R.string.notes_archive)).first { d.onScreen(it) })
            d.await("the empty archive") { d.texts(s(R.string.notes_empty_title)).firstOrNull { d.onScreen(it) } }
            d.settle(800)
            shot("03-empty")
            openDrawer()
            d.tap(d.texts(s(R.string.notes_all_notes)).first { d.onScreen(it) && !it.inCard })
            d.awaitTrue("all notes") { d.card("n-1") != null }
        }
        finish()
    }

    @Test
    fun c_searchDrawerFolderPopupsDialog() {
        launch()
        step("search") {
            d.tap(d.texts(s(R.string.search_hint)).first { d.onScreen(it) })
            d.await("the search") { d.descs(s(R.string.search_close)).firstOrNull { d.onScreen(it) } }
            d.settle(1_000)
            if (d.imeTop() == null) runCatching { d.tap(d.nodes().first { it.editable && d.onScreen(it) }); d.awaitIme() }
            shot("05-search-ime")
            keyboardDown()
            shot("05-search")
            for ((label, name) in listOf(
                R.string.search_filter_folder to "08-popup-search-folder",
                R.string.search_filter_tag to "08-popup-search-tag",
                R.string.search_filter_period to "08-popup-search-period",
            )) {
                d.tap(d.texts(s(label)).first { d.onScreen(it) })
                d.awaitTrue("the $name popup") { d.popupOpen() }
                d.settle(800)
                shot(name)
                closePopup()
            }
            d.tap(d.nodes().first { it.editable && d.onScreen(it) })
            d.type("plan")
            d.settle(1_200)
            shot("05-search-results-ime")
            keyboardDown()
            shot("05-search-results")
            toList()
        }
        step("drawer") {
            openDrawer()
            shot("06-drawer")
            d.tap(folderRowLabel("Projects") ?: folderRowLabel("Work")!!)
            d.settle(1_000)
            shot("06-folder")
            openDrawer()
            shot("06-drawer-active")
            openFolderMenu("Work")
            shot("06-drawer-menu")
            d.tap(d.texts(s(R.string.folders_edit)).first { d.onScreen(it) })
            d.awaitTrue("the folder popup") { d.popupOpen() }
            d.settle(800)
            shot("08-popup-folder")
            d.tap(nameField())
            d.awaitIme()
            shot("08-popup-folder-keyboard")
            keyboardDown()
            closePopup()
        }
        step("delete-dialog") {
            if (!drawerOpen()) openDrawer()
            openFolderMenu("Reading")
            d.tap(d.texts(s(R.string.folders_delete)).first { d.onScreen(it) })
            d.await("the dialog") { d.texts(s(R.string.folders_delete_confirm_title)).firstOrNull { d.onScreen(it) } }
            d.settle(800)
            shot("09-dialog-delete-folder")
            d.back()
            d.settle(600)
            toList()
        }
        step("tag-popup") {
            openDrawer()
            d.tap(d.texts(s(R.string.notes_all_notes)).first { d.onScreen(it) && !it.inCard })
            d.awaitTrue("all notes") { d.card("n-1") != null && !drawerOpen() }
            showTagRow("travel")
            d.longPress(chip("travel")!!)
            d.awaitTrue("the tag popup") { d.popupOpen() }
            d.settle(800)
            shot("08-popup-tag")
            closePopup()
        }
        finish()
    }

    private fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)?.takeIf { it.isAttachedToWindow && it.layout != null }
        }
    }

    private fun openNote(id: String): TesseraEditText {
        repeat(6) {
            val c = d.card(id)
            if (c != null && d.onScreen(c) && c.bounds.top > d.dp(120f) && c.bounds.bottom < d.screenHeight() - d.dp(120f)) return@repeat
            d.drag(d.screenWidth() / 2, d.screenHeight() * 3 / 4, d.screenHeight() / 3)
        }
        d.tap(d.await("the card $id") { d.card(id) })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor") { editor() }
        d.settle(1_200)
        return e
    }

    private fun moreButton() =
        d.descs(s(R.string.toolbar_more)).firstOrNull { d.onScreen(it) && !it.inPopup && it.bounds.top > d.screenHeight() / 3 }

    private fun focusEnd(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.getLineForOffset(e.text.toString().indexOf("Saturday").coerceAtLeast(0))
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(line) + 30f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        d.awaitIme()
    }

    @Test
    fun d_editorFormatBarPopupsMenuTable() {
        launch()
        lateinit var e: TesseraEditText
        step("editor") {
            e = openNote("n-1")
            shot("07-editor")
        }
        step("overflow") {
            d.tap(d.byTag(UiTestTags.EditorOverflow).first { d.onScreen(it) })
            d.await("the menu") { d.texts(s(R.string.editor_delete)).firstOrNull { d.onScreen(it) } }
            d.settle(600)
            shot("07-editor-overflow")
            d.back()
            d.settle(600)
        }
        step("tag-picker") {
            d.tap(d.descs(s(R.string.editor_add_tag)).firstOrNull { d.onScreen(it) } ?: d.texts(s(R.string.editor_add_tag)).first { d.onScreen(it) })
            d.awaitTrue("the tag picker") { d.popupOpen() }
            d.settle(1_000)
            shot("08-popup-tags")
            keyboardDown()
            shot("08-popup-tags-no-keyboard")
            closePopup()
        }
        step("format-bar") {
            focusEnd(e)
            d.await("the format bar") { moreButton() }
            d.settle(800)
            shot("07-editor-format-bar")
            d.tap(moreButton()!!)
            d.awaitTrue("the markdown sheet") { d.popupOpen() }
            d.settle(800)
            shot("08-popup-markdown")
            d.tap(moreButton()!!)
            d.awaitTrue("the markdown sheet closed") { !d.popupOpen() }
        }
        step("link") {
            if (d.imeTop() == null) focusEnd(e)
            d.ui {
                val i = e.text.toString().indexOf("market")
                e.setSelection(i, i + "market".length)
            }
            d.settle(600)
            fun link(): app.tessera.ui.notes.UiNode? {
                val more = d.descs(s(R.string.toolbar_more)).firstOrNull { d.onScreen(it) && !it.inPopup } ?: return null
                return d.descs(s(R.string.editor_link)).firstOrNull { d.onScreen(it) && !it.inPopup && it.bounds.right <= more.bounds.left - d.dp(12f) }
            }
            repeat(3) {
                if (link() == null) {
                    val from = d.descs(s(R.string.toolbar_bullet)).firstOrNull { d.onScreen(it) }
                        ?: d.descs(s(R.string.toolbar_bold)).first { d.onScreen(it) }
                    val x0 = d.screenWidth() * 3 / 5
                    d.shell("input swipe $x0 ${from.bounds.centerY()} ${x0 - d.dp(200f)} ${from.bounds.centerY()} 500")
                    d.settle(800)
                }
            }
            shot("07-editor-format-bar-scrolled")
            d.tap(d.await("the Link button") { link() })
            d.awaitTrue("the link popup") { d.popupOpen() }
            d.settle(800)
            shot("08-popup-link")
            closePopup()
            keyboardDown()
        }
        step("table") {
            toList()
            openNote("n-tbl")
            shot("07-editor-table-read")
            val ed = d.await("the table's editor") { editor() }
            val (cx, cy) = d.ui {
                val t = ed.text.toString()
                val l = ed.layout
                val a = l.getLineForOffset(t.indexOf("Monthly"))
                val b = l.getLineForOffset(t.indexOf("Updated"))
                val loc = IntArray(2).also { ed.getLocationOnScreen(it) }
                val y0 = loc[1] + ed.totalPaddingTop - ed.scrollY
                (loc[0] + ed.totalPaddingLeft + d.dp(50f)) to (y0 + (l.getLineBottom(a) + l.getLineTop(b)) / 2)
            }
            d.tap(cx, cy)
            d.awaitIme()
            d.settle(1_000)
            shot("07-editor-table-bar")
        }
        finish()
    }

    @Test
    fun e_shareWindow() {
        step("share") {
            d.shell(
                "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT https://example.com/shared-article " +
                    "-n app.tessera/.ui.share.ShareReceiverActivity",
            )
            d.await("the share sheet", 60_000) { d.texts(s(R.string.share_sheet_title)).firstOrNull { d.onScreen(it) } }
            d.settle(1_500)
            shot("11-share")
            keyboardDown()
            shot("11-share-no-keyboard")
            d.back()
            d.settle(800)
            d.back()
            d.settle(800)
        }
        finish()
    }

    private companion object {
        const val RichBody = "# Weekend plan\n\nSaturday: **market** and a walk in the *park*.\n\n" +
            "## To do\n\n- [ ] Buy bread\n- [x] Call grandma\n- [ ] Fix the bike\n\n" +
            "### Places\n\nThe old *bridge* and the river.\n\n> Slow mornings are the best ones.\n\n" +
            "1. Coffee\n2. Walk\n\nhttps://developer.android.com"
        const val TableBody = "# Budget table\n\nMonthly costs\n\n| Item | Cost |\n| --- | --- |\n| Rent | 900 |\n| Food | 300 |\n\nUpdated every month."
    }
}

internal fun AppearanceDevice.appendMeasure(text: String) {
    val fds = ua.executeShellCommandRw("tee -a $ClassicShotDir/measure.txt")
    ParcelFileDescriptor.AutoCloseOutputStream(fds[1]).use { it.write(text.toByteArray()) }
    ParcelFileDescriptor.AutoCloseInputStream(fds[0]).use { it.readBytes() }
}
