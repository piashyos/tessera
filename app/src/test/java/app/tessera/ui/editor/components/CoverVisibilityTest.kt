package app.tessera.ui.editor.components

import app.tessera.domain.model.NoteCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverVisibilityTest {
    private fun cover(id: String) = NoteCover(id, "https://images.unsplash.com/$id", "#336699", "Author $id", "https://unsplash.com/@$id")

    private val a = cover("a")
    private val b = cover("b")
    private val c = cover("c")

    @Test fun the_first_cover_is_visible_at_once() {
        val v = CoverVisibility()
        v.onCover(a)
        assertEquals(a, v.visible)
        assertNull(v.incoming)
    }

    @Test fun a_new_photo_waits_for_its_load_and_the_old_one_stays_visible() {
        val v = CoverVisibility(a)
        v.onCover(b)
        assertEquals(a, v.visible)
        assertEquals(b, v.incoming)
    }

    @Test fun a_loaded_photo_becomes_visible_when_it_starts_to_show() {
        val v = CoverVisibility(a)
        v.onCover(b)
        v.onReveal("b")
        assertEquals(b, v.visible)
        assertEquals(a, v.base)
        v.onSettled("b")
        assertEquals(b, v.visible)
        assertEquals(b, v.base)
        assertNull(v.incoming)
    }

    @Test fun a_failed_photo_becomes_visible_at_once_with_its_fill() {
        val v = CoverVisibility(a)
        v.onCover(b)
        v.onFailed("b")
        assertEquals(b, v.visible)
        assertNull(v.incoming)
    }

    @Test fun a_photo_that_loads_after_a_newer_one_came_never_becomes_visible() {
        val v = CoverVisibility(a)
        v.onCover(b)
        v.onCover(c)
        v.onReveal("b")
        v.onSettled("b")
        v.onFailed("b")
        assertEquals(a, v.visible)
        assertEquals(c, v.incoming)
        v.onReveal("c")
        assertEquals(c, v.visible)
    }

    @Test fun a_new_photo_while_the_previous_one_is_showing_keeps_the_shown_author() {
        val v = CoverVisibility(a)
        v.onCover(b)
        v.onReveal("b")
        v.onCover(c)
        assertEquals(b, v.visible)
        assertEquals(c, v.incoming)
    }

    @Test fun the_old_photo_back_cancels_the_pending_one() {
        val v = CoverVisibility(a)
        v.onCover(b)
        v.onCover(a)
        assertEquals(a, v.visible)
        assertNull(v.incoming)
        v.onReveal("b")
        assertEquals(a, v.visible)
    }

    @Test fun a_removed_cover_stays_visible_for_the_fade_and_a_new_one_starts_fresh() {
        val v = CoverVisibility(a)
        v.onRemoved()
        assertEquals(a, v.visible)
        v.onCover(b)
        assertEquals(b, v.visible)
        assertNull(v.incoming)
    }
}
