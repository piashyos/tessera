package app.tessera.ui.editor.highlight

import android.os.ParcelFileDescriptor
import android.view.inputmethod.InputMethodManager
import app.tessera.R
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test

@HiltAndroidTest
class HighlightMotionAppTest : HighlightApp() {

    private val note = longNote("Hello world here and <mark class=\"pink\">pink</mark> words", lines = 30)

    private fun record(name: String, block: () -> Unit) {
        d.shell("mkdir -p $SHOTS")
        d.shell("rm -f $SHOTS/$name.mp4")
        val pfd: ParcelFileDescriptor = d.ua.executeShellCommand("screenrecord --size $SIZE --bit-rate 12000000 --time-limit 40 $SHOTS/$name.mp4")
        Thread.sleep(1_500)
        try {
            block()
            Thread.sleep(1_200)
        } finally {
            d.shell("pkill -INT screenrecord")
            Thread.sleep(2_000)
            pfd.close()
        }
        d.log("recorded $name")
    }

    private fun prepare(id: String): TesseraEditText {
        skin(classic = false)
        val e = openNote(id, note)
        focusFirstLine(e)
        return e
    }

    private fun openCard(e: TesseraEditText) {
        selectWord(e, "world")
        revealHighlight()
        Thread.sleep(800)
        pressHighlight()
        Thread.sleep(900)
    }

    @Test
    fun closingByAColorTheBackdropASwipeAndTheButton() {
        val e = prepare("mo-a")
        record("motion-r55-color-r62") { openCard(e); d.tap(dot(HighlightColor.Pink)); awaitCardClosed("color") }
        record("motion-r55-backdrop") {
            openCard(e)
            val card = d.byTag(UiTestTags.PopupCard).first().bounds
            val line = d.ui { e.layout.getLineForOffset(e.text.toString().indexOf("$LONG_TAIL 3")) }
            val (x, y) = at(e, d.ui { e.layout.getLineStart(line) } + 10)
            check(y < card.top)
            d.tap(x, y)
            awaitCardClosed("backdrop")
        }
        record("motion-r55-swipe") {
            openCard(e)
            val card = d.byTag(UiTestTags.PopupCard).first().bounds
            val y0 = card.top + d.dp(16f)
            d.shell("input swipe ${card.centerX()} $y0 ${card.centerX()} ${y0 + d.dp(300f)} 250")
            awaitCardClosed("swipe")
        }
        record("motion-r55-button") { openCard(e); d.tap(revealHighlight()); awaitCardClosed("button") }
    }

    @Test
    fun closingByBackTheKeyboardAndTheFormatsSheet() {
        val e = prepare("mo-b")
        record("motion-r55-more") {
            openCard(e)
            d.tap(d.await("⋯") { d.descs(s(R.string.toolbar_more)).firstOrNull { d.onScreen(it) && !it.inPopup } })
            d.await("the sheet") { d.nodes().firstOrNull { it.inPopup && it.text == s(R.string.editor_style_menu_title) } }
            Thread.sleep(900)
            d.back()
        }
        d.settle(800)
        focusFirstLine(e)
        record("motion-r55-ime") {
            openCard(e)
            d.ui { e.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(e.windowToken, 0) }
            awaitCardClosed("ime")
        }
        focusFirstLine(e)
        record("motion-r55-back") { openCard(e); d.back(); awaitCardClosed("back") }
    }

    private fun tick(id: String, name: String) {
        val e = prepare(id)
        val plain = range(e, "here")
        val pink = range(e, "pink")
        d.ui { e.setSelection(plain.first, plain.second) }
        d.settle(400)
        record(name) {
            pressHighlight()
            Thread.sleep(1_200)
            d.ui { e.setSelection(pink.first, pink.second) }
            Thread.sleep(1_500)
            d.ui { e.setSelection(plain.first, plain.second) }
            Thread.sleep(1_500)
            choose(HighlightColor.Pink, "$name: pink")
        }
    }

    @Test
    fun theTickMovesSmoothlyWhenTheSelectionChangesUnderTheOpenCard() = tick("mo-c", "motion-r66-tick")

    @Test
    fun theSameAtFiveTimesSlowerAnimations() {
        d.shell("settings put global animator_duration_scale 5")
        try {
            tick("mo-d", "motion-slow5-open-tick-color")
        } finally {
            d.shell("settings delete global animator_duration_scale")
        }
    }

    private companion object { const val SIZE = "720x1606" }
}
