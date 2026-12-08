package app.tessera.data.remote

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UnsplashUrlsTest {
    @Test
    fun `image url accepts only https on the images host`() {
        assertTrue(isUnsplashImageUrl("https://images.unsplash.com/photo-1?ixid=a&w=1080"))
        assertTrue(isUnsplashImageUrl("https://images.unsplash.com:443/photo-1"))
        assertFalse(isUnsplashImageUrl("http://images.unsplash.com/photo-1"))
        assertFalse(isUnsplashImageUrl("https://images.unsplash.com.evil.com/photo-1"))
        assertFalse(isUnsplashImageUrl("https://images.unsplash.com@evil.com/photo-1"))
        assertFalse(isUnsplashImageUrl("https://evil.com/?https://images.unsplash.com/"))
        assertFalse(isUnsplashImageUrl("https://plus.unsplash.com/premium_photo-1"))
        assertFalse(isUnsplashImageUrl("https://unsplash.com/photos/1"))
        assertFalse(isUnsplashImageUrl("not a url"))
        assertFalse(isUnsplashImageUrl(""))
    }

    @Test
    fun `profile url accepts only https on the unsplash host`() {
        assertTrue(isUnsplashProfileUrl("https://unsplash.com/@ann"))
        assertFalse(isUnsplashProfileUrl("http://unsplash.com/@ann"))
        assertFalse(isUnsplashProfileUrl("https://unsplash.com.evil.com/@ann"))
        assertFalse(isUnsplashProfileUrl("https://unsplash.com@evil.com/@ann"))
        assertFalse(isUnsplashProfileUrl("https://images.unsplash.com/@ann"))
        assertFalse(isUnsplashProfileUrl("https://www.unsplash.com/@ann"))
    }
}
