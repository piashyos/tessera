package app.tessera.ui.classic

import android.app.Activity
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.Role
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import app.tessera.ui.notes.hex
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ClassicMaterialAppTest : AppearanceAppTest() {

    private var imeWithHardKeyboard: String = "0"

    @Before
    fun classicOffBefore() {
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
        }
        imeWithHardKeyboard = d.shell("settings get secure show_ime_with_hard_keyboard").trim().ifEmpty { "0" }
        d.shell("settings put secure show_ime_with_hard_keyboard 1")
    }

    @After
    fun classicOffAfter() {
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
        }
        d.shell("settings put secure show_ime_with_hard_keyboard ${if (imeWithHardKeyboard == "null") "0" else imeWithHardKeyboard}")
    }

    private fun seed() {
        folder("f-work", "Work", color = "blue", icon = "lucide:briefcase")
        note("n-3", "Compost", tags = listOf("garden"), folder = "f-work", body = "Brown and green layers")
        note("n-2", "Meeting notes", tags = listOf("work"), body = "Quarterly plan")
        note("n-1", "Packing list", tags = listOf("travel", "garden"), body = "Passport, charger")
        tagStyle("travel", "orange", "lucide:plane")
    }

    private fun classicSaved() = runBlocking { prefs.classicMaterial.first() }

    private fun dark() = runBlocking { prefs.themeMode.first() } == ThemeMode.DARK

    private fun classicSwitch(): Boolean? = d.nodes()
        .firstOrNull {
            UiTestTags.AppearanceRoot in it.tags && it.toggled != null &&
                (it.desc == s(R.string.settings_classic_material_title) || UiTestTags.AppearanceClassicRow in it.tags)
        }
        ?.toggled

    private fun backgroundRows(): List<String> = listOf(
        R.string.settings_gradient_title, R.string.settings_background_motion_title, R.string.settings_grain_title,
    ).map(::s).filter { t -> d.texts(t).any { d.onScreen(it) } }

    private fun tapClassicRow() {
        d.tap(d.await("the classic row") { d.byTag(UiTestTags.AppearanceClassicRow).firstOrNull { d.onScreen(it) } })
    }

    private fun backToList() {
        d.back()
        d.await("Settings") { d.byTag(UiTestTags.SettingsRoot).firstOrNull() }
        d.settle(500)
        d.back()
        d.await("the list") { d.byTag(UiTestTags.NotesListRoot).firstOrNull() }
        d.awaitTrue("the drawer button") { d.descs(s(R.string.folders_open_drawer)).any { d.onScreen(it) && it.bounds.top < d.screenHeight() / 3 } }
        d.settle(800)
    }

    private data class ListChrome(
        val statusPx: Int,
        val barDp: Float,
        val menu: Rect,
        val fab: Rect?,
        val fabLabel: UiNode?,
        val glassSearch: UiNode?,
        val glassFolders: UiNode?,
        val pill: UiNode?,
        val painted: Rect?,
        val firstCard: Rect?,
        val fieldOnList: UiNode?,
        val besidePill: Int?,
    )

    private fun chrome(what: String): ListChrome {
        val nodes = d.nodes()
        val h = d.screenHeight()
        val w = d.screenWidth()
        val status = d.statusBarBottom()
        val menu = nodes.filter { it.desc == s(R.string.folders_open_drawer) && d.onScreen(it) && it.bounds.top < h / 3 }
            .minByOrNull { it.bounds.top } ?: error("$what: no drawer button in the top bar; ${d.visibleTexts()}")
        val list = d.verticalScrollers().filter { it.left >= 0 && it.width() >= w * 9 / 10 && it.top > status }
            .minByOrNull { it.top } ?: error("$what: no list")
        val fab = nodes.firstOrNull { it.tag == UiTestTags.CreateNoteFab && d.onScreen(it) }?.bounds
        val label = nodes.firstOrNull { it.text == s(R.string.notes_create_note_extended) && d.onScreen(it) }
        val glassSearch = nodes.firstOrNull { it.text == s(R.string.search_hint) && d.onScreen(it) && it.bounds.top > h / 2 }
        val glassFolders = nodes.firstOrNull { it.desc == s(R.string.folders_open_drawer) && d.onScreen(it) && it.bounds.top > h / 2 }
        val pill = d.searchPill()
        val card = nodes.filter { it.tag?.startsWith("note_card_") == true && d.onScreen(it) && it.bounds.top > status }
            .minByOrNull { it.bounds.top }?.bounds
        return ListChrome(
            statusPx = status,
            barDp = d.toDp(list.top - status),
            menu = menu.bounds,
            fab = fab,
            fabLabel = label,
            glassSearch = glassSearch,
            glassFolders = glassFolders,
            pill = pill,
            painted = pill?.let { d.paintedPill(it, dark()) },
            firstCard = card,
            fieldOnList = nodes.firstOrNull { it.editable && d.onScreen(it) },
            besidePill = pill?.let { d.screenshot().getPixel(d.dp(4f), it.bounds.centerY()) },
        ).also { d.log("chrome $what: $it; list $list; screen ${w}x$h; nav ${d.navBarBottom()}") }
    }

    private fun assertClassicList(c: ListChrome, what: String) {
        assertNotNull("$what: the search pill at the top of the list", c.pill)
        val pill = c.pill!!
        assertEquals("$what: the pill is a button", Role.Button, pill.role)
        assertTrue("$what: the pill is not a text field", !pill.editable)
        assertNull("$what: no text field on the list", c.fieldOnList)
        assertEquals("$what: the pill is SearchBarDefaults.InputFieldHeight (56 dp)", 56f, d.toDp(pill.bounds.height()), 1f)
        assertNotNull("$what: the pill is painted surfaceBright", c.painted)
        val painted = c.painted!!
        assertEquals("$what: the painted pill is 56 dp tall", 56f, d.toDp(painted.height()), 1f)
        assertNotNull("$what: a card under the pill", c.firstCard)
        val card = c.firstCard!!
        assertEquals("$what: the pill's left edge is flush with the cards ($painted vs $card)", 0f, d.toDp(painted.left - card.left), 1f)
        assertEquals("$what: the pill's right edge is flush with the cards ($painted vs $card)", 0f, d.toDp(painted.right - card.right), 1f)
        assertTrue("$what: the drawer button is inside the pill", painted.contains(c.menu.centerX(), c.menu.centerY()))
        assertEquals("$what: the drawer button is centred in the pill", 0f, d.toDp(c.menu.centerY() - painted.centerY()), 1f)
        val container = d.systemColor("surface_container", dark())
        assertTrue(
            "$what: the bar beside the pill is surfaceContainer: ${hex(c.besidePill ?: 0)} vs ${hex(container)}",
            c.besidePill != null && sameColor(c.besidePill, container),
        )
        assertNotNull("$what: the FAB is there", c.fab)
        assertNotNull("$what: the FAB is extended, with \"${s(R.string.notes_create_note_extended)}\"", c.fabLabel)
        val fab = c.fab!!
        assertTrue("$what: the FAB's label is inside the FAB", fab.contains(c.fabLabel!!.bounds))
        assertEquals("$what: the FAB is 56 dp tall (ExtendedFabPrimaryTokens.ContainerHeight)", 56f, d.toDp(fab.height()), 1f)
        assertEquals("$what: the FAB is 16 dp from the right edge", 16f, d.toDp(d.screenWidth() - fab.right), 1f)
        assertEquals("$what: the FAB is 16 dp above the navigation bar", 16f, d.toDp(d.screenHeight() - d.navBarBottom() - fab.bottom), 1f)
        assertNull("$what: no glass search pill at the bottom", c.glassSearch)
        assertNull("$what: no glass folders button at the bottom", c.glassFolders)
    }

    private fun assertTesseraList(c: ListChrome, what: String) {
        assertEquals("$what: the Tessera top bar is 56 dp", 56f, c.barDp, 1f)
        assertNotNull("$what: the glass search pill at the bottom", c.glassSearch)
        assertNotNull("$what: the glass folders button at the bottom", c.glassFolders)
        assertNull("$what: no extended FAB label", c.fabLabel)
        assertNull("$what: no search pill at the top", c.pill)
    }

    @Test
    fun theSwitchTurnsTheListClassicWithoutLeavingAppearanceAndBack() {
        seed()
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        assertTesseraList(chrome("off at start"), "off at start")
        d.shot("inv-list-off-before")

        openSettings()
        openAppearance()
        assertEquals("the switch is off", false, classicSwitch())
        assertTrue("off: the background rows are there", backgroundRows().isNotEmpty())
        val activity: Activity? = d.activity()
        tapClassicRow()
        d.awaitTrue("classic saved, the switch on") { classicSaved() && classicSwitch() == true }
        d.settle(1_000)
        assertSame("the switch does not recreate the activity", activity, d.activity())
        assertTrue("still on Appearance", d.byTag(UiTestTags.AppearanceRoot).isNotEmpty())
        assertTrue("classic: the classic row is still on the screen", d.byTag(UiTestTags.AppearanceClassicRow).any { d.onScreen(it) })
        assertEquals("classic: the background rows are hidden", emptyList<String>(), backgroundRows())
        d.shot("inv-appearance-on")

        backToList()
        assertClassicList(chrome("on"), "on")
        d.shot("inv-list-on")

        openSettings()
        openAppearance()
        tapClassicRow()
        d.awaitTrue("classic off, the switch off") { !classicSaved() && classicSwitch() == false }
        d.settle(1_000)
        assertSame("switching back does not recreate the activity either", activity, d.activity())
        assertTrue("still on Appearance after switching off", d.byTag(UiTestTags.AppearanceRoot).isNotEmpty())
        assertTrue("off again: the background rows are back", backgroundRows().isNotEmpty())
        d.shot("inv-appearance-off-again")

        backToList()
        assertTesseraList(chrome("off again"), "off again")
        d.shot("inv-list-off-again")
    }

    @Test
    fun classicSurvivesRecreatingTheActivityAndANewLaunch() {
        seed()
        theme(ThemeMode.DARK)
        d.launch()
        openSettings()
        openAppearance()
        tapClassicRow()
        d.awaitTrue("classic on") { classicSaved() && classicSwitch() == true }

        val first = d.activity()
        d.ui { first!!.recreate() }
        val second = d.await("a new activity", 30_000) { d.activity()?.takeIf { it !== first } }
        assertNotSame(first, second)
        d.await("Appearance after the recreation", 30_000) { d.byTag(UiTestTags.AppearanceRoot).firstOrNull() }
        d.settle(1_000)
        assertEquals("recreated: the switch is still on", true, classicSwitch())
        assertEquals("recreated: the background rows stay hidden", emptyList<String>(), backgroundRows())
        backToList()
        assertClassicList(chrome("recreated"), "recreated")
        d.shot("inv-list-recreated")

        d.close()
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        assertClassicList(chrome("a new launch"), "a new launch")
        d.shot("inv-list-relaunched")
    }

    private fun topCard(): Int? {
        val barBottom = d.statusBarBottom() + d.dp(56f)
        return d.nodes().filter { it.tag?.startsWith("note_card_l-") == true && d.onScreen(it) && it.bounds.top >= barBottom }
            .minByOrNull { it.bounds.top }?.tag?.removePrefix("note_card_l-")?.toIntOrNull()
    }

    @Test
    fun theListKeepsItsScrollWhenClassicIsTurnedOn() {
        repeat(24) { i -> note("l-%02d".format(i), "Long list %02d".format(i), body = "Row %02d".format(i)) }
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("l-23") != null }
        val list = d.byTag(UiTestTags.NotesListRoot).first().bounds
        repeat(3) { d.drag(list.centerX(), d.screenHeight() * 3 / 4, d.screenHeight() / 3) }
        d.settle(800)
        val before = topCard()
        d.log("scroll: top card before l-$before")
        d.shot("r53-before")
        assertNotNull("the list scrolled to a card", before)
        assertTrue("the list did scroll (l-23 is the first card): l-$before", before!! < 20)
        openSettings()
        openAppearance()
        tapClassicRow()
        d.awaitTrue("classic on") { classicSaved() && classicSwitch() == true }
        backToList()
        d.settle(800)
        val after = topCard()
        d.log("scroll: top card after classic on l-$after")
        d.shot("r53-after")
        assertNotNull("a card at the top after classic", after)
        assertTrue("the scroll survives turning classic on: l-$before before, l-$after after", abs(after!! - before) <= 1)
    }

    @Test
    fun theListKeepsItsScrollThroughAppearanceWithoutASwitch() {
        repeat(24) { i -> note("l-%02d".format(i), "Long list %02d".format(i), body = "Row %02d".format(i)) }
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("l-23") != null }
        val list = d.byTag(UiTestTags.NotesListRoot).first().bounds
        repeat(3) { d.drag(list.centerX(), d.screenHeight() * 3 / 4, d.screenHeight() / 3) }
        d.settle(800)
        val before = topCard()
        assertNotNull("the list scrolled to a card", before)
        assertTrue("the list did scroll: l-$before", before!! < 20)
        openSettings()
        openAppearance()
        backToList()
        d.settle(800)
        val after = topCard()
        d.log("scroll control (no switch): l-$before before, l-$after after")
        assertNotNull("a card at the top", after)
        assertTrue("the scroll survives a visit to Appearance: l-$before before, l-$after after", abs(after!! - before) <= 1)
    }

    private fun quickTap(n: UiNode) {
        val (x, y) = n.bounds.centerX() to n.bounds.centerY()
        val down = SystemClock.uptimeMillis()
        d.inject(down, MotionEvent.ACTION_DOWN, x, y, down)
        Thread.sleep(40)
        d.lift(down, x, y)
        d.settle(800)
    }

    private fun longPressThenLeave(n: UiNode, dx: Int, dy: Int) {
        val (x, y) = n.bounds.centerX() to n.bounds.centerY()
        val down = SystemClock.uptimeMillis()
        d.inject(down, MotionEvent.ACTION_DOWN, x, y, down)
        Thread.sleep(1_000)
        for (i in 1..12) {
            Thread.sleep(16)
            d.inject(down, MotionEvent.ACTION_MOVE, x + dx * i / 12, y + dy * i / 12)
        }
        Thread.sleep(100)
        d.lift(down, x + dx, y + dy)
        d.settle(800)
    }

    private fun closePopup() {
        if (!d.popupOpen()) return
        d.back()
        d.awaitTrue("the popup closed") { !d.popupOpen() }
    }

    @Test
    fun aTagChipTapAfterALongPressThatLeftTheChipIsNotLost() {
        runBlocking { prefs.setClassicMaterial(true) }
        seed()
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        showTagRow("travel")
        assertEquals("travel is not selected at start", false, chip("travel")?.selected)

        longPressThenLeave(chip("travel")!!, dx = 0, dy = d.dp(160f))
        val popupAfterOff = d.popupOpen()
        d.log("long press dragged off the chip: popup $popupAfterOff, travel ${chip("travel")?.selected}")
        d.shot("r22-after-long-press-off")
        assertTrue("the long press opened the tag's popup", popupAfterOff)
        closePopup()
        assertEquals("the long press did not select the chip", false, chip("travel")?.selected)
        quickTap(chip("travel")!!)
        d.awaitTrue("the quick tap selects travel") { chip("travel")?.selected == true }
        d.await("the list filtered by travel") { if (d.card("n-2") == null && d.card("n-1") != null) Unit else null }
        d.shot("r22-after-quick-tap")
        quickTap(chip("travel")!!)
        d.awaitTrue("a second quick tap clears travel") { chip("travel")?.selected == false }

        longPressThenLeave(chip("travel")!!, dx = -d.dp(120f), dy = 0)
        d.log("long press dragged along the row: popup ${d.popupOpen()}, travel ${chip("travel")?.selected}")
        closePopup()
        quickTap(chip("travel")!!)
        d.awaitTrue("after a long press dragged along the row the quick tap selects travel") { chip("travel")?.selected == true }

        quickTap(chip("travel")!!)
        d.awaitTrue("travel cleared") { chip("travel")?.selected == false }
        d.longPress(chip("travel")!!)
        d.awaitTrue("a long press released in place opens the popup") { d.popupOpen() }
        closePopup()
        assertEquals("a long press released in place does not toggle the chip", false, chip("travel")?.selected)
        quickTap(chip("travel")!!)
        d.awaitTrue("after a long press in place the quick tap selects travel") { chip("travel")?.selected == true }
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

    private fun popupCard(): Rect = d.byTag(UiTestTags.PopupCard).first().bounds

    private fun assertNear(what: String, expected: Int, actual: Int, tolerance: Int) =
        assertTrue("$what: expected $expected ± $tolerance px, was $actual", abs(expected - actual) <= tolerance)

    @Test
    fun thePopupSheetHoldsTheNavigationBarInsideAndSitsOnTheFormatBar() {
        runBlocking { prefs.setClassicMaterial(true) }
        seed()
        note("n-ed", "Editor note", body = "First line of the note\n\nSecond line")
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        val nav = d.navBarBottom()
        val h = d.screenHeight()
        val w = d.screenWidth()
        d.log("navigation: ${d.shell("settings get secure navigation_mode").trim()}, nav bar $nav px, screen ${w}x$h")

        showTagRow("travel")
        d.longPress(chip("travel")!!)
        d.awaitTrue("the tag popup") { d.popupOpen() }
        d.settle(800)
        val card = popupCard()
        val footer = setOf(s(R.string.folders_save), s(R.string.folders_cancel))
        val inside = d.nodes().filter { it.inPopup && it.text in footer && d.onScreen(it) }
        val lowest = inside.maxByOrNull { it.bounds.bottom }!!
        d.log("tag popup: card $card, lowest \"${lowest.text}${lowest.desc}\" ${lowest.bounds}")
        d.shot("popup-nav-tag-sheet")
        assertNear("the sheet reaches the bottom edge of the screen", h, card.bottom, 2)
        assertNear("the sheet spans the width of a phone (max 640 dp)", w, card.width(), 2)
        assertTrue("the sheet's content stays above the navigation bar ($nav px): ${lowest.bounds}", lowest.bounds.bottom <= h - nav + 1)
        closePopup()
        d.tap(d.card("n-ed")!!)
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor") { editor() }
        d.settle(800)
        val top = d.byTag(UiTestTags.EditorTopBar).first().bounds
        d.log("editor top bar $top, status ${d.statusBarBottom()}")
        assertEquals("the editor's top app bar is 64 dp under the status bar", 64f, d.toDp(top.bottom - d.statusBarBottom()), 1f)
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.lineCount - 1
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(line) + 40f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        val ime = d.awaitIme()
        val bar = d.await("the format bar") { d.byTag(UiTestTags.EditorBottomBar).firstOrNull { d.onScreen(it) } }.bounds
        d.log("format bar $bar, keyboard top $ime")
        d.shot("popup-nav-format-bar")
        assertEquals("the format bar is a bottom app bar of 80 dp (BottomAppBarTokens.ContainerHeight)", 80f, d.toDp(bar.height()), 1f)
        assertNear("the format bar sits on the keyboard", ime, bar.bottom, 3)

        d.tap(d.await("the format menu button") { d.descs(s(R.string.toolbar_more)).firstOrNull { d.onScreen(it) && bar.contains(it.bounds.centerX(), it.bounds.centerY()) } })
        d.awaitTrue("the format sheet") { d.popupOpen() }
        d.settle(800)
        val sheet = popupCard()
        val barNow = d.byTag(UiTestTags.EditorBottomBar).first { d.onScreen(it) }.bounds
        d.log("format sheet $sheet over the bar $barNow, keyboard ${d.imeTop()}")
        d.shot("popup-nav-format-sheet")
        assertNear("the format sheet stands right on the format bar", barNow.top, sheet.bottom, 3)
        assertNear("the format sheet spans the width", w, sheet.width(), 2)
        assertTrue("the format bar stays under the sheet, above the keyboard", abs(barNow.bottom - (d.imeTop() ?: barNow.bottom)) <= 3)
    }
}
