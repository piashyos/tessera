package app.tessera.ui.editor.cover

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.CoverPhoto
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class CoverPickerScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val palette = listOf(
        "#2E6F95" to "#9AD1D4",
        "#C8553D" to "#F6B26B",
        "#3A5A40" to "#A3B18A",
        "#6C4AB6" to "#C9B6F2",
        "#264653" to "#E9C46A",
        "#8D99AE" to "#EDF2F4",
    )

    private val authors = listOf("Ann Lee", "Bruno Katz", "A very long photographer name that does not fit", "Chen Wei", "Dmitri", "Eve")

    private val photos = palette.mapIndexed { index, (from, _) ->
        CoverPhoto(
            id = "photo-$index",
            thumbUrl = "https://images.unsplash.com/photo-$index?w=400",
            imageUrl = "https://images.unsplash.com/photo-$index",
            color = if (index == 4) null else from,
            authorName = authors[index],
            authorUrl = if (index == 5) "" else "https://unsplash.com/@author$index",
            downloadLocation = "https://api.unsplash.com/photos/photo-$index/download",
        )
    }

    private val bitmaps: Map<String, Bitmap> = photos.mapIndexed { index, photo ->
        val (from, to) = palette[index]
        val bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 300f, 200f,
                android.graphics.Color.parseColor(from), android.graphics.Color.parseColor(to),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(bitmap).drawRect(0f, 0f, 300f, 200f, paint)
        photo.id to bitmap
    }.toMap()

    private fun statePhotos() = CoverPickerState(content = CoverPickerContent.Photos(photos))
    private fun stateLoading() = CoverPickerState(content = CoverPickerContent.Loading)
    private fun stateEmpty() = CoverPickerState(content = CoverPickerContent.Empty)
    private fun stateFailed() = CoverPickerState(content = CoverPickerContent.Failed)
    private fun stateRateLimited() = CoverPickerState(content = CoverPickerContent.RateLimited)
    private fun stateNotConfigured() = CoverPickerState(content = CoverPickerContent.NotConfigured)
    private fun typed() = CoverPickerState(
        query = "mountain lake",
        selectedPreset = null,
        content = CoverPickerContent.Photos(photos.take(4)),
    )

    private fun capture(name: String, dark: Boolean, classic: Boolean, state: CoverPickerState) {
        composeRule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                CoverPickerSheet(
                    state = state,
                    onQueryChange = {},
                    onSearch = {},
                    onPresetClick = {},
                    onRetry = {},
                    onPhotoClick = {},
                    onDismissRequest = {},
                    imageModel = { bitmaps.getValue(it.id) },
                )
            }
        }
        repeat(20) {
            composeRule.waitForIdle()
            Thread.sleep(50)
        }
        composeRule.waitForIdle()
        captureScreenRoboImage("ui/editor/cover/$name.png")
    }

    @Test fun photos_tessera_light() = capture("cover_picker_photos_tessera_light", dark = false, classic = false, state = statePhotos())
    @Test fun photos_tessera_dark() = capture("cover_picker_photos_tessera_dark", dark = true, classic = false, state = statePhotos())
    @Test fun photos_classic_light() = capture("cover_picker_photos_classic_light", dark = false, classic = true, state = statePhotos())
    @Test fun photos_classic_dark() = capture("cover_picker_photos_classic_dark", dark = true, classic = true, state = statePhotos())
    @Test fun loading_tessera_light() = capture("cover_picker_loading_tessera_light", dark = false, classic = false, state = stateLoading())
    @Test fun loading_tessera_dark() = capture("cover_picker_loading_tessera_dark", dark = true, classic = false, state = stateLoading())
    @Test fun loading_classic_light() = capture("cover_picker_loading_classic_light", dark = false, classic = true, state = stateLoading())
    @Test fun loading_classic_dark() = capture("cover_picker_loading_classic_dark", dark = true, classic = true, state = stateLoading())
    @Test fun empty_tessera_light() = capture("cover_picker_empty_tessera_light", dark = false, classic = false, state = stateEmpty())
    @Test fun empty_tessera_dark() = capture("cover_picker_empty_tessera_dark", dark = true, classic = false, state = stateEmpty())
    @Test fun empty_classic_light() = capture("cover_picker_empty_classic_light", dark = false, classic = true, state = stateEmpty())
    @Test fun empty_classic_dark() = capture("cover_picker_empty_classic_dark", dark = true, classic = true, state = stateEmpty())
    @Test fun failed_tessera_light() = capture("cover_picker_failed_tessera_light", dark = false, classic = false, state = stateFailed())
    @Test fun failed_tessera_dark() = capture("cover_picker_failed_tessera_dark", dark = true, classic = false, state = stateFailed())
    @Test fun failed_classic_light() = capture("cover_picker_failed_classic_light", dark = false, classic = true, state = stateFailed())
    @Test fun failed_classic_dark() = capture("cover_picker_failed_classic_dark", dark = true, classic = true, state = stateFailed())
    @Test fun rate_limited_tessera_light() = capture("cover_picker_rate_limited_tessera_light", dark = false, classic = false, state = stateRateLimited())
    @Test fun rate_limited_tessera_dark() = capture("cover_picker_rate_limited_tessera_dark", dark = true, classic = false, state = stateRateLimited())
    @Test fun rate_limited_classic_light() = capture("cover_picker_rate_limited_classic_light", dark = false, classic = true, state = stateRateLimited())
    @Test fun rate_limited_classic_dark() = capture("cover_picker_rate_limited_classic_dark", dark = true, classic = true, state = stateRateLimited())
    @Test fun not_configured_tessera_light() = capture("cover_picker_not_configured_tessera_light", dark = false, classic = false, state = stateNotConfigured())
    @Test fun not_configured_tessera_dark() = capture("cover_picker_not_configured_tessera_dark", dark = true, classic = false, state = stateNotConfigured())
    @Test fun not_configured_classic_light() = capture("cover_picker_not_configured_classic_light", dark = false, classic = true, state = stateNotConfigured())
    @Test fun not_configured_classic_dark() = capture("cover_picker_not_configured_classic_dark", dark = true, classic = true, state = stateNotConfigured())
    @Test fun typed_tessera_light() = capture("cover_picker_typed_tessera_light", dark = false, classic = false, state = typed())
    @Test fun typed_tessera_dark() = capture("cover_picker_typed_tessera_dark", dark = true, classic = false, state = typed())
    @Test fun typed_classic_light() = capture("cover_picker_typed_classic_light", dark = false, classic = true, state = typed())
    @Test fun typed_classic_dark() = capture("cover_picker_typed_classic_dark", dark = true, classic = true, state = typed())
}
