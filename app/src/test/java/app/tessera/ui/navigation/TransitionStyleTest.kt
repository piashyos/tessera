package app.tessera.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionStyleTest {
    @Test
    fun classicPicksSharedAxis() {
        assertEquals(TransitionStyle.SharedAxisX, transitionStyleFor(classic = true))
    }

    @Test
    fun regularKeepsTesseraTransitions() {
        assertEquals(TransitionStyle.Tessera, transitionStyleFor(classic = false))
    }

    @Test
    fun forwardKeepsTheFadeThroughSplit() {
        assertEquals(105, SharedAxisTransitions.FADE_OUT)
        assertEquals(195, SharedAxisTransitions.FADE_IN)
    }
}
