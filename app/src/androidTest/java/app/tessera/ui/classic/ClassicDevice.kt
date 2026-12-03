package app.tessera.ui.classic

import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import app.tessera.R
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.notes.UiNode
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val ClassicShotDir = "/data/local/tmp/classic-qa"

internal fun AppearanceDevice.verticalScrollers(): List<Rect> = ui {
    val roots = mutableListOf<ViewRootForTest>()
    fun collect(v: View) {
        if (v is ViewRootForTest) roots += v else if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
    }
    WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.isShown }.forEach(::collect)
    buildList {
        fun walk(n: SemanticsNode) {
            if (SemanticsProperties.VerticalScrollAxisRange in n.config) {
                val p = n.positionOnScreen
                add(Rect(p.x.roundToInt(), p.y.roundToInt(), (p.x + n.size.width).roundToInt(), (p.y + n.size.height).roundToInt()))
            }
            n.children.forEach(::walk)
        }
        roots.forEach { walk(it.semanticsOwner.unmergedRootSemanticsNode) }
    }
}

internal fun AppearanceDevice.navBarBottom(): Int =
    activity()?.let { a -> ui { a.window.decorView.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom } } ?: 0

internal fun AppearanceDevice.toDp(px: Int): Float = px / density

internal fun AppearanceDevice.searchHint(): UiNode? = nodes().firstOrNull {
    it.text == ctx.getString(R.string.search_hint) && onScreen(it) && it.bounds.bottom < screenHeight() / 3
}

internal fun AppearanceDevice.searchPill(): UiNode? {
    val all = nodes()
    val hint = all.firstOrNull { it.text == ctx.getString(R.string.search_hint) && onScreen(it) && it.bounds.bottom < screenHeight() / 3 }
        ?: return null
    return all.filter { it.clickable && onScreen(it) && it.bounds.contains(hint.bounds) }.minByOrNull { it.bounds.width() * it.bounds.height() }
}

internal fun AppearanceDevice.systemColor(name: String, dark: Boolean): Int =
    android.graphics.Color.parseColor(shell("cmd overlay lookup android android:color/system_${name}_${if (dark) "dark" else "light"}").trim())

internal fun sameColor(a: Int, b: Int, tol: Int = 2) =
    abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) <= tol &&
        abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) <= tol &&
        abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) <= tol

internal fun Bitmap.spanX(y: Int, from: Int, to: Int, fill: Int): IntRange? {
    val l = (from.coerceAtLeast(0) until to.coerceAtMost(width)).firstOrNull { sameColor(getPixel(it, y), fill) } ?: return null
    val r = (to.coerceAtMost(width) - 1 downTo l).first { sameColor(getPixel(it, y), fill) }
    return l..r
}

internal fun Bitmap.spanY(x: Int, from: Int, to: Int, fill: Int): IntRange? {
    val t = (from.coerceAtLeast(0) until to.coerceAtMost(height)).firstOrNull { sameColor(getPixel(x, it), fill) } ?: return null
    val b = (t until to.coerceAtMost(height)).takeWhile { sameColor(getPixel(x, it), fill) }.last()
    return t..b
}

internal fun AppearanceDevice.paintedPill(pill: UiNode, dark: Boolean, from: Int = 0, to: Int = screenWidth()): Rect? {
    val fill = systemColor("surface_bright", dark)
    val bmp = screenshot()
    val y = pill.bounds.centerY()
    val xs = bmp.spanX(y, from, to, fill) ?: return null
    val x = xs.last - dp(100f)
    val ys = bmp.spanY(x, (pill.bounds.top - dp(24f)).coerceAtLeast(0), pill.bounds.bottom + dp(24f), fill) ?: return null
    return Rect(xs.first, ys.first, xs.last + 1, ys.last + 1)
}

internal fun AppearanceDevice.shot(name: String) {
    shell("mkdir -p $ClassicShotDir")
    shell("screencap -p $ClassicShotDir/$name.png")
    log("shot $name")
}
