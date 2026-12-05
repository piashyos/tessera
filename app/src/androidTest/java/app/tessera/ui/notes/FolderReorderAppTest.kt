package app.tessera.ui.notes

import android.os.SystemClock
import android.view.MotionEvent
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.domain.repository.FolderRepository
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.sleepUntil
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal const val FolderShotDir = "/data/local/tmp/folder-reorder-qa"

abstract class FolderDrawerAppTest : AppearanceAppTest() {

    @Inject lateinit var folders: FolderRepository

    internal var skinName = "tessera"
    private var animationsSlowed = false
    private var fontScaled = false

    @Before
    fun folderShotDir() {
        d.shell("mkdir -p $FolderShotDir")
    }

    @After
    fun restoreDevice() {
        if (animationsSlowed) slowAnimations(false)
        if (fontScaled) fontScale(1.0f)
        runBlocking { prefs.setClassicMaterial(false) }
    }

    internal fun useSkin(classic: Boolean) {
        skinName = if (classic) "classic" else "tessera"
        runBlocking { prefs.setClassicMaterial(classic) }
    }

    internal fun slowAnimations(on: Boolean) {
        d.shell("settings put global animator_duration_scale ${if (on) 10 else 1}")
        animationsSlowed = on
    }

    internal fun fontScale(scale: Float) {
        d.shell("settings put system font_scale $scale")
        fontScaled = scale != 1.0f
    }

    internal fun shot(name: String) {
        d.shell("screencap -p $FolderShotDir/$name.png")
        d.log("shot $name")
    }

    internal fun row(name: String): UiNode =
        d.await("the drawer row \"$name\"") { d.byTag(TesseraDrawerItemTags.row(name)).firstOrNull { d.onScreen(it) } }

    internal fun label(name: String): UiNode = d.await("the label of the drawer row \"$name\"") {
        d.nodes().firstOrNull { it.text == name && TesseraDrawerItemTags.row(name) in it.tags && d.onScreen(it) }
    }

    internal fun more(name: String): UiNode = d.await("\"${s(R.string.folders_more)}\" of \"$name\"") {
        d.nodes().firstOrNull { it.desc == s(R.string.folders_more) && TesseraDrawerItemTags.row(name) in it.tags && d.onScreen(it) }
    }

    internal fun menuShown() = d.texts(s(R.string.folders_edit)).any { d.onScreen(it) }

    internal fun structure(): List<String> = runBlocking { folders.observeFolderTree().first() }
        .flatMap { node -> listOf(node.folder.name) + node.children.map { "${node.folder.name}/${it.name}" } }

    internal fun shownOrder(names: List<String>): List<String> = names.sortedBy { row(it).bounds.top }

    internal fun awaitTree(expected: List<String>) {
        runCatching { d.await("the tree $expected", 6_000) { structure().takeIf { it == expected } } }
        assertEquals("$skinName: the folder tree in Room", expected, structure())
    }

    internal fun awaitShown(expected: List<String>) {
        runCatching { d.await("the rows in the order $expected", 6_000) { shownOrder(expected).takeIf { it == expected } } }
        assertEquals("$skinName: the drawer rows top to bottom", expected, shownOrder(expected))
    }

    internal fun assertFits(names: List<String>) {
        val footer = row(s(R.string.settings_title)).bounds.top
        val height = row(names.first()).bounds.height()
        names.forEach {
            val b = row(it).bounds
            d.log("$skinName row \"$it\" $b, footer top $footer")
            check(b.bottom <= footer && abs(b.height() - height) <= 2) {
                "$skinName: the row \"$it\" $b is not whole above the footer ($footer, row height $height): the seed does not fit this screen"
            }
        }
    }

    internal fun pitchOf(name: String, above: String): Int {
        val b = row(name).bounds
        return b.height() + b.top - row(above).bounds.bottom
    }

