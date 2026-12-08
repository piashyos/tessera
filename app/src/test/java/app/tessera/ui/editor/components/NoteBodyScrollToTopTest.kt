package app.tessera.ui.editor.components

import android.os.Looper
import app.tessera.ui.editor.engine.HostFixture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class NoteBodyScrollToTopTest {
    private var durationScale = 1f

    @Before
    fun rememberDurationScale() {
        durationScale = android.animation.ValueAnimator::class.java.getMethod("getDurationScale").invoke(null) as Float
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
    }

    @After
    fun restoreDurationScale() {
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, durationScale)
    }

    private fun long() = (1..60).joinToString("\n") { "Line $it with some words" }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun scrollsSmoothlyToTheTopAndReturnsAfterTheEnd() {
        val h = HostFixture(long())
        h.view.scrollTo(0, 500)
        assertEquals(500, h.view.scrollY)
        var done = false
        CoroutineScope(Dispatchers.Main.immediate).launch {
            NoteBodyActions(h.view).scrollToTop()
            done = true
        }
        assertFalse("the scroll has only started", done)
        assertEquals(500, h.view.scrollY)
        var last = 500
        repeat(40) {
            idle(16)
            assertTrue("the scroll only goes up: $last -> ${h.view.scrollY}", h.view.scrollY <= last)
            last = h.view.scrollY
        }
        idle(600)
        assertEquals(0, h.view.scrollY)
        assertTrue("returned after the scroll ended", done)
    }

    @Test
    fun returnsAtOnceWhenAlreadyAtTheTop() {
        val h = HostFixture(long())
        var done = false
        CoroutineScope(Dispatchers.Main.immediate).launch {
            NoteBodyActions(h.view).scrollToTop()
            done = true
        }
        idle(10)
        assertTrue(done)
        assertEquals(0, h.view.scrollY)
    }

    @Test
    fun theDefaultOfTheInterfaceDoesNothing() {
        val actions = object : RichBodyActions {
            override fun toggleBold() = Unit
            override fun toggleItalic() = Unit
            override fun toggleStrikethrough() = Unit
            override fun toggleParagraph() = Unit
            override fun toggleHeading1() = Unit
            override fun toggleHeading2() = Unit
            override fun toggleHeading3() = Unit
            override fun toggleHeading4() = Unit
            override fun toggleHeading5() = Unit
            override fun toggleHeading6() = Unit
            override fun toggleBulletList() = Unit
            override fun toggleTaskList() = Unit
            override fun focusBody() = Unit
        }
        var done = false
        CoroutineScope(Dispatchers.Main.immediate).launch {
            actions.scrollToTop()
            done = true
        }
        idle(10)
        assertTrue(done)
    }

    @Test
    fun aViewTakenOffTheWindowMidScrollStopsTheAnimatorAndReturns() {
        val activity = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        val view = app.tessera.ui.editor.engine.TesseraEditText(
            android.view.ContextThemeWrapper(activity, androidx.appcompat.R.style.Theme_AppCompat),
            app.tessera.ui.editor.engine.EngineTestStyle.create(),
        )
        view.setMarkdown(long())
        activity.setContentView(view, android.view.ViewGroup.LayoutParams(400, 800))
        idle(50)
        view.scrollTo(0, 500)
        assertEquals(500, view.scrollY)
        var done = false
        CoroutineScope(Dispatchers.Main.immediate).launch {
            NoteBodyActions(view).scrollToTop()
            done = true
        }
        activity.setContentView(android.view.View(activity))
        idle(16)
        assertTrue("returned after the view left the window", done)
        val stopped = view.scrollY
        idle(600)
        assertEquals("no animator drives the dead view", stopped, view.scrollY)
        assertEquals("the scroll stopped where it was", 500, stopped)
    }
}
