package app.tessera.core.ui.tessera

import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.tessera.core.ui.theme.colorForUser
import app.tessera.ui.notes.count
import app.tessera.ui.notes.hex
import app.tessera.ui.notes.mode
import app.tessera.ui.notes.near
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionCardShotsDeviceTest : SuggestionCardDeviceTest() {
    @Test
    fun r12_bobsRowShowsHisPhotoTessera() = bobsPhoto(classic = false)

    @Test
    fun r12_bobsRowShowsHisPhotoClassic() = bobsPhoto(classic = true)

    @Test
    fun r17_cardNextToTheRoleMenuTessera() = cardAndRoleMenu(classic = false)

    @Test
    fun r17_cardNextToTheRoleMenuClassic() = cardAndRoleMenu(classic = true)

    @Test
    fun r19_cardEnterAndExitHaveIntermediateFrames() {
        openSheet()
        focusField()
        val keyB = d.imeKey("\"b\"") { it.equals("b", ignoreCase = true) }
        val keyDelete = d.imeKey("Delete", isDeleteKey)
        val video = "$SuggestShotDir/r19-tessera.mp4"
        d.shell("rm -f $video")
        val recordFrom = SystemClock.uptimeMillis()
        val recording = d.ua.executeShellCommand("screenrecord --time-limit $RecordSeconds $video")
        val recorder = thread { ParcelFileDescriptor.AutoCloseInputStream(recording).use { it.readBytes() } }
        d.awaitTrue("R19: screenrecord started writing $video", 8_000) { d.shell("ls $video").trim() == video }
        Thread.sleep(500)
        val sampler = CardSampler(d).start()
        val typedAt = SystemClock.uptimeMillis()
        d.tapCenter(keyB)
        Thread.sleep(2_500)
        val erasedAt = SystemClock.uptimeMillis()
        d.tapCenter(keyDelete)
        Thread.sleep(2_500)
        val frames = sampler.stop()
        recorder.join(20_000)
        val enter = frames.filter { it.at in typedAt until erasedAt && it.card != null }
        val exit = frames.filter { it.at >= erasedAt && it.card != null }
        val enterMiddle = enter.filter { it.scaleY > 0.05f && it.scaleY < 0.98f }
        val exitMiddle = exit.filter { it.scaleY > 0.05f && it.scaleY < 0.98f }
        val size = d.shell("stat -c %s $video").trim()
        suggestFact(
            name,
            "R19: video $video ($size bytes); enter ${enter.size} frames, middle ${enterMiddle.map { "%.2f".format(it.scaleY) }}; " +
                "exit ${exit.size} frames, middle ${exitMiddle.map { "%.2f".format(it.scaleY) }}; typed at $typedAt, erased at $erasedAt; ${frames.gapsSummary()}",
        )
        assertTrue("R19: no intermediate frame on the enter: ${enter.take(8)}", enterMiddle.isNotEmpty())
        assertTrue("R19: the card did not settle after the enter: ${enter.takeLast(3)}", enter.any { it.settled })
        assertTrue("R19: no intermediate frame on the exit: ${exit.take(8)}", exitMiddle.isNotEmpty())
        assertTrue("R19: the card is still there at the end: ${frames.lastOrNull()}", frames.lastOrNull()?.card == null)
        assertTrue("R19: the screen recording is empty: $size", (size.toLongOrNull() ?: 0L) > 0L)
        val lastCardAt = exit.lastOrNull()?.at ?: erasedAt
        assertTrue(
            "R19: the host was too slow, the card's exit ended ${lastCardAt - recordFrom} ms after the recording started, past its $RecordSeconds s — re-run on a free host",
            lastCardAt - recordFrom < RecordSeconds * 1_000L,
        )
    }

    private companion object {
        const val RecordSeconds = 12
    }

    private fun bobsPhoto(classic: Boolean) {
        val view = if (classic) "classic" else "tessera"
        val letterColour = colorForUser(f.bob.uid)
        assertFalse("fixture: Bob's own colour ${hex(letterColour)} must not look like the photo's orange", warm(letterColour.toArgb()))
        openSheet(classic = classic)
        focusField()
        d.typeKeys("b")
        awaitCardStill("R12: «b»")
        val row = rowRect(f.bob)
        val avatar = Rect(row.left, row.top, row.left + d.dp(72f), row.bottom)
        val needed = d.dp(6f) * d.dp(6f)
        val warmPixels = d.await("R12: Bob's photo in his row ($view)", 15_000) {
            d.screenshot().count(avatar) { warm(it) }.takeIf { it >= needed }
        }
        d.shotTo("r12-$view-bob-photo")
        val shot = d.screenshot()
        val letterPixels = shot.count(avatar) { near(it, letterColour, 8) }
        suggestFact(name, "R12 $view: row $row avatar area $avatar warm=$warmPixels (≥ $needed) letterColour=${hex(letterColour)} letterPixels=$letterPixels")
        assertTrue("R12 $view: Bob's avatar shows the letter circle ($letterPixels px of ${hex(letterColour)})", letterPixels < d.dp(4f) * d.dp(4f))
    }

    private fun cardAndRoleMenu(classic: Boolean) {
        val view = if (classic) "classic" else "tessera"
        openSheet(classic = classic)
        focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R17: «b»")
        d.shotTo("r17-$view-card")
        val cardFill = d.screenshot().mode(card)
        d.tapCenter(titleNode().bounds)
        awaitCardGone("R17: tap on the title")
        d.tapCenter(badge(f.carol.uid.value))
        assertEquals("R17: Carol's role menu opens | ${state()}", "carol", awaitMenuOwner("R17"))
        d.settle(800)
        val group = d.byTag(TesseraMenuTags.Group).minByOrNull { it.bounds.top }?.bounds ?: error("no menu group")
        d.shotTo("r17-$view-role-menu")
        val menuFill = d.screenshot().mode(group)
        suggestFact(name, "R17 $view: card $card fill ${hex(cardFill)}; menu group $group fill ${hex(menuFill)}")
        assertTrue("R17 $view: the card's fill ${hex(cardFill)} differs from the role menu's ${hex(menuFill)}", near(cardFill, Color(menuFill), 3))
    }

    private fun warm(px: Int): Boolean {
        val r = AndroidColor.red(px)
        val g = AndroidColor.green(px)
        val b = AndroidColor.blue(px)
        return r >= 200 && g in 110..225 && b <= 140 && r - b >= 90
    }
}
