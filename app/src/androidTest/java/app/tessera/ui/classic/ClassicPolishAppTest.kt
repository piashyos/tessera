package app.tessera.ui.classic

import android.graphics.Rect
import androidx.compose.ui.semantics.Role
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import app.tessera.ui.notes.hex
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ClassicPolishAppTest : AppearanceAppTest() {

    private var imeWithHardKeyboard = "0"

    @Before
    fun classicOn() {
        imeWithHardKeyboard = d.shell("settings get secure show_ime_with_hard_keyboard").trim().takeIf { it == "1" } ?: "0"
        d.shell("settings put secure show_ime_with_hard_keyboard 1")
        runBlocking {
            prefs.setClassicMaterial(true)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
        }
    }

    @After
    fun classicOff() {
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setThemeStyle(ThemeStyle.TONAL_SPOT)
            prefs.clearRecentSearches()
        }
        d.shell("settings put secure show_ime_with_hard_keyboard $imeWithHardKeyboard")
    }

    private fun classicSaved() = runBlocking { prefs.classicMaterial.first() }

    private fun dark() = runBlocking { prefs.themeMode.first() } == ThemeMode.DARK

    private fun field(): UiNode? = d.nodes().firstOrNull { it.editable && d.onScreen(it) }

    private fun focused(): UiNode? = d.nodes().firstOrNull { it.focused && d.onScreen(it) }

    private fun searchOpen() = d.descs(s(R.string.search_close)).any { d.onScreen(it) }

    private fun longList() {
        repeat(24) { i -> note("l-%02d".format(i), "Long list %02d".format(i), body = "Row %02d".format(i)) }
    }

    private fun shown(id: String): Boolean = d.card(id)?.let { d.onScreen(it) && it.bounds.bottom > d.statusBarBottom() && it.bounds.top < d.screenHeight() } == true

    private fun scrollDown() {
        val list = d.byTag(UiTestTags.NotesListRoot).first().bounds
        repeat(2) { d.drag(list.centerX(), d.screenHeight() * 3 / 4, d.screenHeight() / 3) }
        d.settle(800)
    }

    private fun assertPillHidden(what: String) {
        val hint = d.searchHint()
        d.log("$what: hint ${hint?.bounds}, status ${d.statusBarBottom()}")
        assertTrue("$what: the pill went up with the list: ${hint?.bounds}", hint == null || hint.bounds.bottom <= d.statusBarBottom() + 2)
    }

    private fun assertSameEdges(what: String, a: Rect, b: Rect) {
        assertEquals("$what: left $a vs $b", 0f, d.toDp(a.left - b.left), 1f)
        assertEquals("$what: right $a vs $b", 0f, d.toDp(a.right - b.right), 1f)
        assertEquals("$what: top $a vs $b", 0f, d.toDp(a.top - b.top), 1f)
        assertEquals("$what: bottom $a vs $b", 0f, d.toDp(a.bottom - b.bottom), 1f)
    }

    private fun assertQuietList(what: String) {
        val pill = d.await("$what: the pill") { d.searchPill() }
        assertEquals("$what: the pill is a button", Role.Button, pill.role)
        assertTrue("$what: the pill is not a text field", !pill.editable)
        assertNull("$what: no text field on the list", field())
        assertNull("$what: nothing has the focus on the list", focused())
        d.settle(1_500)
        assertNull("$what: no keyboard on the list", d.imeTop())
    }

    private fun backToList() {
        repeat(3) {
            if (!searchOpen()) return@repeat
            d.back()
            d.settle(700)
        }
        d.awaitTrue("the list after the search") { !searchOpen() && d.searchPill() != null }
    }

    @Test
    fun thePillOpensSearchWithoutFocusOnTheListAndTheSearchFieldTakesTheKeyboard() {
        note("n-3", "Compost", body = "Brown and green layers")
        note("n-2", "Meeting notes", body = "Quarterly plan")
        note("n-1", "Packing list", body = "Passport, charger")
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("n-1") != null }
        assertQuietList("at start")
        val pill = d.searchPill()!!
        val onList = d.await("the painted pill on the list") { d.paintedPill(pill, dark()) }
        d.shot("polish-pill-list")

        d.tap(pill)
        d.awaitTrue("the search screen") { searchOpen() }
        val ime = d.awaitIme()
        val input = d.await("the search field") { field() }
        val onSearch = d.await("the painted pill on the search screen") { d.paintedPill(input, dark()) }
        d.log("pill on the list $onList, on the search $onSearch, keyboard $ime, field ${input.bounds}")
        d.shot("polish-pill-search-ime")
        assertTrue("the search field has the focus", input.focused)
        assertSameEdges("the pill stays in place from the list to the search", onSearch, onList)
        d.type("plan")
        d.awaitTrue("the typed text lands in the field without a tap") { field()?.text?.contains("plan") == true }

        backToList()
        assertQuietList("back from the search")
        d.shot("polish-pill-back")

        d.tap(d.searchPill()!!)
        d.awaitTrue("the search again") { searchOpen() }
        d.awaitIme()
        assertTrue("the field has the focus the second time too", field()?.focused == true)
        backToList()
    }

    @Test
    fun thePillScrollsAwayAndComesBackInTheMiddleOfTheList() {
        longList()
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("l-23") != null }
        val status = d.statusBarBottom()
        assertNotNull("the pill at start", d.searchPill())
        scrollDown()
        d.shot("polish-pill-scrolled-away")
        assertPillHidden("scrolled down")
        assertTrue("the list scrolled: l-23 is gone", !shown("l-23"))

        val list = d.byTag(UiTestTags.NotesListRoot).first().bounds
        d.drag(list.centerX(), d.screenHeight() / 2, d.screenHeight() / 2 + d.dp(150f))
        d.settle(800)
        val back = d.await("the pill back after a short scroll up") { d.searchPill()?.takeIf { it.bounds.top >= status } }
        d.shot("polish-pill-scrolled-back")
        d.log("pill back ${back.bounds}, status $status")
        assertEquals("the pill is back whole", 56f, d.toDp(back.bounds.height()), 1f)
        assertTrue("still in the middle of the list: l-23 is not back", !shown("l-23"))
        val fill = d.screenshot().getPixel(back.bounds.right - d.dp(24f), back.bounds.centerY())
        val bright = d.systemColor("surface_bright", dark())
        d.log("pill fill over the scrolled list ${hex(fill)}, surfaceBright ${hex(bright)}")
        assertTrue("over the scrolled list the pill stays surfaceBright: ${hex(fill)} vs ${hex(bright)}", sameColor(fill, bright))
    }

    @Test
    fun aLongPressAfterTheScrollShowsTheContextualBar() {
        longList()
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("l-23") != null }
        scrollDown()
        assertPillHidden("before the long press")
        val h = d.screenHeight()
        val target = d.nodes().filter { it.tag?.startsWith("note_card_l-") == true && d.onScreen(it) && it.bounds.top > h / 3 && it.bounds.bottom < h * 2 / 3 }
            .minByOrNull { it.bounds.top } ?: error("no card in the middle; ${d.visibleTexts()}")
        d.longPress(target)
        d.await("the note's sheet") { d.texts(s(R.string.note_action_select)).firstOrNull { d.onScreen(it) } }
        d.settle(800)
        d.tap(d.texts(s(R.string.note_action_select)).first { d.onScreen(it) })
        val exit = d.await("the contextual bar") { d.descs(s(R.string.notes_exit_selection)).firstOrNull { d.onScreen(it) } }
        d.settle(800)
        val now = d.descs(s(R.string.notes_exit_selection)).first { d.onScreen(it) }
        val status = d.statusBarBottom()
        d.log("contextual bar: exit ${exit.bounds} then ${now.bounds}, status $status, target ${target.tag}")
        d.shot("polish-selection-after-scroll")
        assertTrue("the contextual bar is under the status bar, not scrolled away: ${now.bounds}", now.bounds.top >= status - 1)
        assertEquals("the exit button sits in the middle of the 64 dp contextual bar", 32f, d.toDp(now.bounds.centerY() - status), 1f)
        d.tap(now)
        d.awaitTrue("selection over") { d.descs(s(R.string.notes_exit_selection)).none { d.onScreen(it) } }
    }

    @Test
    fun aFolderHasItsTitleBarOnTheTintedBackgroundAndThePillStaysOnTheRoot() {
        folder("f-work", "Work", color = "blue", icon = "lucide:briefcase")
        note("w-2", "Sprint review", folder = "f-work", body = "Demo and retro")
        note("w-1", "Packing list", body = "Passport, charger")
        theme(ThemeMode.LIGHT)
        d.launch()
        d.awaitTrue("the cards") { d.card("w-1") != null }
        openDrawer()
        d.tap(d.await("the folder row") { folderRowLabel("Work") })
        d.awaitTrue("the folder") { d.card("w-2") != null && d.card("w-1") == null && !drawerOpen() }
        d.settle(800)
        val status = d.statusBarBottom()
        val title = d.await("the folder's title") { d.texts("Work").firstOrNull { d.onScreen(it) && !it.inCard && it.bounds.top < d.screenHeight() / 4 } }
        val shot = d.screenshot()
        val bar = shot.getPixel(d.dp(4f), status + d.dp(8f))
        val card = d.card("w-2")!!.bounds
        val under = shot.getPixel(d.screenWidth() / 2, card.bottom + d.dp(24f))
        val container = d.systemColor("surface_container", dark())
        d.log("folder: title ${title.bounds}, bar ${hex(bar)}, under ${hex(under)}, surfaceContainer ${hex(container)}")
        d.shot("polish-folder")
        assertNull("no pill in a folder", d.searchPill())
        assertEquals("the title sits in the middle of the 64 dp bar", 32f, d.toDp(title.bounds.centerY() - status), 1f)
        assertTrue("the folder's bar is surfaceContainer: ${hex(bar)}", sameColor(bar, container))
        assertTrue("the folder's list is surfaceContainer: ${hex(under)}", sameColor(under, container))

        openDrawer()
        d.tap(d.texts(s(R.string.notes_all_notes)).first { d.onScreen(it) && !it.inCard })
        d.awaitTrue("all notes") { d.card("w-1") != null && !drawerOpen() }
        assertNotNull("the pill is back on the root", d.await("the pill") { d.searchPill() })
        assertNull("no all-notes title on the root", d.texts(s(R.string.notes_all_notes)).firstOrNull { d.onScreen(it) && !it.inCard })
    }

    private fun classicTile(): UiNode? =
        d.nodes().firstOrNull { UiTestTags.AppearanceClassicRow in it.tags && it.toggled != null && d.onScreen(it) }

    @Test
    fun theClassicTileTogglesFromEveryPartOfTheTile() {
        theme(ThemeMode.LIGHT)
        d.launch()
        openSettings()
        openAppearance()
        val probes = listOf<Pair<String, (Rect) -> Int>>(
            "the icon" to { r -> r.left + d.dp(28f) },
            "the middle" to { r -> r.centerX() },
            "the switch" to { r -> r.right - d.dp(42f) },
        )
        for ((part, x) in probes) {
            runBlocking { prefs.setClassicMaterial(true) }
            d.awaitTrue("classic on before a tap on $part") { classicTile()?.toggled == true }
            d.settle(800)
            val tile = d.byTag(UiTestTags.AppearanceClassicRow).first { d.onScreen(it) }.bounds
            val targets = d.nodes().filter { d.onScreen(it) && tile.contains(it.bounds) && (it.clickable || it.toggled != null) }
            d.log("tile $tile: ${targets.size} targets ${targets.map { "${it.role}/${it.clickable}/${it.toggled}/${it.bounds}" }}")
            d.shot("polish-tile-before-${part.substringAfter(' ')}")
            d.tap(x(tile), tile.centerY())
            d.awaitTrue("a tap on $part turns classic off") { !classicSaved() }
            d.settle(1_500)
            assertTrue("a tap on $part flips classic once, not twice", !classicSaved())
        }
    }
}