    internal fun press(at: UiNode, lifts: String, dx: Int = 0, dy: Int = 0, steps: Int = 24) {
        val rest = label(lifts).bounds.left
        val x = at.bounds.centerX()
        val y = at.bounds.centerY()
        var ux = x
        var uy = y
        val t0 = SystemClock.uptimeMillis()
        d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
        try {
            val left = d.await("\"$lifts\" lifted under the held finger (its label left of $rest)", 4_000) {
                label(lifts).bounds.left.takeIf { rest - it >= 2 }
            }
            d.log("$skinName: \"$lifts\" lifted, its label moved from $rest to $left")
            var t = SystemClock.uptimeMillis()
            if (dx != 0 || dy != 0) {
                for (i in 1..steps) {
                    t += 16
                    sleepUntil(t)
                    ux = x + dx * i / steps
                    uy = y + dy * i / steps
                    d.inject(t0, MotionEvent.ACTION_MOVE, ux, uy, t)
                }
            }
            Thread.sleep(400)
        } finally {
            d.lift(t0, ux, uy)
        }
        d.settle(1_200)
    }
}

abstract class FolderReorderAppTest(private val classic: Boolean) : FolderDrawerAppTest() {

    @Before
    fun skin() {
        useSkin(classic)
    }

    private fun seedTwo() {
        folder("f-alpha", "Alpha")
        folder("f-bravo", "Bravo")
        note("n-alpha", "Apricot", folder = "f-alpha")
        note("n-bravo", "Blueberry", folder = "f-bravo")
    }

    private fun opensAlpha() = !drawerOpen() && d.card("n-alpha") != null && d.card("n-bravo") == null

    private fun nothingWritten() {
        assertNull("$skinName: Alpha has no position", folderRow("f-alpha")?.position)
        assertNull("$skinName: Bravo has no position", folderRow("f-bravo")?.position)
    }

    @Test
    fun aRootWithASubfolderMovesDownPastAnotherRootAsABlockAndTheOrderOutlivesTheActivity() {
        folder("f-alpha", "Alpha")
        folder("f-kid", "Alpha kid", parent = "f-alpha")
        folder("f-bravo", "Bravo")
        note("n-alpha", "Apricot", folder = "f-alpha")
        note("n-bravo", "Blueberry", folder = "f-bravo")
        d.launch()
        openDrawer()
        d.tap(row("Alpha"))
        d.awaitTrue("Alpha opened") { opensAlpha() }
        openDrawer()
        val rows = listOf("Alpha", "Alpha kid", "Bravo")
        assertFits(rows)
        assertEquals(listOf("Alpha", "Alpha/Alpha kid", "Bravo"), structure())

        press(row("Alpha"), lifts = "Alpha", dy = pitchOf("Bravo", above = "Alpha kid"))

        awaitTree(listOf("Bravo", "Alpha", "Alpha/Alpha kid"))
        awaitShown(listOf("Bravo", "Alpha", "Alpha kid"))
        assertEquals("$skinName: the subfolder keeps its parent", "f-alpha", folderRow("f-kid")?.parentId)
        assertTrue("$skinName: the subfolder is still indented", label("Alpha kid").bounds.left > label("Alpha").bounds.left)
        assertTrue("$skinName: the drawer stays open after the drop", drawerOpen())
        assertTrue("$skinName: the open folder stays open", d.card("n-alpha") != null && d.card("n-bravo") == null)
        shot("$skinName-block-dropped")

        d.close()
        d.launch()
        openDrawer()
        awaitShown(listOf("Bravo", "Alpha", "Alpha kid"))
        assertEquals(listOf("Bravo", "Alpha", "Alpha/Alpha kid"), structure())
    }

