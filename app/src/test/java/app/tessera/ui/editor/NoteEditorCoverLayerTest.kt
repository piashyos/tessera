package app.tessera.ui.editor

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import android.graphics.Color
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.view.drawToBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import app.tessera.R
import app.tessera.ui.editor.components.CoverAttributionPillTag
import app.tessera.ui.editor.components.CoverAttributionTag
import app.tessera.ui.editor.cover.CoverPickerViewModel
import app.tessera.test.fakes.FakeCoverPhotoRepository
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.model.CoverPhoto
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHasClickAction
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.ShareRole
import app.tessera.ui.editor.components.CoverLayerTag
import app.tessera.ui.editor.components.coverTextInsetPx
import app.tessera.ui.editor.engine.TesseraEditText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class NoteEditorCoverLayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var durationScale = 1f

    @Before
    fun scaleOn() {
        val c = android.animation.ValueAnimator::class.java
        durationScale = c.getMethod("getDurationScale").invoke(null) as Float
        c.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
    }

    @After
    fun scaleOff() {
        coil.Coil.reset()
        android.animation.ValueAnimator::class.java
            .getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, durationScale)
    }

    private val first = NoteCover("a", "https://images.unsplash.com/a", "#336699", "Ann", "https://unsplash.com/@ann")
    private val second = NoteCover("b", "https://images.unsplash.com/b", "#993366", "Bob", "https://unsplash.com/@bob")
    private val BarSurface = androidx.compose.ui.graphics.Color(0xFFFFB3B3)
    private val long = (1..80).joinToString("\n\n") { "Paragraph $it with some words in it" }

    private var state by mutableStateOf(NoteEditorState(content = long, isLoading = false, isOwner = true))
    private val shown = mutableListOf<String>()
    private val removed = mutableListOf<Unit>()

    private fun show(
        initial: NoteEditorState,
        removeEffect: Boolean = false,
        classic: Boolean = false,
        barSurface: androidx.compose.ui.graphics.Color? = null,
        initialFrames: Int = 6,
        coverGradient: Boolean = true,
        attributionHidden: Boolean = false,
        picker: CoverPickerViewModel? = null,
        pick: (CoverPhoto) -> Unit = {},
        imageModel: (NoteCover) -> Any = { "file:///missing-${it.photoId}.jpg" },
    ) {
        state = initial
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                val scheme = MaterialTheme.colorScheme
                MaterialTheme(colorScheme = if (barSurface != null) scheme.copy(surface = barSurface) else scheme) {
                CompositionLocalProvider(LocalCoverGradient provides coverGradient, LocalCoverAttributionHidden provides attributionHidden) {
                Surface(Modifier.fillMaxSize(), color = scheme.background) {
                    NoteEditorScreen(
                        state = state,
                        onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                        onRemoveCover = {
                            removed += Unit
                            if (removeEffect) state = state.copy(cover = null)
                        },
                        coverPicker = picker,
                        onSetCover = pick,
                        coverImageModel = { shown += it.photoId; imageModel(it) },
                    )
                }
                }
                }
            }
        }
        scaleOn()
        frames(initialFrames)
    }

    private fun frames(n: Int) {
        repeat(n) {
            android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }
    }

    private fun settle() {
        repeat(120) {
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeBy(16)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }
    }

    private fun editor(): TesseraEditText {
        fun find(v: View): TesseraEditText? =
            if (v is TesseraEditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no editor")
    }

    private fun density() = rule.activity.resources.displayMetrics.density

    private fun px(dp: Int) = (dp * density()).toInt()

    private fun editorTop(): Int {
        val xy = IntArray(2)
        editor().getLocationInWindow(xy)
        return xy[1]
    }

    private fun expectedInset(): Int = maxOf(px(40), px(300) + px(16) - editorTop() - px(8))

    private fun expectedBlockInset(): Int = px(200) + px(16) - px(8)

    private fun layerFraction(fillRed: Float = 0x33 / 255f): Float {
        if (rule.onAllNodesWithTag(CoverLayerTag).fetchSemanticsNodes().isEmpty()) return 0f
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val bg = Color.red(bitmap.getPixel(px(4), px(700))) / 255f
        return (Color.red(bitmap.getPixel(px(4), px(150))) / 255f - bg) / (fillRed - bg)
    }

    private fun darkestRed(left: Int, top: Int, right: Int, bottom: Int): Float {
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        var darkest = 1f
        for (x in left until right step 2) for (y in top until bottom step 2) {
            darkest = minOf(darkest, Color.red(bitmap.getPixel(x, y)) / 255f)
        }
        return darkest
    }

    private fun editorOrNull(): TesseraEditText? = runCatching { editor() }.getOrNull()

    private fun pillBounds() = rule.onNodeWithTag(CoverAttributionPillTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun settleAndScroll(y: Int) {
        rule.runOnUiThread { editor().scrollTo(0, y) }
        frames(3)
    }

    @Test fun h_follows_the_formula_with_and_without_tag_chips() {
        show(NoteEditorState(content = long, isLoading = false, isShared = true, myRole = ShareRole.VIEWER, cover = first))
        settle()
        val withoutTags = editor().topInset
        assertEquals(expectedInset(), withoutTags)

        rule.runOnUiThread { state = state.copy(tags = listOf("alpha", "beta")) }
        settle()
        val withTags = editor().topInset
        assertEquals(expectedInset(), withTags)
        assertTrue("chips take room: $withTags < $withoutTags", withTags < withoutTags)
    }

    @Test fun the_minimum_is_forty_dp_and_the_formula_is_pure() {
        assertEquals(px(40), coverTextInsetPx(px(300), px(280), px(16), px(8), px(40)))
        assertEquals(px(300 + 16 - 100 - 8), coverTextInsetPx(px(300), px(100), px(16), px(8), px(40)))
    }

    @Test fun a_note_opened_with_a_cover_has_no_entry_animation() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        frames(2)
        assertEquals(expectedInset(), editor().topInset)
        assertEquals(1f, layerFraction(), 0.02f)
    }

    @Test fun a_cover_added_to_an_open_note_appears_and_the_text_moves_down_in_between_frames() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true))
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(0)
        assertEquals(0, editor().topInset)

        rule.runOnUiThread { state = state.copy(cover = first) }
        frames(4)
        val target = expectedInset()
        val mid = editor().topInset
        assertTrue("0 < $mid < $target", mid in 1 until target)
        val alpha = layerFraction()
        assertTrue("0 < $alpha < 1", alpha > 0.01f && alpha < 0.99f)

        settle()
        assertEquals(target, editor().topInset)
        assertEquals(1f, layerFraction(), 0.02f)
    }

    @Test fun a_cover_removed_from_an_open_note_fades_and_the_text_moves_up_in_between_frames() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        val target = expectedInset()
        rule.runOnUiThread { state = state.copy(cover = null) }
        frames(4)
        val mid = editor().topInset
        assertTrue("0 < $mid < $target", mid in 1 until target)
        val alpha = layerFraction()
        assertTrue("0 < $alpha < 1", alpha > 0.01f && alpha < 0.99f)

        settle()
        assertEquals(0, editor().topInset)
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(0)
    }

    @Test fun an_own_removal_while_scrolled_scrolls_to_the_top_first_and_the_layer_keeps_the_old_cover() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), removeEffect = true)
        settle()
        settleAndScroll(600)
        val before = editor().scrollY
        assertTrue("scrolled: $before", before > 100)

        rule.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        frames(2)
        rule.onNodeWithText(rule.activity.getString(R.string.editor_cover_remove)).performClick()
        frames(3)

        assertEquals(1, removed.size)
        assertEquals(null, state.cover)
        assertEquals(1f, layerFraction(), 0.02f)
        assertEquals("only the old cover was shown: $shown", setOf("a"), shown.toSet())
        assertEquals(expectedInset(), editor().topInset)
        val during = editor().scrollY
        assertTrue("the scroll is on its way: $during < $before", during < before)

        settle()
        assertEquals(0, editor().scrollY)
        assertEquals(0, editor().topInset)
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(0)
    }

    @Test fun a_synced_cover_change_while_scrolled_leaves_the_scroll_alone() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        settleAndScroll(600)
        val before = editor().scrollY
        assertTrue(before > 100)
        val target = editor().topInset
        rule.runOnUiThread {
            val e = editor()
            val line = e.layout.getLineForVertical(before + 300)
            e.setSelection(e.layout.getLineStart(line))
        }
        frames(2)
        val anchored = editor().scrollY

        rule.runOnUiThread { state = state.copy(cover = null) }
        frames(4)
        assertTrue("the layer already leaves: ${editor().topInset} < $target", editor().topInset < target)
        settle()
        assertEquals("no scrollToTop: the scroll stays", anchored, editor().scrollY)
    }

    private val light = NoteCover("l", "https://images.unsplash.com/l", "#DDEEFF", "Ann", "https://unsplash.com/@ann")
    private val lightRed = 0xDD / 255f

    private fun textAt(top: Int, height: Int): Boolean =
        darkestRed(px(100), top, px(300), top + height) < 0.45f

    @Test fun a_note_opened_through_loading_never_shows_the_body_above_its_place_nor_animates_the_cover() {
        show(NoteEditorState(isLoading = true, isOwner = true))
        rule.runOnUiThread { state = state.copy(isLoading = false, content = long, cover = light) }
        var firstTextFrameInset = -1
        var textAtTargetSeen = false
        repeat(40) {
            frames(1)
            val e = editorOrNull()
            if (e != null) {
                val top = editorTop()
                assertTrue("text above its place at the frame $it", !textAt(top + px(2), px(26)))
                val fraction = layerFraction(lightRed)
                assertTrue("layer alpha is 0 or 1, was $fraction", fraction < 0.03f || fraction > 0.97f)
                if (!textAtTargetSeen && textAt(top + e.topInset + px(2), px(30))) {
                    textAtTargetSeen = true
                    firstTextFrameInset = e.topInset
                    assertEquals(expectedInset(), e.topInset)
                }
            }
        }
        assertTrue("the body showed up", textAtTargetSeen)
        assertEquals(expectedInset(), firstTextFrameInset)
    }

    @Test fun in_classic_a_removed_cover_fades_instead_of_vanishing() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), classic = true)
        settle()
        assertEquals(1f, layerFraction(), 0.02f)
        rule.runOnUiThread { state = state.copy(cover = null) }
        frames(4)
        val alpha = layerFraction()
        assertTrue("0 < $alpha < 1", alpha > 0.01f && alpha < 0.99f)
        settle()
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(0)
    }

    @Test fun an_own_change_of_the_photo_while_scrolled_scrolls_to_the_top_before_the_new_photo_shows() {
        val photo = samplePhoto("b").copy(thumbUrl = "file:///missing.jpg")
        val covers = FakeCoverPhotoRepository(result = CoverPhotosResult.Photos(listOf(photo)))
        show(
            NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first),
            picker = CoverPickerViewModel(covers),
            pick = { state = state.copy(cover = second) },
        )
        settle()
        settleAndScroll(600)
        val before = editor().scrollY
        assertTrue(before > 100)
        rule.runOnUiThread {
            val e = editor()
            val line = e.layout.getLineForVertical(before + 300)
            e.setSelection(e.layout.getLineStart(line))
        }
        frames(2)

        rule.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        frames(2)
        rule.onNodeWithText(rule.activity.getString(R.string.editor_cover_change)).performClick()
        val label = rule.activity.getString(R.string.cover_photo_description, photo.authorName)
        var waited = 0
        while (rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isEmpty() && waited++ < 200) {
            frames(1)
            Thread.sleep(10)
        }
        rule.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("the new cover is in the state", "b", state.cover?.photoId)
        assertTrue("the scroll has not finished at the click: ${editor().scrollY}", editor().scrollY > 0)
        assertTrue("the new photo is not shown at the click: $shown", "b" !in shown)
        var sawScrolledTopWithOldPhoto = false
        repeat(30) {
            frames(1)
            if ("b" in shown) assertEquals("the new photo only after the scroll", 0, editor().scrollY)
            else if (editor().scrollY == 0) sawScrolledTopWithOldPhoto = true
        }
        assertTrue("the scroll ended before the new photo showed", sawScrolledTopWithOldPhoto)
        assertTrue("the new photo is shown after the scroll: $shown", "b" in shown)
    }

    @Test fun a_change_of_the_chips_height_moves_the_text_at_once_without_a_spring() {
        show(NoteEditorState(content = long, isLoading = false, isShared = true, myRole = ShareRole.VIEWER, cover = first))
        settle()
        val before = editor().topInset
        rule.runOnUiThread { state = state.copy(tags = listOf("alpha", "beta")) }
        frames(3)
        val after = editor().topInset
        assertTrue("the inset changed: $before -> $after", after < before)
        assertEquals(expectedInset(), after)
    }

    @Test fun the_attribution_zone_is_48dp_tall_8dp_wider_per_side_and_grows_only_up_and_sideways() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        val zone = rule.onNodeWithTag(CoverAttributionTag).fetchSemanticsNode().boundsInRoot
        val pill = pillBounds()
        assertEquals(px(48).toFloat(), zone.height, 1f)
        assertEquals(pill.bottom, zone.bottom, 2f)
        assertEquals(px(8).toFloat(), pill.left - zone.left, 1f)
        assertEquals(px(8).toFloat(), zone.right - pill.right, 1f)
        assertEquals("the pill stands 8dp above the bottom of the cover", (px(300) - px(8)).toFloat(), pill.bottom, 2f)
    }

    private fun openedUrl(): String? =
        shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).nextStartedActivity?.data?.toString()

    private fun tapPart(text: String, dyDp: Int = 0) {
        val part = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val zone = rule.onNodeWithTag(CoverAttributionTag).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag(CoverAttributionTag).performTouchInput {
            click(androidx.compose.ui.geometry.Offset(part.center.x - zone.left, part.center.y - zone.top - dyDp * density()))
        }
        rule.waitForIdle()
    }

    private val authorProfile = "https://unsplash.com/@ann?utm_source=tessera&utm_medium=referral"
    private val unsplashHome = "https://unsplash.com/?utm_source=tessera&utm_medium=referral"

    @Test fun the_attribution_reads_photo_by_the_author_on_unsplash() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertEquals("Photo by %1\$s on %2\$s", rule.activity.getString(R.string.cover_attribution))
        assertEquals("Photo by Ann on Unsplash", rule.activity.getString(R.string.cover_attribution, "Ann", rule.activity.getString(R.string.cover_attribution_brand)))
        val texts = listOf("Photo by ", "Ann", " on ", "Unsplash")
        val xs = texts.map { rule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(xs.sorted(), xs)
    }

    @Test fun a_tap_on_the_author_name_opens_the_profile_with_the_utm() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        tapPart("Ann")
        assertEquals(authorProfile, openedUrl())
        assertEquals(null, openedUrl())
    }

    @Test fun a_tap_on_unsplash_opens_the_unsplash_home_with_the_utm() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        tapPart("Unsplash")
        assertEquals(unsplashHome, openedUrl())
        assertEquals(null, openedUrl())
    }

    @Test fun an_empty_author_url_leaves_the_name_without_a_link_and_unsplash_with_one() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first.copy(authorUrl = "")))
        settle()
        rule.onNodeWithText("Ann", useUnmergedTree = true).assertHasNoClickAction()
        rule.onNodeWithText("Unsplash", useUnmergedTree = true).assertHasClickAction()
        tapPart("Ann")
        assertEquals(null, openedUrl())
        tapPart("Unsplash")
        assertEquals(unsplashHome, openedUrl())
    }

    @Test fun both_parts_are_links_for_talkback_with_a_role_and_a_label() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        for ((text, label) in listOf(
            "Ann" to rule.activity.getString(R.string.cover_attribution_author_action, "Ann"),
            "Unsplash" to rule.activity.getString(R.string.cover_attribution_unsplash_action),
        )) {
            val config = rule.onNodeWithText(text, useUnmergedTree = true).assertHasClickAction().fetchSemanticsNode().config
            assertEquals(androidx.compose.ui.semantics.Role.Button, config[androidx.compose.ui.semantics.SemanticsProperties.Role])
            assertEquals(label, config[androidx.compose.ui.semantics.SemanticsActions.OnClick].label)
        }
    }

    @Test fun a_long_author_name_is_cut_with_an_ellipsis_and_the_tail_on_unsplash_stays_whole() {
        val longName = "Alexandra Maximilianovna Featherstonehaugh-Cholmondeley the Third of Westminster"
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first.copy(authorName = longName)))
        settle()
        val name = rule.onNodeWithText(longName, useUnmergedTree = true)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        name.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue("the name is cut", layouts.single().isLineEllipsized(0))
        val brand = rule.onNodeWithText("Unsplash", useUnmergedTree = true)
        val brandLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        brand.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(brandLayouts)
        assertTrue("the brand is whole", brandLayouts.single().lineCount == 1 && !brandLayouts.single().isLineEllipsized(0) && brandLayouts.single().getLineEnd(0, true) == "Unsplash".length)
        rule.onNodeWithText(" on ", useUnmergedTree = true).assertExists()
        val pill = pillBounds()
        val brandBounds = brand.fetchSemanticsNode().boundsInRoot
        assertTrue("the brand is inside the pill: $brandBounds / $pill", brandBounds.right <= pill.right - px(8) + 1f && brandBounds.left >= pill.left)
        assertEquals((rule.activity.resources.displayMetrics.widthPixels - px(20)).toFloat(), pill.right, 2f)
    }

    @Test fun a_tap_6dp_above_the_name_and_above_unsplash_opens_their_own_link() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        tapPart("Ann", dyDp = 6 + 8)
        assertEquals(authorProfile, openedUrl())
        tapPart("Unsplash", dyDp = 6 + 8)
        assertEquals(unsplashHome, openedUrl())
    }

    @Test fun the_attribution_fades_in_when_the_cover_appears() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true))
        rule.runOnUiThread { state = state.copy(cover = light) }
        frames(4)
        frames(6)
        var pill = pillBounds()
        val mid = darkestRed(pill.left.toInt() + px(8), pill.top.toInt() + px(2), pill.right.toInt() - px(8), pill.bottom.toInt() - px(2))
        settle()
        pill = pillBounds()
        val end = darkestRed(pill.left.toInt() + px(8), pill.top.toInt() + px(2), pill.right.toInt() - px(8), pill.bottom.toInt() - px(2))
        val bg = Color.red(rule.activity.window.decorView.drawToBitmap().getPixel(px(4), px(700))) / 255f
        assertTrue("text is lighter mid-fade ($mid) than at the end ($end)", mid > end + 0.03f)
        assertTrue("text is already there mid-fade ($mid) against the page ($bg)", mid < bg - 0.02f)
    }

    @Test fun the_attribution_keeps_the_old_author_while_the_new_photo_is_still_loading() {
        val hanging = "pending://b"
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(rule.activity)
                .components {
                    add(
                        coil.intercept.Interceptor { chain ->
                            if (chain.request.data == hanging) kotlinx.coroutines.awaitCancellation() else chain.proceed(chain.request)
                        },
                    )
                }
                .build(),
        )
        show(
            NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first),
            imageModel = { if (it.photoId == "a") "file:///missing-a.jpg" else hanging },
        )
        settle()
        rule.runOnUiThread { state = state.copy(cover = second) }
        frames(20)
        rule.onNodeWithText("Ann", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText("Bob", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun the_attribution_names_the_new_author_once_the_new_photo_failed_to_load() {
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(rule.activity)
                .components { add(coil.intercept.Interceptor { chain -> coil.request.ErrorResult(null, chain.request, IllegalStateException("offline")) }) }
                .build(),
        )
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        rule.runOnUiThread { state = state.copy(cover = second) }
        settle()
        rule.onNodeWithText("Bob", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText("Ann", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun the_menu_keeps_its_items_while_it_closes_after_removing_the_cover() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), removeEffect = true)
        settle()
        rule.onNodeWithTag(UiTestTags.EditorOverflow).performClick()
        frames(3)
        rule.onNodeWithText(rule.activity.getString(R.string.editor_cover_remove)).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(null, state.cover)
        val add = rule.activity.getString(R.string.editor_cover_add)
        val remove = rule.activity.getString(R.string.editor_cover_remove)
        var closingFramesSeen = 0
        repeat(40) {
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeBy(4)
            rule.onAllNodesWithText(add).assertCountEquals(0)
            if (rule.onAllNodesWithText(remove).fetchSemanticsNodes().isNotEmpty()) closingFramesSeen++
        }
        assertTrue("the menu was still on screen while closing: $closingFramesSeen", closingFramesSeen > 0)
    }

    private fun topBarPixel(): Int =
        rule.activity.window.decorView.drawToBitmap().getPixel(px(200), px(20))

    private fun pagePixel(): Int =
        rule.activity.window.decorView.drawToBitmap().getPixel(px(4), px(700))

    private fun hex(pixel: Int) = String.format("#%06X", pixel and 0xFFFFFF)

    private fun sum(pixel: Int) = Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)

    private fun assertBlendsWithoutStep(from: Int, to: Int) {
        var previous = sum(from)
        var maxStep = 0
        var between = 0
        repeat(30) {
            frames(1)
            val now = sum(topBarPixel())
            maxStep = maxOf(maxStep, kotlin.math.abs(now - previous))
            if (now > minOf(sum(from), sum(to)) && now < maxOf(sum(from), sum(to))) between++
            previous = now
        }
        assertTrue("the bar colour stepped by $maxStep in one frame", maxStep <= 25)
        assertTrue("the bar never showed a colour between the two: $between", between >= 5)
    }

    private fun assertStrictlyBetween(value: Int, a: Int, b: Int, what: String) {
        val v = Color.red(value) + Color.green(value) + Color.blue(value)
        val x = Color.red(a) + Color.green(a) + Color.blue(a)
        val y = Color.red(b) + Color.green(b) + Color.blue(b)
        assertTrue("$what: $v is strictly between $x and $y", v > minOf(x, y) && v < maxOf(x, y))
    }

    @Test fun in_classic_the_top_bar_blends_from_surface_to_the_page_as_a_cover_appears() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true), classic = true, barSurface = BarSurface)
        settle()
        val surface = topBarPixel()
        val page = pagePixel()
        assertTrue("surface differs from the page", surface != page)
        rule.runOnUiThread { state = state.copy(cover = first.copy(color = hex(page))) }
        assertBlendsWithoutStep(surface, page)
    }

    @Test fun in_classic_the_top_bar_blends_back_to_surface_as_the_cover_goes() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true), classic = true, barSurface = BarSurface)
        settle()
        val surface = topBarPixel()
        val page = pagePixel()
        rule.runOnUiThread { state = state.copy(cover = first.copy(color = hex(page))) }
        settle()
        assertTrue("under the cover the bar is the page", Color.red(topBarPixel()) == Color.red(page))
        rule.runOnUiThread { state = state.copy(cover = null) }
        assertBlendsWithoutStep(page, surface)
    }

    @Test fun in_classic_a_note_opened_with_a_cover_has_a_transparent_top_bar_at_once() {
        val cover = first.copy(color = "#3366CC")
        show(
            NoteEditorState(content = long, isLoading = false, isOwner = true, cover = cover),
            classic = true,
            barSurface = BarSurface,
            initialFrames = 1,
        )
        val surfaceSum = Color.red(0xFFFFB3B3.toInt()) + Color.green(0xFFFFB3B3.toInt()) + Color.blue(0xFFFFB3B3.toInt())
        repeat(3) {
            val q = topBarPixel()
            val sum = Color.red(q) + Color.green(q) + Color.blue(q)
            assertTrue("the bar shows the surface instead of the cover: $sum", sum != surfaceSum)
            frames(1)
        }
    }

    private fun fractionAt(yPx: Int, fillRed: Float = 0x33 / 255f): Float {
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val bg = Color.red(bitmap.getPixel(px(4), px(700))) / 255f
        return (Color.red(bitmap.getPixel(px(4), yPx)) / 255f - bg) / (fillRed - bg)
    }

    private fun dissolveAt(t: Float): Float {
        val stops = listOf(0f to 1f, 0.5f to 1f, 0.65f to 0.85f, 0.8f to 0.45f, 0.92f to 0.12f, 1f to 0f)
        val i = stops.indexOfLast { it.first <= t }.coerceAtMost(stops.size - 2)
        val (t0, a0) = stops[i]
        val (t1, a1) = stops[i + 1]
        return (a0 + (a1 - a0) * ((t - t0) / (t1 - t0)).coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }

    private fun headerPhotoFraction(): Float = fractionAt(editorTop() - 4)

    private fun scrollToProgress(progress: Float): Int {
        val target = ((expectedInset() + px(8)) * progress).toInt()
        settleAndScroll(target)
        return editor().scrollY
    }

    private fun assertHeaderFraction(progress: Float, tolerance: Float) {
        val scrolled = scrollToProgress(progress)
        val trueProgress = (scrolled.toFloat() / (expectedInset() + px(8))).coerceIn(0f, 1f)
        val expected = dissolveAt((editorTop() - 4 + scrolled) / px(300).toFloat()) * (1f - trueProgress)
        assertEquals("the photo in the header strip at progress $trueProgress", expected, headerPhotoFraction(), tolerance)
    }

    @Test fun the_photo_in_the_header_strip_is_whole_at_the_top_of_the_note() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertEquals(1f, headerPhotoFraction(), 0.06f)
    }

    @Test fun the_photo_in_the_header_strip_is_a_quarter_gone_at_a_quarter_of_the_way() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertHeaderFraction(0.25f, 0.07f)
    }

    @Test fun the_photo_in_the_header_strip_is_half_gone_at_half_the_way() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertHeaderFraction(0.5f, 0.07f)
    }

    @Test fun the_photo_in_the_header_strip_is_gone_when_the_first_line_reaches_the_editor_top() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertHeaderFraction(1f, 0.04f)
        assertEquals(0f, headerPhotoFraction(), 0.04f)
    }

    @Test fun the_header_strip_stays_clear_while_the_text_goes_on_scrolling() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        settleAndScroll(expectedInset() + px(120))
        assertEquals(0f, headerPhotoFraction(), 0.03f)
    }

    @Test fun in_classic_the_top_bar_is_opaque_surface_once_the_header_is_filled() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), classic = true, barSurface = BarSurface)
        settle()
        settleAndScroll(expectedInset() + px(8) + px(20))
        val bar = topBarPixel()
        assertEquals(Color.red(0xFFFFB3B3.toInt()), Color.red(bar))
        assertEquals(Color.green(0xFFFFB3B3.toInt()), Color.green(bar))
        assertEquals(Color.blue(0xFFFFB3B3.toInt()), Color.blue(bar))
    }

    @Test fun the_first_line_stands_16dp_under_the_bottom_of_the_cover() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        val firstLineTop = editorTop() + editor().topInset + px(8)
        assertEquals((px(300) + px(16)).toFloat(), firstLineTop.toFloat(), 1f)
    }

    @Test fun the_attribution_pill_stands_8dp_above_the_bottom_of_the_cover_and_goes_with_the_scroll() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first))
        settle()
        assertEquals((px(300) - px(8)).toFloat(), pillBounds().bottom, 2f)
        val zone = rule.onNodeWithTag(CoverAttributionTag).fetchSemanticsNode().boundsInRoot
        assertEquals(px(48).toFloat(), zone.height, 1f)

        settleAndScroll(px(40))
        assertEquals((px(300) - px(8) - editor().scrollY).toFloat(), pillBounds().bottom, 2f)
    }

    private fun layerBounds() = rule.onNodeWithTag(CoverLayerTag).fetchSemanticsNode().boundsInRoot

    @Test fun without_the_gradient_the_cover_is_a_200dp_block_under_the_header() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), coverGradient = false)
        settle()
        val bounds = layerBounds()
        assertEquals(editorTop().toFloat(), bounds.top, 1f)
        assertEquals(px(200).toFloat(), bounds.height, 1f)
        assertEquals(0f, bounds.left, 1f)
        assertEquals(rule.activity.resources.displayMetrics.widthPixels.toFloat(), bounds.width, 1f)
        assertEquals(expectedBlockInset(), editor().topInset)
        assertEquals((editorTop() + px(200) + px(16)).toFloat(), (editorTop() + editor().topInset + px(8)).toFloat(), 1f)
    }

    @Test fun without_the_gradient_the_photo_is_not_dissolved_nor_shaded() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), coverGradient = false)
        settle()
        assertEquals(1f, fractionAt(editorTop() + px(2)), 0.04f)
        assertEquals(1f, fractionAt(editorTop() + px(190)), 0.04f)
        assertEquals(0f, fractionAt(editorTop() - 4), 0.04f)
    }

    @Test fun without_the_gradient_the_photo_is_cut_at_the_top_of_the_editor_while_it_scrolls() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), coverGradient = false)
        settle()
        settleAndScroll(px(60))
        assertEquals(0f, fractionAt(editorTop() - 4), 0.04f)
        assertEquals(0f, fractionAt(editorTop() - px(40)), 0.04f)
        assertEquals(1f, fractionAt(editorTop() + px(60)), 0.04f)
        assertEquals(1f, fractionAt(editorTop() + px(2)), 0.04f)
    }

    @Test fun without_the_gradient_the_attribution_stands_in_the_corner_of_the_photo() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), coverGradient = false)
        settle()
        val pill = pillBounds()
        assertEquals((editorTop() + px(200) - px(8)).toFloat(), pill.bottom, 2f)
        assertEquals((rule.activity.resources.displayMetrics.widthPixels - px(20)).toFloat(), pill.right, 2f)
    }

    @Test fun without_the_gradient_the_header_is_as_without_a_cover_in_classic() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), classic = true, barSurface = BarSurface, coverGradient = false)
        settle()
        val bar = topBarPixel()
        assertEquals(Color.red(0xFFFFB3B3.toInt()), Color.red(bar))
        assertEquals(Color.green(0xFFFFB3B3.toInt()), Color.green(bar))
        assertEquals(Color.blue(0xFFFFB3B3.toInt()), Color.blue(bar))
    }

    @Test fun without_the_gradient_the_date_line_of_classic_has_no_pill() {
        show(
            NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first, updatedAt = 1_700_000_000_000L),
            classic = true,
            barSurface = BarSurface,
            coverGradient = false,
        )
        settle()
        val date = rule.onNodeWithTag(UiTestTags.EditorDate).fetchSemanticsNode().boundsInRoot
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val inside = bitmap.getPixel((date.left + 3 * density()).toInt(), date.center.y.toInt())
        val page = bitmap.getPixel(px(4), px(700))
        assertEquals(Color.red(page), Color.red(inside))
        assertEquals(Color.green(page), Color.green(inside))
        assertEquals(Color.blue(page), Color.blue(inside))
    }

    @Test fun with_the_attribution_hidden_the_gradient_cover_has_no_credit_and_no_zone() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), attributionHidden = true)
        settle()
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(1)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag(CoverAttributionPillTag, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithText("Unsplash", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun with_the_attribution_hidden_the_block_cover_has_no_credit_and_no_zone() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), coverGradient = false, attributionHidden = true)
        settle()
        rule.onAllNodesWithTag(CoverLayerTag).assertCountEquals(1)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag(CoverAttributionPillTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun without_hiding_the_attribution_is_in_the_tree_at_the_first_frame_with_the_clock_stopped() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), initialFrames = 0)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun with_the_attribution_hidden_it_is_not_in_the_tree_at_the_first_frame_with_the_clock_stopped() {
        show(NoteEditorState(content = long, isLoading = false, isOwner = true, cover = first), attributionHidden = true, initialFrames = 0)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(0)
        frames(1)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(0)
        frames(10)
        rule.onAllNodesWithTag(CoverAttributionTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun a_note_opened_with_a_cover_and_no_gradient_is_a_block_from_the_first_frame_with_text() {
        show(NoteEditorState(isLoading = true, isOwner = true), coverGradient = false)
        rule.runOnUiThread { state = state.copy(isLoading = false, content = long, cover = light) }
        var textFrames = 0
        repeat(40) {
            frames(1)
            val e = editorOrNull()
            if (e != null) {
                val top = editorTop()
                assertEquals("no gradient fill in the header at the frame $it", 0f, fractionAt(top - 4, 0xDD / 255f), 0.04f)
                if (textAt(top + e.topInset + px(2), px(30))) {
                    textFrames++
                    assertEquals(expectedBlockInset(), e.topInset)
                    val bounds = layerBounds()
                    assertEquals(top.toFloat(), bounds.top, 1f)
                    assertEquals(px(200).toFloat(), bounds.height, 1f)
                }
            }
        }
        assertTrue("the text showed up", textFrames > 0)
    }
}
