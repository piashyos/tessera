package app.tessera.ui.notes

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.TagEntity
import kotlinx.coroutines.runBlocking
import org.junit.After

abstract class SectionBackHarness : AppearanceAppTest() {

    protected var classic = false
    private var at = System.currentTimeMillis() - 600_000

    @After
    fun classicOffAfterHarness() {
        runBlocking { prefs.setClassicMaterial(false) }
    }

    protected fun design(classicMaterial: Boolean, mode: ThemeMode = ThemeMode.LIGHT) {
        classic = classicMaterial
        theme(mode)
        runBlocking { prefs.setClassicMaterial(classicMaterial) }
    }

    protected fun seed() {
        folder("f-work", "Work")
        folder("f-home", "Home")
        folder("f-drafts", "Drafts", parent = "f-work")
        runBlocking {
            noteDao.upsert(entity("n-pinned", "Pinned note", pinned = true))
            noteDao.upsert(entity("n-archive", "Archived note", archived = true))
            noteDao.upsert(entity("n-trash", "Trashed note", deleted = true))
            noteDao.upsert(entity("n-shared", "Shared note", shared = true))
            tagDao.insertTags(listOf(TagEntity(id = "tag-old", name = "old")))
            tagDao.linkTagsToNote(listOf(NoteTagCrossRef(noteId = "n-trash", tagId = "tag-old")))
        }
        note("n-draft", "Draft idea", folder = "f-drafts")
        note("n-work", "Work plan", folder = "f-work")
        note("n-work-tag", "Work urgent", tags = listOf("urgent"), folder = "f-work")
        note("n-home-plain", "Home plain", folder = "f-home")
        note("n-home", "Home urgent", tags = listOf("urgent"), folder = "f-home")
        note("n-plain", "Plain note")
    }

    private fun entity(id: String, title: String, pinned: Boolean = false, archived: Boolean = false, deleted: Boolean = false, shared: Boolean = false) =
        (at++).let { t ->
            NoteEntity(
                id = id, title = title, content = "Body of $title", isPinned = pinned, createdAt = t, updatedAt = t,
                deletedAt = if (deleted) t else null, syncedAt = t, ownerId = null, isArchived = archived,
                shareState = if (shared) NoteEntity.SHARE_STATE_SHARED else NoteEntity.SHARE_STATE_PRIVATE,
                myRole = if (shared) "OWNER" else null,
            )
        }

    protected fun noteRow(id: String): NoteEntity? = runBlocking { noteDao.getById(id) }

    protected fun header(label: String) = d.texts(label).any { d.onScreen(it) && !it.inCard && !it.inPopup }

    protected fun atAllNotes(probe: String? = "n-plain"): Boolean {
        if (d.activity() == null || drawerOpen()) return false
        val top = if (classic) header(s(R.string.search_hint)) else header(s(R.string.notes_all_notes))
        return top && (probe == null || d.card(probe) != null)
    }

    protected fun inSection(label: String, only: String) =
        d.activity() != null && !drawerOpen() && header(label) && d.card(only) != null && d.card("n-plain") == null

    protected fun selectionShown() = d.texts(ctx.getString(R.string.notes_selection_count, 1)).any { d.onScreen(it) }

    internal fun row(label: String): UiNode =
        d.byTag(TesseraDrawerItemTags.row(label)).firstOrNull { d.onScreen(it) }
            ?: drawerFolderRow(label)
            ?: error("no drawer row \"$label\": ${d.visibleTexts()}")

    private fun drawerFolderRow(name: String): UiNode? {
        val section = d.texts(s(R.string.drawer_folders_section)).firstOrNull { d.onScreen(it) } ?: return null
        return d.texts(name).firstOrNull { d.onScreen(it) && !it.inCard && !it.inPopup && it.bounds.top >= section.bounds.bottom }
    }

    protected fun openSystem(label: Int) {
        openDrawer()
        d.tap(row(s(label)))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
    }

    protected fun openFolder(name: String) {
        openDrawer()
        d.tap(row(name))
        d.awaitTrue("the drawer closed") { !drawerOpen() }
    }

