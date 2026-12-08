package app.tessera.ui.editor.cover

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CoverSupportTest {

    @Test
    fun `a six digit hex becomes a colour`() {
        assertEquals(Color(red = 0x33, green = 0x66, blue = 0x99), coverColorOrNull("#336699"))
        assertEquals(Color(red = 0xAB, green = 0xCD, blue = 0xEF), coverColorOrNull("#abcdef"))
    }

    @Test
    fun `a broken or missing colour gives null and does not throw`() {
        listOf(null, "", "#", "336699", "#33669", "#3366999", "#33669G", "red", "#33 699", "#336699\n").forEach {
            assertNull(coverColorOrNull(it), "[$it]")
        }
    }

    @Test
    fun `the utm pair goes after the address`() {
        assertEquals(
            "https://unsplash.com/@ann?utm_source=tessera&utm_medium=referral",
            withUnsplashUtm("https://unsplash.com/@ann"),
        )
    }

    @Test
    fun `an address that has a query gets the utm pair with an ampersand`() {
        assertEquals(
            "https://unsplash.com/@ann?x=1&utm_source=tessera&utm_medium=referral",
            withUnsplashUtm("https://unsplash.com/@ann?x=1"),
        )
    }

    @Test
    fun `the footer link is the home page with utm`() {
        assertEquals("https://unsplash.com/?utm_source=tessera&utm_medium=referral", UnsplashHomeUrl)
    }
}
