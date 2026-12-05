package app.tessera.ui.notes

import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.sleepUntil
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class FolderReorderShotsTest : FolderDrawerAppTest() {

    @Test
    fun framesTesseraLight() = frames(classic = false, mode = ThemeMode.LIGHT)

    @Test
    fun framesTesseraDark() = frames(classic = false, mode = ThemeMode.DARK)

    @Test
    fun framesClassicLight() = frames(classic = true, mode = ThemeMode.LIGHT)

    @Test
    fun framesClassicDark() = frames(classic = true, mode = ThemeMode.DARK)

    @Test
    fun everyPaletteLiftsAPillThatStandsOutTessera() = palettes(classic = false)

    @Test
    fun everyStyleLiftsAPillThatStandsOutClassic() = palettes(classic = true)

    @Test
    fun aBiggerFontStillMovesTessera() = biggerFont(classic = false)

    @Test
    fun aBiggerFontStillMovesClassic() = biggerFont(classic = true)

    private fun frames(classic: Boolean, mode: ThemeMode) {
        useSkin(classic)
        theme(mode)
        folder("f-alpha", "Alpha")
        folder("f-kid", "Alpha kid", parent = "f-alpha")
        folder("f-bravo", "Bravo")
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Alpha kid", "Bravo"))
        val cfg = "$skinName-${mode.name.lowercase()}"
        shot("$cfg-0-rest")
        val dy = pitchOf("Bravo", above = "Alpha kid")
        val from = row("Alpha").bounds
        val x = from.centerX()
        val y = from.centerY()
        slowAnimations(true)
        val recording = d.ua.executeShellCommand("screenrecord --time-limit 90 --bit-rate 8000000 $FolderShotDir/$cfg.mp4")
        try {
            Thread.sleep(1_000)
            val t0 = SystemClock.uptimeMillis()
            d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
            var uy = y
            try {
                series("$cfg-1-lift", 5_000)
                var t = SystemClock.uptimeMillis()
                for (i in 1..90) {
                    t += 16
                    sleepUntil(t)
                    uy = y + dy * i / 90
                    d.inject(t0, MotionEvent.ACTION_MOVE, x, uy, t)
                }
                series("$cfg-2-push", 6_000)
            } finally {
                d.lift(t0, x, uy)
            }
            series("$cfg-3-land", 6_000)
        } finally {
            d.shell("pkill -INT screenrecord")
            ParcelFileDescriptor.AutoCloseInputStream(recording).use { it.readBytes() }
            slowAnimations(false)
        }
        d.settle(1_000)
        awaitTree(listOf("Bravo", "Alpha", "Alpha/Alpha kid"))
        awaitShown(listOf("Bravo", "Alpha", "Alpha kid"))
        shot("$cfg-4-after")
    }

    private fun series(prefix: String, ms: Long) {
        val until = SystemClock.uptimeMillis() + ms
        var i = 0
        while (SystemClock.uptimeMillis() < until) shot("%s-%02d".format(prefix, i++))
    }

    private fun palettes(classic: Boolean) {
        useSkin(classic)
        folder("f-alpha", "Alpha")
        folder("f-bravo", "Bravo")
        d.launch()
        openDrawer()
        val faint = mutableListOf<String>()
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            for (variant in 0 until 4) {
                val name = if (classic) {
                    val style = ThemeStyle.entries[variant]
                    runBlocking {
                        prefs.setThemeMode(mode)
                        prefs.setDynamicColor(true)
                        prefs.setThemeStyle(style)
                    }
                    style.name
                } else {
                    val palette = ThemePalette.entries[variant]
                    theme(mode, palette)
                    palette.name
                }
                d.settle(1_500)
                if (!drawerOpen()) openDrawer()
                val cfg = "$skinName-${mode.name.lowercase()}-${name.lowercase()}"
                val step = liftContrast(cfg, classic)
                if (step < 3) faint += "$cfg: $step"
            }
        }
        if (classic) runBlocking { prefs.setThemeStyle(ThemeStyle.Default) }
        assertEquals(listOf("Alpha", "Bravo"), structure())
        assertTrue("$skinName: the lifted pill stands out from the drawer in every palette: $faint", faint.isEmpty())
    }

    private fun liftContrast(cfg: String, classic: Boolean): Int {
        val r = row("Alpha").bounds
        val px = r.right - d.dp(if (classic) 100f else 64f)
        val rest = d.screenshot().getPixel(px, r.centerY())
        val restLeft = label("Alpha").bounds.left
        val x = r.centerX()
        val y = r.centerY()
        val down = d.dp(4f)
        val t0 = SystemClock.uptimeMillis()
        d.inject(t0, MotionEvent.ACTION_DOWN, x, y, t0)
        try {
            d.await("$cfg: Alpha lifted", 4_000) { label("Alpha").bounds.left.takeIf { restLeft - it >= 2 } }
            var t = SystemClock.uptimeMillis()
            for (i in 1..4) {
                t += 16
                sleepUntil(t)
                d.inject(t0, MotionEvent.ACTION_MOVE, x, y + down * i / 4, t)
            }
            Thread.sleep(900)
            val lifted = d.screenshot().getPixel(px, r.centerY() + down)
            shot("$cfg-lifted")
            val step = maxOf(
                abs(Color.red(lifted) - Color.red(rest)),
                abs(Color.green(lifted) - Color.green(rest)),
                abs(Color.blue(lifted) - Color.blue(rest)),
            )
            d.log("$cfg: the drawer ${hex(rest)}, the lifted pill ${hex(lifted)}, step $step")
            return step
        } finally {
            d.lift(t0, x, y + down)
            d.settle(1_000)
        }
    }

    private fun biggerFont(classic: Boolean) {
        useSkin(classic)
        fontScale(1.3f)
        folder("f-alpha", "Alpha")
        folder("f-bravo", "Bravo")
        d.launch()
        openDrawer()
        assertFits(listOf("Alpha", "Bravo"))
        shot("$skinName-font130-rest")
        press(row("Alpha"), lifts = "Alpha", dy = pitchOf("Bravo", above = "Alpha"))
        awaitTree(listOf("Bravo", "Alpha"))
        awaitShown(listOf("Bravo", "Alpha"))
        shot("$skinName-font130-dropped")
    }
}
