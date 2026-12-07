package app.tessera.ui.editor.screen

import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.KeyEvent
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.savePng
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

@HiltAndroidTest
class NativeTableFormatShotsTest : NativeAppTest() {
    @get:Rule(order = 2)
    val timeout: Timeout = Timeout.builder().withTimeout(12L, TimeUnit.MINUTES).withLookingForStuckThread(true).build()

    private lateinit var t: Tables
    private val ctx get() = app.instrumentation.targetContext
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private val selectedLabel get() = ctx.getString(R.string.table_cell_selected)

    private val grid = TableGrid(
        listOf("Товар", "Кол-во", "Заметка"),
        listOf(
            listOf("**яблоко**", "3", "*красное* gyру"),
            listOf("груша", "~~10~~ 1", "<u>зелёная</u>"),
            listOf("слива", "7", ""),
        ),
    ).withAlign(listOf(0 to 1, 1 to 1, 2 to 1, 3 to 1), CellAlign.Right).withAlign(listOf(1 to 2), CellAlign.Center)

    private val md = note("Таблица с форматом и выравниванием:", grid, "Текст после таблицы.", *(1..10).map(::lorem).toTypedArray())

    private fun shell(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(app.instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }

    @After
    fun restore() {
        shell("settings put system font_scale 1.0")
        runBlocking { prefs.setThemeMode(ThemeMode.AUTO); prefs.setThemePalette(ThemePalette.WARM); prefs.setClassicMaterial(false) }
    }

    private fun openIn(classic: Boolean, mode: ThemeMode, palette: ThemePalette): TesseraEditText {
        app.close()
        runBlocking { prefs.setDynamicColor(false); prefs.setThemePalette(palette); prefs.setThemeMode(mode); prefs.setClassicMaterial(classic) }
        app.launch()
        if (app.entity(ID) == null) app.seed(ID, md, 1_700_000_000_000L)
        val e = app.open(ID)
        t = Tables(app)
        t.awaitOverlays(e, 1)
        t.awaitImeStill(e)
        t.scrollTableTo(e, dp(120))
        return e
    }

    private fun shot(name: String) {
        app.settle(800)
        val b = app.instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
        savePng(ctx, name, b)
        Log.i(TAG, "shot $name ${b.width}x${b.height}")
    }

    private fun selectRectangle(): List<String> {
        t.longPressDrag(compose, t.cell("3"), t.cell(""), started = { compose.has(ctx.getString(R.string.table_selection_close)) })
        return t.selectedCells(compose, selectedLabel)
    }

    private fun exitMode() {
        app.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        app.settle(600)
    }

    private fun series(classic: Boolean, mode: ThemeMode) {
        val design = if (classic) "classic" else "tessera"
        val theme = mode.name.lowercase()
        val selections = LinkedHashMap<String, List<String>>()
        for (p in ThemePalette.entries) {
            val e = openIn(classic, mode, p)
            val name = "tcf-select-$design-$theme-${p.name.lowercase()}"
            selections[name] = selectRectangle()
            shot(name)
            exitMode()
            if (p == ThemePalette.WARM) {
                t.tapCell("груша")
                t.awaitIme(e)
                shot("tcf-focus-$design-$theme-warm")
            }
            app.back()
        }
        Log.i(TAG, "selections: $selections")
        val want = listOf("3", "красное gyру", "10 1", "зелёная", "7", "")
        assertEquals("every shot has the rectangle selected", selections.keys.associateWith { want }, selections)
    }

    @Test
    fun tesseraLight() = series(false, ThemeMode.LIGHT)

    @Test
    fun tesseraDark() = series(false, ThemeMode.DARK)

    @Test
    fun classicLight() = series(true, ThemeMode.LIGHT)

    @Test
    fun classicDark() = series(true, ThemeMode.DARK)

    private fun gridLines(e: TesseraEditText): List<Int> {
        app.settle(500)
        val zone = t.onScreen(e)
        val b = app.instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
        val x0 = zone.left + dp(2)
        val x1 = zone.left + dp(5)
        val top = (zone.top - dp(2)).coerceAtLeast(0)
        val bottom = (zone.bottom + dp(2)).coerceAtMost(b.height - 1)
        val luma = (top..bottom).map { y ->
            (x0..x1).sumOf { x -> b.getPixel(x, y).let { (299 * Color.red(it) + 587 * Color.green(it) + 114 * Color.blue(it)) / 1000 } } / (x1 - x0 + 1)
        }
        val half = dp(4)
        val marked = luma.indices.map { i ->
            val around = luma.subList((i - half).coerceAtLeast(0), (i + half + 1).coerceAtMost(luma.size)).sorted()
            abs(luma[i] - around[around.size / 2]) >= 10
        }
        val lines = ArrayList<Int>()
        var start = -1
        for (i in 0..marked.size) {
            val on = i < marked.size && marked[i]
            if (on && start < 0) start = i
            if (!on && start >= 0) {
                lines += top + (start + i - 1) / 2
                start = -1
            }
        }
        Log.i(TAG, "grid lines in $zone at x $x0..$x1: $lines")
        return lines
    }

    @Test
    fun rowsGrowWithTheFontScale() {
        val heights = LinkedHashMap<String, List<Int>>()
        for (scale in listOf("1.0", "1.3")) {
            shell("settings put system font_scale $scale")
            Thread.sleep(1_500)
            for (classic in listOf(false, true)) {
                val design = if (classic) "classic" else "tessera"
                val e = openIn(classic, ThemeMode.LIGHT, ThemePalette.WARM)
                heights["$design-$scale"] = gridLines(e).zipWithNext { a, b -> b - a }
                selectRectangle()
                shot("tcf-fs$scale-$design")
                exitMode()
                app.back()
            }
        }
        Log.i(TAG, "row heights by the grid lines: $heights")
        val bad = ArrayList<String>()
        for (design in listOf("tessera", "classic")) {
            val h10 = heights.getValue("$design-1.0")
            val h13 = heights.getValue("$design-1.3")
            if (h10.size != grid.rows.size + 1 || h13.size != h10.size) bad += "$design: ${h10.size} rows at 1.0, ${h13.size} at 1.3, the table has ${grid.rows.size + 1}"
            else h10.zip(h13).forEachIndexed { i, (a, b) -> if (b < a * 1.15f) bad += "$design row $i: $a px at 1.0, $b px at 1.3" }
        }
        assertEquals("every row grows with the font", emptyList<String>(), bad)
    }

    private companion object {
        const val TAG = "NativeTableFormatShots"
        const val ID = "qa-tcf-shots"
    }
}
