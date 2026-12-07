package app.tessera.ui.editor.components

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TableCellAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val md = "top\n| h0 | h1 |\n| --- | --- |\n| r1c0 |  |\n| r2c0 | r2c1 |\nbottom"
    private var downTime = 0L

    private fun host(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() }
        idle(60)
        rule.waitForIdle()
    }

    private fun centerOf(text: String): Offset {
        val b = rule.onNodeWithText(text).fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { host().getLocationInWindow(it) }
        return Offset(b.center.x - origin[0], b.center.y - origin[1])
    }

    private fun send(action: Int, at: Offset) = rule.runOnUiThread {
        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
        host().dispatchTouchEvent(e)
        e.recycle()
    }

    private fun show() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                NoteBody(markdown = md, onMarkdownChange = {}, onActionsReady = {}, onFormatStateChanged = {}, editable = true, onTableBarChanged = {}, modifier = Modifier.fillMaxSize())
            }
        }
        drawn()
    }

    private fun longPress(text: String) {
        val at = centerOf(text)
        downTime = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, at)
        idle(800)
        drawn()
        send(MotionEvent.ACTION_UP, at)
        drawn()
    }

    private fun nodeInfoOf(text: String): AccessibilityNodeInfoCompat {
        val overlayView = (host().getChildAt(1) as ViewGroup).getChildAt(0) as ViewGroup
        val composeView = overlayView.getChildAt(0)
        val delegate = ViewCompat.getAccessibilityDelegate(composeView)!!
        delegate.javaClass.declaredMethods.first { it.name.startsWith("setAccessibilityForceEnabledForTesting") }.also { it.isAccessible = true }.invoke(delegate, true)
        val populate = delegate.javaClass.declaredMethods.first { it.name == "populateAccessibilityNodeInfoProperties" && it.parameterCount == 3 }.also { it.isAccessible = true }
        val field: SemanticsNode = rule.onNodeWithText(text).fetchSemanticsNode()
        val info = AccessibilityNodeInfoCompat.obtain()
        info.setSource(composeView, field.id)
        populate.invoke(delegate, field.id, info, field)
        return info
    }

    @Test fun the_cell_that_talkback_focuses_carries_the_selected_state_and_an_unselected_one_does_not() {
        shadowOf(rule.activity.getSystemService(AccessibilityManager::class.java)).apply { setEnabled(true); setTouchExplorationEnabled(true) }
        show()
        longPress("r2c0")
        val selected = nodeInfoOf("r2c0")
        val other = nodeInfoOf("r1c0")
        assertTrue("the field is what TalkBack focuses", selected.isScreenReaderFocusable && selected.isEditable)
        assertTrue("a selected cell is checkable and checked in the node info", selected.isCheckable && selected.isChecked)
        assertFalse("an unselected cell has no such state", other.isCheckable || other.isChecked)
        assertEquals("no state text on an unselected cell", null, other.stateDescription)
    }
}
