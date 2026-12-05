package app.tessera.ui.notes

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.sleepUntil
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

abstract class FolderCleanupAppTest(private val classic: Boolean) : FolderDrawerAppTest() {

    private val names = (1..16).map { "F%02d".format(it) }

    private fun id(name: String) = "f-$name"

    private class Hold(val atRest: Int, val approached: Int, val fingerStopped: Int, val settled: Int, val heldRow: Rect)

    @Before
    fun skin() {
        useSkin(classic)
    }

    private fun seedMany() {
        names.forEach { folder(id(it), it) }
        note("n-free", "Unfiled")
    }

    private val allNotes get() = s(R.string.folders_all_notes)

    private fun footerTop() = row(s(R.string.settings_title)).bounds.top

    private fun rows(): Map<String, Rect> {
        val all = d.nodes()
        return names.associateWith { n ->
            all.first { it.tag == TesseraDrawerItemTags.row(n) && d.onScreen(it) }.bounds
        }
    }

    private fun seen(top: Int, bottom: Int): List<String> =
        rows().filter { (_, b) -> b.bottom > top && b.top < bottom }.keys.toList()

    private fun inView(name: String, top: Int, bottom: Int): Boolean {
        val b = row(name).bounds
        return b.top >= top && b.bottom <= bottom
    }

    private fun listTop() = row(allNotes).bounds.top

    private fun awaitStill(probe: () -> Int, still: Long = 1_200, max: Long = 10_000): Int {
        var last = probe()
        var since = SystemClock.uptimeMillis()
        val until = since + max
        while (SystemClock.uptimeMillis() < until && SystemClock.uptimeMillis() - since < still) {
            Thread.sleep(100)
            val now = probe()
            if (now != last) {
                last = now
                since = SystemClock.uptimeMillis()
            }
        }
        return last
    }

    private fun holdAtEdge(name: String, approachY: Int, toY: Int, shotName: String): Hold {
        val rest = label(name).bounds.left
        val b = row(name).bounds
        val x = b.centerX()
        val y = b.centerY()
        var uy = y
        val t0 = SystemClock.uptimeMillis()
        d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
        try {
            d.await("\"$name\" lifted under the held finger (its label left of $rest)", 4_000) {
                label(name).bounds.left.takeIf { rest - it >= 2 }
            }
            val atRest = listTop()
            var t = SystemClock.uptimeMillis()
            for (i in 1..24) {
                t += 16
                sleepUntil(t)
                uy = y + (approachY - y) * i / 24
                d.inject(t0, MotionEvent.ACTION_MOVE, x, uy, t)
            }
            Thread.sleep(600)
            val approached = listTop()
            t = SystemClock.uptimeMillis()
            for (i in 1..4) {
                t += 16
                sleepUntil(t)
                uy = approachY + (toY - approachY) * i / 4
                d.inject(t0, MotionEvent.ACTION_MOVE, x, uy, t)
            }
            val fingerStopped = listTop()
            val settled = awaitStill(::listTop)
            val heldRow = row(name).bounds
            d.log(
                "$skinName: \"$name\" brought to y $approachY, then held at y $toY; the list top $atRest at the lift, " +
                    "$approached before the edge, $fingerStopped when the finger stopped, $settled when it settled; the held row $heldRow",
            )
            shot(shotName)
            return Hold(atRest, approached, fingerStopped, settled, heldRow)
        } finally {
            d.lift(t0, x, uy)
            d.settle(1_500)
        }
    }

    private fun awaitMoved(name: String, from: Int) {
        runCatching { d.await("\"$name\" moved in the tree", 6_000) { structure().takeIf { it.indexOf(name) != from } } }
    }

    private fun scrollToEnd(viewTop: Int, footer: Int) {
        val x = row(names.first()).bounds.centerX()
        repeat(8) {
            val before = listTop()
            d.drag(x, footer - d.dp(40f), viewTop + d.dp(40f))
            d.settle(600)
            if (listTop() == before) return
        }
    }

