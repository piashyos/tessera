package app.tessera.ui.journal

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayTransitionGeometryTest {
    private val screen = Size(1000f, 2000f)
    private val source = Rect(50f, 400f, 950f, 600f)

    @Test
    fun progressZeroIsSourceAndOneIsScreen() {
        assertEquals(source, containerRect(source, screen, 0f, 0f))
        assertEquals(Rect(0f, 0f, 1000f, 2000f), containerRect(source, screen, 1f, 0f))
    }

    @Test
    fun midProgressLiesBetweenSourceAndScreen() {
        val mid = containerRect(source, screen, 0.5f, 0f)
        assertTrue(mid.left < source.left && mid.left > 0f)
        assertTrue(mid.top < source.top && mid.top > 0f)
        assertTrue(mid.bottom > source.bottom && mid.bottom < 2000f)
    }

    @Test
    fun dragShrinksAroundFingerAndKeepsAspect() {
        val rect = draggedScreenRect(screen, 200f)
        assertEquals(0.9f, rect.width / screen.width, 1e-4f)
        assertEquals(0.9f, rect.height / screen.height, 1e-4f)
        assertEquals(200f, rect.top, 1e-3f)
        assertEquals(500f, rect.center.x, 1e-3f)
    }

    @Test
    fun dragBelowZeroKeepsTheScreenAtTheTop() {
        assertEquals(0f, draggedScreenRect(screen, -50f).top, 1e-3f)
    }

    @Test
    fun releaseThresholds() {
        assertFalse(shouldCloseOnRelease(0.10f * 2000f, 0f, 2000f, 3f))
        assertTrue(shouldCloseOnRelease(0.20f * 2000f, 0f, 2000f, 3f))
        assertTrue(shouldCloseOnRelease(0.08f * 2000f, 1500f * 3f, 2000f, 3f))
        assertFalse(shouldCloseOnRelease(0.08f * 2000f, 900f * 3f, 2000f, 3f))
    }

    @Test
    fun behindClearsAsScreenIsDragged() {
        assertEquals(1f, behindFraction(1f, 0f, 2000f), 1e-4f)
        assertTrue(behindFraction(1f, 300f, 2000f) < 1f)
        assertEquals(1f / 3f, behindFraction(1f, 200f, 2000f), 1e-3f)
        assertEquals(0f, behindFraction(1f, 300f, 2000f), 1e-4f)
        assertEquals(0f, behindFraction(0f, 0f, 2000f), 1e-4f)
    }

    @Test
    fun overshootProgressIsClamped() {
        assertEquals(1f, behindFraction(1.2f, 0f, 2000f), 1e-4f)
        assertEquals(0f, behindFraction(-0.1f, 0f, 2000f), 1e-4f)
    }
}
