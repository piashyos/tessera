package app.tessera.ui.editor.highlight

import android.os.ParcelFileDescriptor
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test

@HiltAndroidTest
class HighlightFrameCostAppTest : HighlightApp() {

    private fun body(marked: Boolean) = (1..2_000).joinToString("\n") { i ->
        val w = if (marked) "<mark class=\"pink\">colored</mark>" else "colored"
        "Paragraph $i has a $w word among the others"
    }

    private class Gfx(val frames: Int, val janky: String, val p50: String, val p90: String, val p95: String, val p99: String, val causes: String) {
        override fun toString() = "frames $frames, janky $janky, p50 $p50, p90 $p90, p95 $p95, p99 $p99; $causes"
    }

    private fun saveOnDevice(path: String, text: String) {
        val (stdout, stdin) = d.ua.executeShellCommandRw("dd of=$path")
        ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { it.write(text.toByteArray()) }
        ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.readBytes() }
    }

    private fun gfx(name: String): Gfx {
        val out = d.shell("dumpsys gfxinfo app.tessera")
        d.shell("mkdir -p $SHOTS")
        saveOnDevice("$SHOTS/$name.txt", out)
        fun pick(label: String) = Regex("$label: ?([^\\n]+)").find(out)?.groupValues?.get(1)?.trim() ?: "?"
        val causes = listOf("Number Missed Vsync", "Number Slow UI thread", "Number Slow bitmap uploads", "Number Slow issue draw commands", "Number Frame deadline missed", "50th gpu percentile", "90th gpu percentile")
            .joinToString(", ") { "${it.removePrefix("Number ")} ${pick(it)}" }
        return Gfx(pick("Total frames rendered").toIntOrNull() ?: -1, pick("Janky frames"), pick("50th percentile"), pick("90th percentile"), pick("95th percentile"), pick("99th percentile"), causes)
    }

    private fun open(id: String): TesseraEditText {
        d.tap(d.await("the note's card", 30_000) { d.card(id) })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor", 60_000) { editor() }
        d.settle(3_000)
        return e
    }

    private fun leave() {
        if (d.imeTop() != null) { d.back(); d.awaitTrue("the keyboard down") { d.imeTop() == null } }
        d.tap(d.await("the editor's back") { d.byTag(UiTestTags.EditorBack).firstOrNull() })
        d.await("the notes list", 30_000) { d.card("fc-plain") }
        d.settle(1_500)
    }

    private fun measure(id: String, label: String) {
        val e = open(id)
        val x = d.screenWidth() / 2
        val top = d.screenHeight() / 4
        val bottom = d.screenHeight() * 3 / 4
        d.shell("dumpsys gfxinfo app.tessera reset")
        repeat(SWIPES) {
            d.shell("input swipe $x $bottom $x $top 300")
            d.settle(700)
        }
        val scroll = gfx("gfx-$label-scroll")
        d.log("gfxinfo $label scroll ($SWIPES swipes): $scroll")
        val line = d.ui { e.layout.getLineForVertical(e.scrollY + e.height / 3) }
        focusAt(e, d.ui { e.layout.getLineStart(line) } + 5)
        d.settle(1_000)
        d.shell("dumpsys gfxinfo app.tessera reset")
        Thread.sleep(CARET_MS)
        val caret = gfx("gfx-$label-caret")
        d.log("gfxinfo $label caret (${CARET_MS / 1000} s blinking, keyboard up): $caret")
        leave()
    }

    private fun run(order: List<String>, round: Int) {
        skin(classic = false)
        note("fc-plain", "Plain", body = body(marked = false))
        note("fc-marked", "Marked", body = body(marked = true))
        d.launch()
        d.log("load: ${d.shell("cat /proc/loadavg").trim()}")
        for (v in order) measure("fc-$v", "$v-r$round")
        d.log("load: ${d.shell("cat /proc/loadavg").trim()}")
    }

    @Test fun plainThenMarked() = run(listOf("plain", "marked"), 1)

    @Test fun markedThenPlain() = run(listOf("marked", "plain"), 2)

    private companion object {
        const val SWIPES = 12
        const val CARET_MS = 30_000L
    }
}