    @Test
    fun aFolderHeldAtTheBottomEdgeScrollsTheDrawerByItselfAndLandsBelowTheFirstScreen() {
        seedMany()
        d.launch()
        openDrawer()
        val viewTop = listTop()
        val footer = footerTop()
        val pitch = pitchOf("F02", above = "F01")
        val firstScreen = seen(viewTop, footer)
        d.log("$skinName: the first screen $firstScreen, the list top $viewTop, the footer top $footer, the pitch $pitch")
        assertTrue("$skinName: 16 folders overflow the drawer: the last row is below the footer", rows().getValue(names.last()).bottom > footer)
        assertTrue("$skinName: F01 is in the viewport", inView("F01", viewTop, footer))
        shot("cleanup-$skinName-down-0-rest")

        val rowHeight = row("F01").bounds.height()
        val hold = holdAtEdge(
            "F01",
            approachY = footer - rowHeight - d.dp(120f),
            toY = footer - rowHeight - d.dp(24f),
            shotName = "cleanup-$skinName-down-1-held",
        )

        assertTrue(
            "$skinName: out of the edge zone the drawer does not scroll (the list top ${hold.atRest} -> ${hold.approached})",
            hold.atRest == hold.approached,
        )
        assertTrue(
            "$skinName: the drawer scrolled by itself while the finger stood still (the list top ${hold.fingerStopped} -> ${hold.settled})",
            hold.fingerStopped - hold.settled >= pitch,
        )
        assertTrue(
            "$skinName: the drawer scrolled past the first screen (the list top ${hold.atRest} -> ${hold.settled})",
            hold.atRest - hold.settled >= pitch * 3,
        )
        awaitMoved("F01", from = 0)
        val order = structure()
        val landed = order.indexOf("F01")
        val lastSeen = firstScreen.filter { it != "F01" }.maxOf { order.indexOf(it) }
        d.log("$skinName: F01 landed at index $landed of ${order.size}; the last row of the first screen is at $lastSeen; the tree $order")
        assertTrue("$skinName: F01 landed below the first screen ($landed > $lastSeen): $order", landed > lastSeen)
        assertEquals("$skinName: the other folders keep their order", names - "F01", order - "F01")
        assertNotNull("$skinName: the drop wrote a position", folderRow(id("F01"))?.position)
        assertTrue("$skinName: the drawer stays open", drawerOpen())
        assertTrue("$skinName: the dropped row is in the viewport: ${row("F01").bounds}", inView("F01", viewTop - 1, footer + 1))
        shot("cleanup-$skinName-down-2-dropped")
    }

    @Test
    fun aFolderHeldAtTheTopEdgeScrollsTheDrawerBackByItselfAndLandsAboveTheLastScreen() {
        seedMany()
        d.launch()
        openDrawer()
        val viewTop = listTop()
        val footer = footerTop()
        val pitch = pitchOf("F02", above = "F01")
        scrollToEnd(viewTop, footer)
        assertTrue("$skinName: a finger scrolled the drawer to F16: ${row("F16").bounds}", inView("F16", viewTop, footer))
        val lastScreen = seen(viewTop, footer)
        d.log("$skinName: the last screen $lastScreen, the list top ${listTop()}")
        assertTrue("$skinName: F01 is above the last screen", "F01" !in lastScreen)
        shot("cleanup-$skinName-up-0-rest")

        val rowHeight = row("F16").bounds.height()
        val toY = viewTop + rowHeight / 2 + d.dp(24f)
        val hold = holdAtEdge(
            "F16",
            approachY = viewTop + rowHeight / 2 + d.dp(120f),
            toY = toY,
            shotName = "cleanup-$skinName-up-1-held",
        )

        assertTrue(
            "$skinName: at the top of the list the held block stays under the finger (y $toY, the row ${hold.heldRow})",
            abs(hold.heldRow.centerY() - toY) <= rowHeight / 2,
        )

        assertTrue(
            "$skinName: out of the edge zone the drawer does not scroll (the list top ${hold.atRest} -> ${hold.approached})",
            hold.atRest == hold.approached,
        )
        assertTrue(
            "$skinName: the drawer scrolled back by itself while the finger stood still (the list top ${hold.fingerStopped} -> ${hold.settled})",
            hold.settled - hold.fingerStopped >= pitch,
        )
        assertTrue(
            "$skinName: the drawer scrolled back past the last screen (the list top ${hold.atRest} -> ${hold.settled})",
            hold.settled - hold.atRest >= pitch * 3,
        )
        awaitMoved("F16", from = names.lastIndex)
        val order = structure()
        val landed = order.indexOf("F16")
        val firstSeen = lastScreen.filter { it != "F16" }.minOf { order.indexOf(it) }
        d.log("$skinName: F16 landed at index $landed; the first row of the last screen is at $firstSeen; the tree $order")
        assertTrue("$skinName: F16 landed above the last screen ($landed < $firstSeen): $order", landed < firstSeen)
        assertEquals("$skinName: the other folders keep their order", names - "F16", order - "F16")
        assertNotNull("$skinName: the drop wrote a position", folderRow(id("F16"))?.position)
        assertTrue("$skinName: the drawer stays open", drawerOpen())
        shot("cleanup-$skinName-up-2-dropped")
    }

