package app.tessera.ui.editor

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.core.ui.UiTestTags
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.components.TableOverlayHost
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TableBarLeaveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val md = "top\n| h0 | h1 |\n| --- | --- |\n| r1c0 | r1c1 |\nbottom"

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

    private fun show(classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                NoteEditorScreen(
                    state = NoteEditorState(content = md, isLoading = false),
                    onContentChange = {},
                    onAddTag = {},
                    onRemoveTag = {},
                    onTogglePin = {},
                    onBack = {},
                    onDelete = {},
                )
            }
        }
        idle(100)
        drawn()
    }

    private fun longPressOn(text: String) {
        val b = rule.onNodeWithText(text).fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { host().getLocationInWindow(it) }
        val x = b.center.x - origin[0]
        val y = b.center.y - origin[1]
        val down = SystemClock.uptimeMillis()
        rule.runOnUiThread {
            val e = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
            host().dispatchTouchEvent(e)
            e.recycle()
        }
        idle(800)
        drawn()
        rule.runOnUiThread {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0)
            host().dispatchTouchEvent(e)
            e.recycle()
        }
        drawn()
    }

    private fun leavesWithTheTableBar(classic: Boolean) {
        show(classic)
        longPressOn("r1c0")
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Done selecting").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(60)
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        rule.mainClock.advanceTimeBy(3000)
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
    }

    @Test fun the_pill_leaves_with_the_table_bar_it_had_when_the_exit_button_was_pressed() = leavesWithTheTableBar(classic = false)

    @Test fun the_classic_bar_leaves_with_the_table_bar_it_had_when_the_exit_button_was_pressed() = leavesWithTheTableBar(classic = true)

    private fun dispatchInsets(imeVisible: Boolean) = rule.runOnUiThread {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 72))
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, if (imeVisible) 800 else 0))
            .setVisible(WindowInsetsCompat.Type.ime(), imeVisible)
            .build()
        val content = rule.activity.findViewById<ViewGroup>(android.R.id.content)
        ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
    }

    @Test fun the_classic_bar_does_not_grow_while_it_leaves_with_the_keyboard() {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        show(classic = true)
        dispatchInsets(imeVisible = true)
        rule.waitForIdle()
        rule.onNodeWithText("r1c0").performSemanticsAction(SemanticsActions.RequestFocus)
        drawn()
        val shown = rule.onNodeWithTag(UiTestTags.EditorBottomBar).fetchSemanticsNode().size.height
        rule.mainClock.autoAdvance = false
        dispatchInsets(imeVisible = false)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        val heights = mutableListOf<Int>()
        repeat(12) {
            rule.mainClock.advanceTimeBy(16)
            val nodes = rule.onAllNodesWithTag(UiTestTags.EditorBottomBar).fetchSemanticsNodes()
            if (nodes.isNotEmpty()) heights += nodes.single().size.height
        }
        assertTrue("the bar was seen while it left", heights.isNotEmpty())
        assertTrue("the bar is $shown px with the keyboard and never taller while it leaves: $heights", heights.all { it <= shown })
    }
}
