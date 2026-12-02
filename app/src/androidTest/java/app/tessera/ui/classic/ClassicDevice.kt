package app.tessera.ui.classic

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import app.tessera.ui.notes.AppearanceDevice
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

internal fun AppearanceDevice.shot(name: String) {
    shell("mkdir -p $ClassicShotDir")
    shell("screencap -p $ClassicShotDir/$name.png")
    log("shot $name")
}