    @Test
    fun aBlockHeldAtTheBottomOfAFewFoldersInADrawerThatDoesNotScrollMovesNothing() {
        val few = names.take(3)
        few.forEach { folder(id(it), it) }
        d.launch()
        openDrawer()
        assertFits(few)
        val footer = footerTop()
        val first = few.first()
        val last = few.last()
        val rowHeight = row(first).bounds.height()
        val rest = label(first).bounds.left
        val b = row(first).bounds
        val x = b.centerX()
        val y = b.centerY()
        val toY = footer - rowHeight / 2
        val atRest = listTop()
        val t0 = SystemClock.uptimeMillis()
        val tops = mutableListOf<Int>()
        val blocks = mutableListOf<Int>()
        d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
        try {
            d.await("\"$first\" lifted under the held finger (its label left of $rest)", 4_000) {
                label(first).bounds.left.takeIf { rest - it >= 2 }
            }
            var t = SystemClock.uptimeMillis()
            for (i in 1..24) {
                t += 16
                sleepUntil(t)
                d.inject(t0, MotionEvent.ACTION_MOVE, x, y + (toY - y) * i / 24, t)
            }
            Thread.sleep(800)
            val until = SystemClock.uptimeMillis() + 2_000
            while (SystemClock.uptimeMillis() < until) {
                tops += listTop()
                blocks += row(first).bounds.top
                Thread.sleep(100)
            }
            d.log(
                "$skinName: the list top $atRest at rest; \"$first\" held at y $toY above the footer $footer (the edge zone from ${footer - d.dp(72f)}); " +
                    "the block bottom ${row(first).bounds.bottom}, the last row $last ${row(last).bounds}; the list tops $tops; the block tops $blocks",
            )
            shot("cleanup-$skinName-few-held")
        } finally {
            d.lift(t0, x, toY)
        }
        d.settle(1_500)

        assertTrue("$skinName: the drawer did not scroll from its rest $atRest while the block held at the edge: $tops", tops.all { it == atRest })
        assertTrue("$skinName: the held block did not twitch: $blocks", blocks.max() - blocks.min() <= 1)
        awaitTree(few.drop(1) + first)
        awaitShown(few.drop(1) + first)
    }

    @Test
    fun aLongPressWithoutMovingOnTheLowestVisibleRowScrollsNothingAndWritesNothing() {
        seedMany()
        d.launch()
        openDrawer()
        val viewTop = listTop()
        val footer = footerTop()
        val target = seen(viewTop, footer).last()
        val b = row(target).bounds
        val y = minOf(b.centerY(), footer - d.dp(8f))
        val atRest = listTop()
        val rest = label(target).bounds.left
        val t0 = SystemClock.uptimeMillis()
        val tops = mutableListOf<Int>()
        d.inject(t0, MotionEvent.ACTION_DOWN, b.centerX(), y, t0)
        try {
            d.await("\"$target\" lifted under the held finger (its label left of $rest)", 4_000) {
                label(target).bounds.left.takeIf { rest - it >= 2 }
            }
            val until = SystemClock.uptimeMillis() + 2_500
            while (SystemClock.uptimeMillis() < until) {
                tops += listTop()
                Thread.sleep(100)
            }
            d.log("$skinName: \"$target\" ${row(target).bounds} held still at y $y above the footer $footer; the list top $atRest at rest, then $tops")
            shot("cleanup-$skinName-still-held")
        } finally {
            d.lift(t0, b.centerX(), y)
        }
        d.settle(1_500)

        assertTrue("$skinName: a finger that stands still does not scroll the drawer (rest $atRest): $tops", tops.all { it == atRest })
        assertEquals("$skinName: a long press without moving keeps the folder order", names, structure())
        names.forEach { assertNull("$skinName: $it has no position", folderRow(id(it))?.position) }
    }

