package app.tessera.ui.classic

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.Role
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.data.local.entity.NoteEntity
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import app.tessera.ui.notes.mode
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ClassicTabletAppTest : AppearanceAppTest() {

    private val args = InstrumentationRegistry.getArguments()
    private var imeWithHardKeyboard = "0"
    private var rotationTouched = false
    private var accelerometer = "1"
    private var userRotation = "0"
    private var networkOff = false

    @Before
    fun tablet() {
        imeWithHardKeyboard = d.shell("settings get secure show_ime_with_hard_keyboard").trim().takeIf { it == "1" } ?: "0"
        d.shell("settings put secure show_ime_with_hard_keyboard 1")
        accelerometer = d.shell("settings get system accelerometer_rotation").trim().takeIf { it == "0" || it == "1" } ?: "1"
        userRotation = d.shell("settings get system user_rotation").trim().takeIf { it.toIntOrNull() != null } ?: "0"
        expanded()
        runBlocking {
            prefs.setClassicMaterial(true)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
        }
    }

    @After
    fun phone() {
        if (networkOff) network(true)
        if (rotationTouched) {
            d.shell("settings put system user_rotation $userRotation")
            d.shell("settings put system accelerometer_rotation $accelerometer")
        }
        d.shell("wm size reset")
        d.shell("wm density reset")
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
        }
        d.shell("settings put secure show_ime_with_hard_keyboard $imeWithHardKeyboard")
    }

    private fun expanded() {
        d.shell("wm size 2560x1600")
        d.shell("wm density 320")
        Thread.sleep(1_500)
    }

    private fun compact() {
        d.shell("wm size reset")
        d.shell("wm density reset")
        Thread.sleep(1_500)
    }

    private fun network(on: Boolean) {
        val v = if (on) "enable" else "disable"
        d.shell("svc wifi $v")
        d.shell("svc data $v")
        networkOff = !on
        Thread.sleep(1_500)
    }

    private fun density(): Float = d.activity()!!.let { a -> d.ui { a.resources.displayMetrics.density } }
    private fun px(dp: Float) = (dp * density()).roundToInt()
    private fun dpOf(px: Int) = px / density()

    private fun seedPairs(vararg ids: String) {
        ids.forEach { id -> note(id, "Note $id", body = "Body of note $id") }
    }

    private fun saved(id: String): NoteEntity? = runBlocking { noteDao.getById(id) }

    private fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)?.takeIf { it.isAttachedToWindow && it.layout != null && it.isShown }
        }
    }

    private fun editorText(): String = editor()?.let { e -> d.ui { e.text.toString() } }.orEmpty()

    private fun placeholder(): UiNode? = d.texts(s(R.string.editor_no_note_selected)).firstOrNull { d.onScreen(it) }
    private fun editorRoot(): UiNode? = d.byTag(UiTestTags.EditorRoot).firstOrNull { d.onScreen(it) }
    private fun listRoot(): UiNode? = d.byTag(UiTestTags.NotesListRoot).firstOrNull { d.onScreen(it) }

    private fun launchTwoPanes() {
        d.launch()
        d.await("the placeholder of the detail pane", 30_000) { placeholder() }
        d.settle(800)
        d.log("tablet: screen ${d.screenWidth()}x${d.screenHeight()} px, density ${density()}, ${dpOf(d.screenWidth())}dp wide")
    }

    private fun card(id: String): UiNode {
        repeat(6) {
            val c = d.card(id)
            if (c != null && d.onScreen(c) && c.bounds.top > px(120f) && c.bounds.bottom < d.screenHeight() - px(100f)) return c
            val l = listRoot()!!.bounds
            d.drag(l.centerX(), d.screenHeight() * 3 / 4, d.screenHeight() / 3)
        }
        error("card $id is not in view; ${d.visibleTexts()}")
    }

    private fun openInPane(id: String) {
        d.tap(card(id))
        d.await("note $id in the pane", 30_000) { if (editorText().contains("Body of note $id")) Unit else null }
        d.settle(800)
    }

    private fun focusEnd(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.lineCount - 1
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(line) + 40f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        d.awaitIme()
        d.ui { e.setSelection(e.length()) }
        d.settle(300)
    }

    private fun typeInPane(token: String) {
        val e = d.await("the editor") { editor() }
        focusEnd(e)
        d.type(" $token")
        d.awaitTrue("\"$token\" in the editor") { editorText().contains(token) }
    }

    private fun appendNow(token: String) {
        val e = d.await("the editor") { editor() }
        d.ui { e.text?.append(" $token") }
    }

    private fun keyboardAway() {
        if (d.imeTop() == null) return
        d.back()
        d.awaitTrue("the keyboard down") { d.imeTop() == null }
    }

    private fun closePaneWithBack() {
        keyboardAway()
        d.back()
        d.await("the placeholder after Back", 10_000) { placeholder() }
        d.settle(600)
    }

    private fun awaitSaved(id: String, what: String, ms: Long = 6_000, cond: (NoteEntity) -> Boolean) {
        val until = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < until) {
            if (saved(id)?.let(cond) == true) return
            Thread.sleep(200)
        }
        error("$what: the stored note $id is ${saved(id)}")
    }

    private fun openSheet(id: String) {
        d.longPress(card(id))
        d.await("the note's sheet") { d.texts(s(R.string.note_action_select)).firstOrNull { d.onScreen(it) } }
        d.settle(800)
    }

    private fun sheetItem(label: Int): UiNode = d.texts(s(label)).first { d.onScreen(it) }

    private fun fill(r: Rect): Int = d.screenshot().mode(r)

    private fun colorRes(name: String): Int =
        android.graphics.Color.parseColor(d.shell("cmd overlay lookup android android:color/$name").trim())

    private fun close(a: Int, b: Int, tol: Int = 6) =
        abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) <= tol &&
            abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) <= tol &&
            abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) <= tol

    private fun cardFill(id: String): Int {
        val b = card(id).bounds
        return fill(Rect(b.right - px(40f), b.bottom - px(12f), b.right - px(10f), b.bottom - px(5f)))
    }

    @Test
    fun twoPanesShowThePlaceholderOpenANoteBesideTheListAndHighlightItsCard() {
        folder("f-blue", "Blue", color = "blue")
        note("t-3", "Note t-3", folder = "f-blue", body = "Body of note t-3")
        seedPairs("t-2", "t-1")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        val list = listRoot()!!.bounds
        val ph = placeholder()!!.bounds
        d.log("two panes: list $list (${dpOf(list.width())}dp), placeholder $ph")
        d.shot("tab-light-tonal_spot-12-placeholder")
        assertTrue("the list is a pane, not the whole window: $list", list.right < d.screenWidth() * 2 / 3)
        assertTrue("the placeholder is right of the list", ph.left > list.right)
        assertNull("no editor before a note is chosen", editorRoot())
        val bright = colorRes("system_surface_bright_light")
        val opened = colorRes("system_secondary_container_light")
        val plainBefore = cardFill("t-2")
        val tintBefore = cardFill("t-3")
        d.log("fills before: t-2 ${hex(plainBefore)}, t-3 ${hex(tintBefore)}; surfaceBright ${hex(bright)}, secondaryContainer ${hex(opened)}")
        assertTrue("a plain card is surfaceBright before: ${hex(plainBefore)}", close(plainBefore, bright, 2))

        openInPane("t-2")
        val ed = editorRoot()!!.bounds
        d.log("opened t-2: editor $ed, list ${listRoot()?.bounds}")
        d.shot("tab-light-tonal_spot-12-open")
        assertTrue("the editor is right of the list: $ed vs $list", ed.left >= list.right - px(4f))
        assertNull("the placeholder is gone", placeholder())
        assertNotNull("the list stays beside it", d.card("t-1")?.takeIf { d.onScreen(it) })
        val open = cardFill("t-2")
        d.log("t-2 open: ${hex(open)}")
        assertTrue("the open card is secondaryContainer: ${hex(open)} vs ${hex(opened)}", close(open, opened, 2))
        assertTrue("another card stays plain", close(cardFill("t-1"), bright, 2))

        openInPane("t-3")
        val tinted = cardFill("t-3")
        d.log("t-3 (folder colour) open: ${hex(tinted)}, before ${hex(tintBefore)}")
        assertTrue("the open card wins over the folder tint: ${hex(tinted)}", close(tinted, opened, 2))
        assertTrue("t-2 is plain again", close(cardFill("t-2"), bright, 2))
    }

    @Test
    fun theListPaneHasTheSearchPillFlushWithItsCardsOnTheTintedBackground() {
        seedPairs("i-2", "i-1")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("i-2")
        keyboardAway()
        val list = listRoot()!!.bounds
        val pill = d.await("the search pill in the list pane") { d.searchPill() }
        val painted = d.await("the painted pill") { d.paintedPill(pill, false, list.left, list.right) }
        val cards = d.nodes().filter { it.tag?.startsWith("note_card_") == true && d.onScreen(it) }.map { it.bounds }
        d.log("list pane $list, pill ${pill.bounds}, painted $painted, cards $cards")
        d.shot("tab-light-tonal_spot-12-pill")
        assertTrue("the pill is in the list pane: ${pill.bounds} vs $list", pill.bounds.left >= list.left && pill.bounds.right <= list.right)
        assertEquals("the pill is a button", Role.Button, pill.role)
        assertTrue("the pill is not a text field", !pill.editable)
        assertNull("no text field in the list pane", d.nodes().firstOrNull { it.editable && d.onScreen(it) && it.bounds.right <= list.right })
        assertNull("no all-notes title in the list pane", d.texts(s(R.string.notes_all_notes)).firstOrNull { d.onScreen(it) && it.bounds.right <= list.right })
        assertEquals("the pill is 56 dp (SearchBarDefaults.InputFieldHeight)", 56f, dpOf(painted.height()), 1f)
        assertTrue("cards in the pane", cards.isNotEmpty())
        cards.forEach {
            assertEquals("the pill's left edge is flush with the card $it", 0f, dpOf(painted.left - it.left), 1f)
            assertEquals("the pill's right edge is flush with the card $it", 0f, dpOf(painted.right - it.right), 1f)
        }
        val shot = d.screenshot()
        val beside = shot.getPixel(list.left + px(4f), pill.bounds.centerY())
        val under = shot.getPixel(list.centerX(), cards.maxOf { it.bottom } + px(8f))
        val container = colorRes("system_surface_container_light")
        d.log("beside the pill ${hex(beside)}, under the cards ${hex(under)}, surfaceContainer ${hex(container)}")
        assertTrue("the bar beside the pill is surfaceContainer: ${hex(beside)}", close(beside, container, 2))
        assertTrue("the list pane is surfaceContainer: ${hex(under)}", close(under, container, 2))
    }

    @Test
    fun anEditInThePaneIsSavedOnBackOnAnotherNoteAndOnSettings() {
        seedPairs("e-3", "e-2", "e-1")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()

        openInPane("e-1")
        typeInPane("backtoken")
        closePaneWithBack()
        awaitSaved("e-1", "after Back") { it.content.contains("backtoken") }

        openInPane("e-1")
        typeInPane("swaptoken")
        keyboardAway()
        openInPane("e-2")
        awaitSaved("e-1", "after another note") { it.content.contains("swaptoken") }

        typeInPane("settingstoken")
        keyboardAway()
        openDrawer()
        d.tap(d.texts(s(R.string.settings_title)).first { d.onScreen(it) })
        d.await("Settings", 15_000) { d.byTag(UiTestTags.SettingsRoot).firstOrNull() }
        awaitSaved("e-2", "after Settings") { it.content.contains("settingstoken") }
        d.back()
        d.await("the list again") { listRoot() }
        d.await("the pane closed by leaving the list") { placeholder() }
        assertNull("no editor left open", editorRoot())
    }

    @Test
    fun aDraftFromTheFabOpensInThePaneAndAnEmptyOneLeavesNoCard() {
        seedPairs("f-2", "f-1")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        fun cards() = d.nodes().filter { n -> n.tag?.startsWith("note_card_") == true && d.onScreen(n) }.mapNotNull { it.tag }.toSet()
        val before = cards()
        val fab = d.byTag(UiTestTags.CreateNoteFab).first { d.onScreen(it) }
        val list = listRoot()!!.bounds
        d.log("FAB ${fab.bounds} in the list pane $list")
        assertTrue("the FAB belongs to the list pane", fab.bounds.right <= list.right + px(2f))
        d.tap(fab)
        d.await("the draft in the pane", 30_000) { editorRoot() }
        d.settle(1_000)
        val ed = editorRoot()!!.bounds
        assertTrue("the draft opens in the detail pane: $ed", ed.left >= list.right - px(4f))
        assertNotNull("the list stays", listRoot())
        closePaneWithBack()
        d.settle(2_000)
        assertEquals("an empty draft leaves no card", before, cards())

        d.tap(d.byTag(UiTestTags.CreateNoteFab).first { d.onScreen(it) })
        d.await("the second draft", 30_000) { editorRoot() }
        d.settle(1_000)
        typeInPane("drafttoken")
        closePaneWithBack()
        d.awaitTrue("the written draft is a card") { d.texts("drafttoken").any { d.onScreen(it) } || cards().size == before.size + 1 }
    }

    private fun aThenB(a: String, b: String) {
        openInPane(a)
        openInPane(b)
    }

    private fun assertKept(id: String, token: String, what: String, action: (NoteEntity) -> Boolean) {
        awaitSaved(id, "$what: the action and the edit") { action(it) && it.content.contains(token) }
        Thread.sleep(3_500)
        val later = saved(id)
        d.log("$what: 3.5 s later $later")
        assertTrue("$what: 3.5 s later the action still holds and the edit is there: $later", later != null && action(later) && later.content.contains(token))
    }

    private fun precheck(id: String, token: String) {
        val now = saved(id)?.content.orEmpty()
        assertTrue("the edit \"$token\" is not stored yet (the action must race the unsaved edit): $now", !now.contains(token))
    }

    @Test
    fun archivingTheOpenNoteFromTheSheetKeepsTheEditAndStaysArchived() {
        seedPairs("r-b", "r-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("r-a", "r-b")
        openSheet("r-b")
        appendNow("archtoken")
        precheck("r-b", "archtoken")
        d.tap(sheetItem(R.string.note_action_archive), settleMs = 200)
        assertKept("r-b", "archtoken", "sheet archive") { it.isArchived }
        d.await("the pane closed") { placeholder() }
    }

    @Test
    fun deletingTheOpenNoteFromTheSheetKeepsTheEditAndStaysDeleted() {
        seedPairs("d-b", "d-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("d-a", "d-b")
        openSheet("d-b")
        appendNow("deltoken")
        precheck("d-b", "deltoken")
        d.tap(sheetItem(R.string.note_action_delete), settleMs = 200)
        assertKept("d-b", "deltoken", "sheet delete") { it.deletedAt != null }
    }

    @Test
    fun archivingTheOpenNoteBySwipeKeepsTheEditAndStaysArchived() {
        seedPairs("w-b", "w-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("w-a", "w-b")
        val c = card("w-b").bounds
        val down = SystemClock.uptimeMillis()
        d.inject(down, MotionEvent.ACTION_DOWN, c.centerX(), c.centerY(), down)
        for (i in 1..15) {
            Thread.sleep(16)
            d.inject(down, MotionEvent.ACTION_MOVE, c.centerX() + px(160f) * i / 15, c.centerY())
        }
        Thread.sleep(120)
        d.lift(down, c.centerX() + px(160f), c.centerY())
        d.settle(800)
        val archive = d.await("the revealed archive action") {
            d.byTag(UiTestTags.swipeAction("w-b", "archive")).firstOrNull { d.onScreen(it) }
        }
        appendNow("swipetoken")
        precheck("w-b", "swipetoken")
        d.tap(archive, settleMs = 200)
        assertKept("w-b", "swipetoken", "swipe archive") { it.isArchived }
    }

    @Test
    fun deletingTheOpenNoteFromASelectionKeepsTheEditAndStaysDeleted() {
        seedPairs("s-b", "s-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("s-a", "s-b")
        openSheet("s-b")
        d.tap(sheetItem(R.string.note_action_select))
        val exit = d.await("selection mode") { d.descs(s(R.string.notes_exit_selection)).firstOrNull { d.onScreen(it) } }
        d.settle(600)
        val delete = d.descs(s(R.string.note_action_delete)).first { d.onScreen(it) && abs(it.bounds.centerY() - exit.bounds.centerY()) < px(8f) }
        appendNow("seltoken")
        precheck("s-b", "seltoken")
        d.tap(delete, settleMs = 200)
        assertKept("s-b", "seltoken", "selection delete") { it.deletedAt != null }
    }

    @Test
    fun pinningFromTheSheetWhileTypingInThePaneKeepsTheEditAndThePin() {
        seedPairs("p-b", "p-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("p-a", "p-b")
        openSheet("p-b")
        appendNow("pintoken")
        precheck("p-b", "pintoken")
        d.tap(sheetItem(R.string.note_action_pin), settleMs = 200)
        assertKept("p-b", "pintoken", "pin from the sheet") { it.isPinned }
        assertNotNull("the pane stays open after a pin", editorRoot())
    }

    @Test
    fun pinningWhileTheEditWaitsInTheViewModelKeepsTheEditAndThePin() {
        seedPairs("v-b", "v-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        aThenB("v-a", "v-b")
        openSheet("v-b")
        appendNow("vmtoken")
        Thread.sleep(450)
        precheck("v-b", "vmtoken")
        d.tap(sheetItem(R.string.note_action_pin), settleMs = 200)
        assertKept("v-b", "vmtoken", "pin while the edit waits in the view model") { it.isPinned }
        assertNotNull("the pane stays open after a pin", editorRoot())
    }

    @Test
    fun backWithASelectionInTheListClearsTheSelectionFirstAndKeepsThePane() {
        seedPairs("q-b", "q-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("q-b")
        openSheet("q-a")
        d.tap(sheetItem(R.string.note_action_select))
        d.await("selection mode") { d.descs(s(R.string.notes_exit_selection)).firstOrNull { d.onScreen(it) } }
        d.settle(600)
        keyboardAway()
        d.back()
        d.awaitTrue("Back leaves the selection") { d.descs(s(R.string.notes_exit_selection)).none { d.onScreen(it) } }
        assertNotNull("the pane is still open", editorRoot())
        assertTrue("q-b is still in the pane", editorText().contains("Body of note q-b"))
        d.back()
        d.await("a second Back closes the pane") { placeholder() }
    }

    @Test
    fun twoQuickTapsOpenTheSecondNoteAndOneBackReturnsToTheList() {
        seedPairs("k-b", "k-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        val a = card("k-a").bounds
        val b = card("k-b").bounds
        val t0 = SystemClock.uptimeMillis()
        d.inject(t0, MotionEvent.ACTION_DOWN, a.centerX(), a.centerY(), t0)
        d.lift(t0, a.centerX(), a.centerY(), t0 + 40)
        Thread.sleep(60)
        val t1 = SystemClock.uptimeMillis()
        d.inject(t1, MotionEvent.ACTION_DOWN, b.centerX(), b.centerY(), t1)
        val up = d.lift(t1, b.centerX(), b.centerY(), t1 + 40)
        d.log("quick taps: second down ${t1 - t0} ms after the first, up at +${up - t0} ms")
        d.await("k-b in the pane", 30_000) { if (editorText().contains("Body of note k-b")) Unit else null }
        d.settle(2_000)
        assertTrue("the second note is the one open", editorText().contains("Body of note k-b"))
        keyboardAway()
        d.back()
        d.await("one Back returns to the list (the placeholder)", 6_000) { placeholder() }
        d.settle(1_500)
        assertNull("no editor is left behind", editorRoot())
    }

    @Test
    fun offlineAClearedNoteDoesNotHoldThePane() {
        seedPairs("o-b", "o-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        network(false)
        openInPane("o-a")
        val e = d.await("the editor") { editor() }
        d.ui { e.text?.clear() }
        d.settle(200)
        val b = card("o-b").bounds
        val t = SystemClock.uptimeMillis()
        d.tap(b.centerX(), b.centerY(), settleMs = 0)
        d.await("o-b in the pane", 10_000) { if (editorText().contains("Body of note o-b")) Unit else null }
        val ms = SystemClock.uptimeMillis() - t
        d.log("offline: the pane switched ${ms} ms after the tap")
        network(true)
        assertTrue("the pane switches within 3 s offline (closing waits at most 1.5 s): $ms ms", ms <= 3_000)
    }

    @Test
    fun popupsStayInsideTheirPane() {
        note("u-b", "Note u-b", tags = listOf("travel"), body = "Body of note u-b")
        note("u-a", "Note u-a", tags = listOf("garden"), body = "Body of note u-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("u-b")
        val pane = editorRoot()!!.bounds
        val list = listRoot()!!.bounds
        d.tap(d.descs(s(R.string.editor_add_tag)).first { d.onScreen(it) && it.bounds.left >= pane.left })
        d.awaitTrue("the tag picker") { d.popupOpen() }
        d.settle(800)
        keyboardAway()
        val fromEditor = d.byTag(UiTestTags.PopupCard).first().bounds
        d.log("popup from the editor $fromEditor, detail pane $pane")
        d.shot("tab-light-tonal_spot-12-popup-detail")
        assertTrue("the editor's popup stays in the detail pane: $fromEditor vs $pane", fromEditor.left >= pane.left - px(2f) && fromEditor.right <= pane.right + px(2f))
        d.back()
        d.awaitTrue("the picker closed") { !d.popupOpen() }

        showTagRow("garden")
        d.longPress(chip("garden")!!)
        d.awaitTrue("the tag popup") { d.popupOpen() }
        d.settle(800)
        val fromList = d.byTag(UiTestTags.PopupCard).first().bounds
        d.log("popup from the list $fromList, list pane $list")
        d.shot("tab-light-tonal_spot-12-popup-list")
        assertTrue("the list's popup stays in the list pane: $fromList vs $list", fromList.left >= list.left - px(2f) && fromList.right <= list.right + px(2f))
        d.back()
    }

    @Test
    fun expandedToCompactKeepsTheOpenNoteAsOnePaneAndBackGoesToTheList() {
        seedPairs("c-b", "c-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("c-b")
        typeInPane("widthtoken")
        keyboardAway()
        compact()
        d.await("the note after expanded → compact", 30_000) { if (editorText().contains("widthtoken")) Unit else null }
        d.settle(1_000)
        val ed = editorRoot()!!.bounds
        d.log("compact: editor $ed, screen ${d.screenWidth()}, list ${listRoot()?.bounds}")
        d.shot("tab-compact-one-pane")
        assertTrue("one pane: the editor takes the width: $ed", ed.width() >= d.screenWidth() - 2)
        assertNull("no placeholder in one pane", placeholder())
        d.back()
        d.await("Back goes to the list", 10_000) { d.card("c-a")?.takeIf { d.onScreen(it) } }
        d.settle(800)
        assertNull("the editor is gone", editorRoot())
        awaitSaved("c-b", "after expanded → compact") { it.content.contains("widthtoken") }
    }

    @Test
    fun compactToExpandedKeepsTheEditorRouteFullScreen() {
        seedPairs("m-b", "m-a")
        theme(ThemeMode.LIGHT)
        compact()
        d.launch()
        d.tap(d.await("the card m-b") { d.card("m-b") })
        d.await("the editor route", 30_000) { if (editorText().contains("Body of note m-b")) Unit else null }
        d.settle(800)
        typeInPane("routetoken")
        keyboardAway()
        expanded()
        d.await("the editor after compact → expanded", 30_000) { if (editorText().contains("routetoken")) Unit else null }
        d.settle(1_000)
        val ed = editorRoot()!!.bounds
        d.log("expanded with the route: editor $ed, screen ${d.screenWidth()}x${d.screenHeight()}, list ${listRoot()?.bounds}")
        d.shot("tab-route-stays-full")
        assertTrue("the route stays full screen: $ed", ed.width() >= d.screenWidth() - 2)
        assertNull("no list pane beside the route", listRoot())
        d.back()
        d.await("Back: the list in two panes", 15_000) { placeholder() }
        awaitSaved("m-b", "after compact → expanded") { it.content.contains("routetoken") }
    }

    @Test
    fun rotatingWithAnOpenNoteKeepsItAndItsEdit() {
        seedPairs("g-b", "g-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("g-b")
        typeInPane("rotatetoken")
        keyboardAway()
        rotationTouched = true
        d.shell("settings put system accelerometer_rotation 0")
        d.shell("settings put system user_rotation 1")
        Thread.sleep(2_500)
        d.await("the note after rotation", 30_000) { if (editorText().contains("rotatetoken")) Unit else null }
        d.settle(1_000)
        val turned = editorRoot()!!.bounds
        d.log("rotated: screen ${d.screenWidth()}x${d.screenHeight()} (${dpOf(d.screenWidth())}dp wide), editor $turned, list ${listRoot()?.bounds}, placeholder ${placeholder()?.bounds}")
        d.shot("tab-rotated")
        d.shell("settings put system user_rotation 0")
        Thread.sleep(2_500)
        d.await("the note after rotating back", 30_000) { if (editorText().contains("rotatetoken")) Unit else null }
        d.settle(1_000)
        d.log("rotated back: editor ${editorRoot()?.bounds}, list ${listRoot()?.bounds}")
        d.shot("tab-rotated-back")
        assertNotNull("two panes again: the list beside the note", listRoot()?.takeIf { it.bounds.right < d.screenWidth() * 2 / 3 })
        assertTrue("the same note is open", editorText().contains("Body of note g-b"))
        awaitSaved("g-b", "after rotation") { it.content.contains("rotatetoken") }
    }

    @Test
    fun recreatingWithAClearedNoteInThePaneDoesNotDeleteIt() {
        seedPairs("r-b", "r-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("r-b")
        val e = d.await("the editor") { editor() }
        d.ui { e.text?.clear() }
        d.settle(200)
        keyboardAway()

        val activity = d.activity()!!
        d.ui { activity.recreate() }
        d.settle(2_500)
        d.await("the pane after recreation", 30_000) { editorRoot() ?: placeholder() }
        d.settle(1_000)

        assertNotNull("the cleared note is still in the repository", saved("r-b"))
    }

    private fun drawerShown() = d.texts(s(R.string.drawer_folders_section)).any { d.onScreen(it) }

    @Test
    fun theDrawerIsModalOverBothPanes() {
        seedPairs("y-b", "y-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("y-b")
        keyboardAway()
        val pane = editorRoot()!!.bounds
        val surface = colorRes("system_surface_light")
        val before = fill(Rect(pane.centerX() - px(20f), pane.bottom - px(60f), pane.centerX() + px(20f), pane.bottom - px(40f)))
        openDrawer()
        d.settle(800)
        val over = fill(Rect(pane.centerX() - px(20f), pane.bottom - px(60f), pane.centerX() + px(20f), pane.bottom - px(40f)))
        d.log("drawer over two panes: detail pane fill before ${hex(before)}, with the drawer ${hex(over)}, surface ${hex(surface)}")
        d.shot("tab-drawer-modal")
        assertTrue("the detail pane is under a scrim while the drawer is open: ${hex(over)}", !close(over, surface, 10))
        d.tap(pane.centerX(), pane.bottom - px(120f))
        d.awaitTrue("a tap outside closes the drawer") { !drawerShown() }
        assertNull("the tap on the scrim does not reach the editor (no keyboard)", d.imeTop())
        assertNotNull("the pane is still open", editorRoot())
    }

    @Test
    fun backClosesTheDrawerBeforeThePane() {
        seedPairs("z-b", "z-a")
        theme(ThemeMode.LIGHT)
        launchTwoPanes()
        openInPane("z-b")
        keyboardAway()
        openDrawer()
        d.settle(800)
        d.back()
        d.awaitTrue("Back closes the drawer") { !drawerShown() }
        d.shot("tab-back-drawer")
        assertNotNull("the pane stays open after the first Back", editorRoot())
        assertTrue("the same note", editorText().contains("Body of note z-b"))
        d.back()
        d.await("a second Back closes the pane") { placeholder() }
    }

    @Test
    fun tabletShots() {
        val mode = if (args.getString("mode") == "dark") ThemeMode.DARK else ThemeMode.LIGHT
        val style = ThemeStyle.fromName(args.getString("style"))
        val prefix = "tab-${mode.name.lowercase()}-${style.name.lowercase()}"
        runBlocking { prefs.setThemeStyle(style) }
        folder("f-home", "Home", color = "green", icon = "emoji:🏡")
        folder("f-work", "Work", color = "blue", icon = "lucide:briefcase")
        note("h-4", "Reading list", tags = listOf("ideas"), body = "# Reading list\n\nThree books for the winter")
        note("h-3", "Meeting notes", tags = listOf("work"), folder = "f-work", body = "# Meeting notes\n\nQuarterly plan and the budget")
        note("h-2", "Compost", tags = listOf("garden"), folder = "f-home", body = "# Compost\n\nBrown and green layers, turn weekly")
        note(
            "h-1", "Weekend plan", tags = listOf("travel"), folder = "f-home",
            body = "# Weekend plan\n\nSaturday: **market** and a walk in the *park*.\n\n## To do\n\n- [ ] Buy bread\n- [x] Call grandma\n\n> Slow mornings.",
        )
        theme(mode)
        launchTwoPanes()
        d.shot("$prefix-12-placeholder")
        d.tap(card("h-1"))
        d.await("the note", 30_000) { if (editorText().contains("Weekend plan")) Unit else null }
        d.settle(1_200)
        d.shot("$prefix-12-open")
        d.tap(d.descs(s(R.string.editor_add_tag)).first { d.onScreen(it) && it.bounds.left > listRoot()!!.bounds.right })
        d.awaitTrue("the tag picker") { d.popupOpen() }
        d.settle(800)
        keyboardAway()
        d.shot("$prefix-12-popup-detail")
        d.back()
        d.awaitTrue("closed") { !d.popupOpen() }
        val e = d.await("the editor") { editor() }
        focusEnd(e)
        d.settle(800)
        d.shot("$prefix-12-format-bar")
        keyboardAway()
        openDrawer()
        d.shot("$prefix-12-drawer")
        d.back()
        d.settle(800)
    }
}

private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