    protected fun swipeDrawerOpen() {
        val y = d.nodes().filter { it.inCard && d.onScreen(it) }.minOfOrNull { it.bounds.top }
            ?.let { (it - d.dp(16f)).coerceAtLeast(d.dp(80f)) } ?: (d.screenHeight() / 2)
        val x0 = d.dp(48f)
        val x1 = d.screenWidth() * 3 / 4
        val t0 = SystemClock.uptimeMillis()
        fun inject(at: Long, action: Int, x: Int) {
            val ev = MotionEvent.obtain(t0, at, action, x.toFloat(), y.toFloat(), 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            d.ua.injectInputEvent(ev, true)
            ev.recycle()
        }
        inject(t0, MotionEvent.ACTION_DOWN, x0)
        for (i in 1..20) {
            val t = t0 + i * 16L
            while (SystemClock.uptimeMillis() < t) Thread.sleep(1)
            inject(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 20)
        }
        inject(SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x1)
        d.awaitTrue("the drawer open after a swipe") { drawerOpen() }
        d.settle(500)
    }

    protected fun openSearch() {
        val label = s(R.string.search_hint)
        d.tap(d.await("the search entry") { d.nodes().firstOrNull { (it.text == label || it.desc == label) && d.onScreen(it) && !it.inCard } })
        d.awaitTrue("the search open") { filterRowShown() }
        keyboardDown()
    }

    protected fun filterRowShown() = d.texts(s(R.string.search_filter_folder)).any { d.onScreen(it) }

    protected fun filterValue(value: String) = d.texts(value).any { d.onScreen(it) && !it.inCard && !it.inPopup }

    protected fun filterRowValue(label: Int): String? {
        val l = d.texts(s(label)).firstOrNull { d.onScreen(it) } ?: return null
        return d.nodes()
            .filter { it.text.isNotEmpty() && d.onScreen(it) && !it.inCard && !it.inPopup }
            .filter { it.bounds.left >= l.bounds.right && it.bounds.centerY() in l.bounds.top..l.bounds.bottom }
            .minByOrNull { it.bounds.left }?.text
    }

    protected fun pickTag(tag: String) {
        d.tap(d.texts(s(R.string.search_filter_tag)).first { d.onScreen(it) })
        val option = d.await("the tag option #$tag") { d.nodes().firstOrNull { it.inPopup && it.text == "#$tag" && d.onScreen(it) } }
        d.settle(400)
        d.tap(option)
        d.awaitTrue("the tag picker closed, the filter is #$tag") { !d.popupOpen() && filterValue("#$tag") }
    }

    protected fun pickFolder(name: String) {
        d.tap(d.texts(s(R.string.search_filter_folder)).first { d.onScreen(it) })
        val option = d.await("the folder option $name") { d.nodes().firstOrNull { it.inPopup && it.text == name && d.onScreen(it) } }
        d.settle(400)
        d.tap(option)
        d.awaitTrue("the folder picker closed, the filter is $name") { !d.popupOpen() && filterValue(name) }
    }

    protected fun closeSearchWithBack() {
        keyboardDown()
        d.back()
        d.awaitTrue("the search closed", 8_000) { !filterRowShown() }
    }

    protected fun openActions(id: String) {
        d.longPress(d.await("the card $id") { d.card(id)?.takeIf { d.onScreen(it) } })
        d.await("the note's actions") { d.texts(s(R.string.note_action_delete)).firstOrNull { d.onScreen(it) } }
        d.settle(400)
    }

    internal fun action(label: Int): UiNode? = d.texts(s(label)).firstOrNull { d.onScreen(it) && !it.inCard }

    protected fun select(id: String) {
        openActions(id)
        d.tap(action(R.string.note_action_select) ?: error("no Select in the note's actions: ${d.visibleTexts()}"))
        d.awaitTrue("selection mode") { selectionShown() && !d.popupOpen() }
    }

    protected fun chipSelected(tag: String) = chip(tag)?.selected == true

    protected fun selectChip(tag: String) {
        if (chip(tag) == null) showTagRow(tag)
        d.tap(chip(tag) ?: error("no chip #$tag: ${d.visibleTexts()}"))
        d.awaitTrue("the chip #$tag selected") { chipSelected(tag) }
    }
}