    @Test
    fun aFingerThatMovesBeforeTheLongPressScrollsTheDrawerAndMovesNoFolder() {
        seedMany()
        d.launch()
        openDrawer()
        val viewTop = listTop()
        val footer = footerTop()
        val pitch = pitchOf("F02", above = "F01")
        val target = seen(viewTop, footer).last { inView(it, viewTop, footer) }
        val rest = label(target).bounds.left
        val b = row(target).bounds
        val x = b.centerX()
        val y = b.centerY()
        val dy = -pitch * 3
        val before = listTop()
        val t0 = SystemClock.uptimeMillis()
        var lifted = false
        d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
        try {
            for (i in 1..10) {
                sleepUntil(t0 + i * 16L)
                d.inject(t0, MotionEvent.ACTION_MOVE, x, y + dy * i / 10, t0 + i * 16L)
            }
            val until = SystemClock.uptimeMillis() + 900
            while (SystemClock.uptimeMillis() < until) {
                if (rest - label(target).bounds.left >= 2) lifted = true
                Thread.sleep(100)
            }
        } finally {
            d.lift(t0, x, y + dy)
        }
        d.settle(1_200)
        val after = listTop()
        d.log("$skinName: \"$target\" swiped up by $dy before the long press; the list top $before -> $after")

        assertTrue("$skinName: \"$target\" never lifted", !lifted)
        assertTrue("$skinName: the drawer scrolled ($before -> $after)", before - after >= pitch)
        assertEquals("$skinName: the folder order", names, structure())
        names.forEach { assertNull("$skinName: $it has no position", folderRow(id(it))?.position) }
        assertTrue("$skinName: the drawer stays open", drawerOpen())
        assertNotNull("$skinName: no folder opened", d.card("n-free"))
    }

    @Test
    fun deletingARootWithASubfolderLeavesTheSubfolderARootThatOutlivesTheActivity() {
        folder("f-alpha", "Alpha")
        folder("f-kid", "Alpha kid", parent = "f-alpha")
        folder("f-bravo", "Bravo")
        note("n-kid", "Kiwi", folder = "f-kid")
        note("n-bravo", "Blueberry", folder = "f-bravo")
        d.launch()
        openDrawer()
        assertEquals(listOf("Alpha", "Alpha/Alpha kid", "Bravo"), structure())

        d.tap(more("Alpha"))
        d.awaitTrue("$skinName: the folder menu") { menuShown() }
        d.tap(d.texts(s(R.string.folders_delete)).first { d.onScreen(it) })
        d.awaitTrue("$skinName: the confirmation") { d.texts(s(R.string.folders_delete_confirm_title)).any { d.onScreen(it) } }
        shot("cleanup-$skinName-delete-confirm")
        d.tap(d.texts(s(R.string.folders_delete)).filter { d.onScreen(it) }.maxBy { it.bounds.top })
        d.settle(1_000)

        awaitTree(listOf("Alpha kid", "Bravo"))
        assertKidIsARoot()
        awaitShown(listOf("Alpha kid", "Bravo"))
        assertTrue("$skinName: the subfolder is at the root indent", label("Alpha kid").bounds.left == label("Bravo").bounds.left)
        shot("cleanup-$skinName-delete-done")

        d.close()
        d.launch()
        openDrawer()
        awaitTree(listOf("Alpha kid", "Bravo"))
        assertKidIsARoot()
        awaitShown(listOf("Alpha kid", "Bravo"))
        assertTrue("$skinName: the subfolder is at the root indent after a new activity", label("Alpha kid").bounds.left == label("Bravo").bounds.left)

        d.tap(row("Alpha kid"))
        d.awaitTrue("$skinName: the former subfolder keeps its note") { !drawerOpen() && d.card("n-kid") != null && d.card("n-bravo") == null }
    }

    private fun assertKidIsARoot() {
        val alpha = folderRow("f-alpha")
        val kid = folderRow("f-kid")
        d.log("$skinName: Alpha $alpha, the kid $kid")
        assertNotNull("$skinName: Alpha is a tombstone", alpha?.deletedAt)
        assertNotNull("$skinName: the subfolder is in Room", kid)
        assertNull("$skinName: the subfolder is alive", kid!!.deletedAt)
        assertNull("$skinName: the subfolder's parentId in Room", kid.parentId)
        assertNull("$skinName: the subfolder's position in Room", kid.position)
        assertNull("$skinName: the subfolder waits for a sync", kid.syncedAt)
        assertEquals("$skinName: the subfolder changed when Alpha was deleted", alpha!!.deletedAt, kid.updatedAt)
    }
}

@HiltAndroidTest
class FolderCleanupTesseraAppTest : FolderCleanupAppTest(classic = false)

@HiltAndroidTest
class FolderCleanupClassicAppTest : FolderCleanupAppTest(classic = true)