    @Test
    fun aSubfolderMovesUnderARootWithoutSubfoldersAndNeverAboveTheFirstRoot() {
        folder("f-alpha", "Alpha")
        folder("f-bravo", "Bravo")
        folder("f-kid", "Bravo kid", parent = "f-bravo")
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Bravo", "Bravo kid"))
        assertEquals(listOf("Alpha", "Bravo", "Bravo/Bravo kid"), structure())

        press(row("Bravo kid"), lifts = "Bravo kid", dy = -pitchOf("Bravo", above = "Alpha"))

        awaitTree(listOf("Alpha", "Alpha/Bravo kid", "Bravo"))
        awaitShown(listOf("Alpha", "Bravo kid", "Bravo"))
        assertEquals("$skinName: the subfolder's new parent in Room", "f-alpha", folderRow("f-kid")?.parentId)
        assertTrue("$skinName: still a subfolder, indented", label("Bravo kid").bounds.left > label("Alpha").bounds.left)
        shot("$skinName-subfolder-dropped")
        val written = folderRow("f-kid")!!.updatedAt

        val kid = row("Bravo kid").bounds
        press(row("Bravo kid"), lifts = "Bravo kid", dy = -(kid.top - row("Alpha").bounds.top) - d.dp(48f))

        awaitTree(listOf("Alpha", "Alpha/Bravo kid", "Bravo"))
        awaitShown(listOf("Alpha", "Bravo kid", "Bravo"))
        assertEquals("$skinName: a drop on the same place writes nothing", written, folderRow("f-kid")!!.updatedAt)
    }

    @Test
    fun aLongPressWithoutMovingOpensNothingAndATapOpensTheFolder() {
        seedTwo()
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Bravo"))

        press(row("Alpha"), lifts = "Alpha")
        Thread.sleep(800)

        assertTrue("$skinName: the drawer stays open after a long press", drawerOpen())
        assertNotNull("$skinName: the list is not filtered to Alpha", d.card("n-bravo"))
        assertFalse("$skinName: no menu", menuShown())
        assertEquals(listOf("Alpha", "Bravo"), structure())
        nothingWritten()

        d.tap(row("Alpha"))
        d.awaitTrue("$skinName: a tap opens Alpha") { opensAlpha() }
    }

    @Test
    fun aLongPressOnTheMenuButtonOpensNoMenuAndStartsTheDrag() {
        seedTwo()
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Bravo"))

        d.tap(more("Alpha"))
        d.awaitTrue("$skinName: a tap on the menu button opens the menu") { menuShown() }
        d.back()
        d.awaitTrue("the menu closed") { !menuShown() }
        if (!drawerOpen()) openDrawer()

        press(more("Alpha"), lifts = "Alpha")
        Thread.sleep(800)
        assertFalse("$skinName: a long press on the menu button opens no menu", menuShown())
        assertTrue("$skinName: the drawer stays open", drawerOpen())
        assertNotNull("$skinName: the folder did not open", d.card("n-bravo"))
        nothingWritten()

        press(more("Alpha"), lifts = "Alpha", dy = pitchOf("Bravo", above = "Alpha"))
        awaitTree(listOf("Bravo", "Alpha"))
        awaitShown(listOf("Bravo", "Alpha"))
        assertFalse("$skinName: the drag from the menu button opens no menu", menuShown())
    }

    @Test
    fun aSidewaysMoveDuringTheDragKeepsTheDrawerOpenWhileTheSameSwipeBeforeItClosesIt() {
        seedTwo()
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Bravo"))
        val dx = -row("Bravo").bounds.width() / 2

        val b = row("Bravo").bounds
        val t0 = SystemClock.uptimeMillis()
        d.inject(t0, MotionEvent.ACTION_DOWN, b.centerX(), b.centerY(), t0)
        for (i in 1..8) {
            sleepUntil(t0 + i * 16L)
            d.inject(t0, MotionEvent.ACTION_MOVE, b.centerX() + dx * i / 8, b.centerY(), t0 + i * 16L)
        }
        d.lift(t0, b.centerX() + dx, b.centerY(), t0 + 9 * 16L)
        d.settle(800)
        d.awaitTrue("$skinName: a swipe on a folder row closes the drawer, as before") { !drawerOpen() }
        openDrawer()

        press(row("Alpha"), lifts = "Alpha", dx = dx, steps = 8)
        Thread.sleep(800)

        assertTrue("$skinName: the drawer stays open after a sideways move during the drag", drawerOpen())
        assertEquals(listOf("Alpha", "Bravo"), structure())
        nothingWritten()
    }
}

@HiltAndroidTest
class FolderReorderTesseraAppTest : FolderReorderAppTest(classic = false)

@HiltAndroidTest
class FolderReorderClassicAppTest : FolderReorderAppTest(classic = true)
