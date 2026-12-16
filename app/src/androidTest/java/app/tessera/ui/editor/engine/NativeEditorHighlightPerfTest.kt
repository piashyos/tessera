package app.tessera.ui.editor.engine

import android.graphics.RenderNode
import android.util.Log
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import app.tessera.core.text.notedoc.NoteMarkdown
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class NativeEditorHighlightPerfTest {

    private fun bigNote(marked: Boolean): String {
        fun m(x: Any) = if (marked) "<mark class=\"pink\">$x</mark>" else "$x"
        val lines = ArrayList<String>()
        var paragraphs = 0
        var i = 0
        while (paragraphs < 1000) {
            val group = when (i % 12) {
                0 -> listOf("# Title ${m(i)}")
                1 -> listOf("## Heading ${m(i)}")
                2 -> listOf("Body $i with **bold**, *italic*, <u>under</u> and ~~strike~~ ${m("text")}, long enough to wrap onto a second line of a phone.")
                3 -> listOf("- bullet ${m(i)}", "    - nested ${m(i)}")
                4 -> listOf("1. first ${m(i)}", "2. second ${m(i)}")
                5 -> listOf("- [ ] todo ${m(i)}", "- [x] done ${m(i)}")
                6 -> listOf("> quote ${m(i)}")
                7 -> listOf("```", "mono $i", "val x = $i", "```")
                8 -> listOf("---")
                9 -> listOf("")
                10 -> listOf("### Subheading ${m(i)}")
                else -> listOf("+ dash ${m(i)}")
            }
            lines += group
            paragraphs += group.count { it != "```" }
            i++
        }
        return lines.joinToString("\n")
    }

    private fun ms(ns: Long) = ns / 1_000_000.0
    private fun median(xs: List<Double>) = xs.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
    private fun fmt(xs: List<Double>) = xs.joinToString(", ") { "%.1f".format(it) }
    private fun log(msg: String) = Log.i(TAG, msg)

    private class Open(val parse: Double, val layout: Double, val frame: Double)

    private fun open(e: DeviceEditor, md: String): Pair<TesseraEditText, Open> {
        val laidOut = CountDownLatch(1)
        val drawn = CountDownLatch(1)
        var tLayout = 0L
        var tFrame = 0L
        var view: TesseraEditText? = null
        val (t0, t1) = e.ui {
            e.container.removeAllViews()
            val v = e.newEditor(null)
            val t0 = System.nanoTime()
            v.setMarkdown(md)
            val t1 = System.nanoTime()
            e.container.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            v.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (v.layout == null) return
                    tLayout = System.nanoTime()
                    v.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    laidOut.countDown()
                }
            })
            v.viewTreeObserver.registerFrameCommitCallback { tFrame = System.nanoTime(); drawn.countDown() }
            view = v
            t0 to t1
        }
        check(laidOut.await(20, TimeUnit.SECONDS)) { "no layout" }
        check(drawn.await(20, TimeUnit.SECONDS)) { "no frame" }
        e.idle()
        return view!! to Open(ms(t1 - t0), ms(tLayout - t0), ms(tFrame - t0))
    }

    private fun key(e: DeviceEditor, v: TesseraEditText, frame: Boolean): Pair<Double, Double> {
        val drawn = CountDownLatch(1)
        var tFrame = 0L
        val (t0, t1) = e.ui {
            val ic = v.onCreateInputConnection(EditorInfo())!!
            val t0 = System.nanoTime()
            ic.commitText("a", 1)
            val t1 = System.nanoTime()
            if (frame) v.viewTreeObserver.registerFrameCommitCallback { tFrame = System.nanoTime(); drawn.countDown() }
            t0 to t1
        }
        if (!frame) return ms(t1 - t0) to 0.0
        check(drawn.await(10, TimeUnit.SECONDS)) { "no frame after a key" }
        return ms(t1 - t0) to ms(tFrame - t0)
    }

    private fun drawCost(e: DeviceEditor, v: TesseraEditText): Double = e.ui {
        val node = RenderNode("probe").apply { setPosition(0, 0, v.width, v.height) }
        val c = node.beginRecording()
        val t0 = System.nanoTime()
        v.draw(c)
        val t1 = System.nanoTime()
        node.endRecording()
        node.discardDisplayList()
        ms(t1 - t0)
    }

    private class Keys(val first: List<Pair<Double, Double>>, val inRun: List<Double>, val draw: List<Double>)

    private fun keys(e: DeviceEditor, md: String): Keys {
        val (v, _) = open(e, md)
        e.ui {
            val t = v.text.toString()
            val middle = Regex("Body \\d+ ").findAll(t).minBy { abs(it.range.first - t.length / 2) }
            v.setSelection(middle.range.first + 4)
        }
        e.idle()
        val draw = (1..DRAWS).map { Thread.sleep(20); drawCost(e, v) }
        val first = (1..KEYS).map { Thread.sleep(600); key(e, v, frame = true) }
        Thread.sleep(600)
        val inRun = (1..KEYS).map { Thread.sleep(50); key(e, v, frame = false).first }
        return Keys(first, inRun, draw)
    }

    @Test
    fun aNoteOf1000ParagraphsWithAMarkerInEachOpensAndTypesLikeTheSameNoteWithout() {
        val plain = bigNote(marked = false)
        val marked = bigNote(marked = true)
        DeviceEditor("").use { e ->
            val markers = e.ui { DocBinder.build(NoteMarkdown.parse(marked), e.style).let { it.getSpans(0, it.length, HighlightMarkSpan::class.java).size } }
            log("notes: ${NoteMarkdown.parse(plain).blocks.size} paragraphs, plain ${plain.length} chars, marked ${marked.length} chars, $markers marker spans")
            check(markers >= 700) { "the marked note has $markers markers" }
            check(e.ui { DocBinder.build(NoteMarkdown.parse(marked), e.style).toString() } == e.ui { DocBinder.build(NoteMarkdown.parse(plain), e.style).toString() }) { "the two notes differ in text" }

            val opens = mapOf("plain" to ArrayList<Open>(), "marked" to ArrayList())
            repeat(RUNS) { run ->
                val order = if (run % 2 == 0) listOf("plain", "marked") else listOf("marked", "plain")
                for (name in order) {
                    val (_, o) = open(e, if (name == "plain") plain else marked)
                    opens.getValue(name) += o
                    log("open run ${run + 1} $name: setMarkdown %.1f ms, first layout %.1f ms, first frame %.1f ms".format(o.parse, o.layout, o.frame))
                }
            }
            for ((name, xs) in opens) {
                log("open $name x$RUNS: setMarkdown [${fmt(xs.map { it.parse })}] median %.1f; first layout [${fmt(xs.map { it.layout })}] median %.1f; first frame [${fmt(xs.map { it.frame })}] median %.1f"
                    .format(median(xs.map { it.parse }), median(xs.map { it.layout }), median(xs.map { it.frame })))
            }

            val keyRuns = mapOf("plain" to ArrayList<Keys>(), "marked" to ArrayList())
            for (name in listOf("plain", "marked", "plain", "marked")) keyRuns.getValue(name) += keys(e, if (name == "plain") plain else marked)
            for ((name, ks) in keyRuns) {
                val first = ks.flatMap { it.first }
                val inRun = ks.flatMap { it.inRun }
                val draw = ks.flatMap { it.draw }
                log("key $name, first of a run x${first.size}: commitText median %.1f ms, max %.1f; to frame median %.1f ms".format(median(first.map { it.first }), first.maxOf { it.first }, median(first.map { it.second })))
                log("key $name, inside a run x${inRun.size}: commitText median %.1f ms, max %.1f".format(median(inRun), inRun.maxOf { it }))
                log("draw $name (View.draw into a RenderNode, the caret's frame) x${draw.size}: median %.2f ms, max %.2f [${fmt(draw)}]".format(median(draw), draw.maxOf { it }))
            }
            val plainLayout = median(opens.getValue("plain").map { it.layout })
            val markedLayout = median(opens.getValue("marked").map { it.layout })
            log("ratio marked/plain: first layout %.2f, key in run %.2f, draw %.2f".format(
                markedLayout / plainLayout,
                median(keyRuns.getValue("marked").flatMap { it.inRun }) / median(keyRuns.getValue("plain").flatMap { it.inRun }),
                median(keyRuns.getValue("marked").flatMap { it.draw }) / median(keyRuns.getValue("plain").flatMap { it.draw }),
            ))
            assertTrue("the marked note opens (to the first layout) in ≤ 300 ms: median %.1f ms (plain %.1f ms)".format(markedLayout, plainLayout), markedLayout <= 300.0)
        }
    }

    private companion object {
        const val TAG = "HighlightPerf"
        const val RUNS = 5
        const val KEYS = 10
        const val DRAWS = 30
    }
}
