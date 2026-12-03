package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicNoteCardTest {
  @get:Rule val rule = createComposeRule()

  private fun card(
    highlighted: Boolean = false,
    selected: Boolean = false,
    selectionActive: Boolean = false,
    width: Int? = null,
    tags: List<String> = emptyList(),
    dateLabel: String = "Dec 1",
    isPinned: Boolean = false,
  ) {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
        TesseraNoteCard(
          title = "Title",
          preview = "Preview",
          dateLabel = dateLabel,
          tags = tags,
          isPinned = isPinned,
          onClick = {},
          onLongClick = {},
          selected = selected,
          highlighted = highlighted,
          selectionActive = selectionActive,
          modifier = if (width != null) Modifier.width(width.dp) else Modifier,
        )
      }
    }
  }

  @Test fun selectionIsAnnounced() {
    card(selected = true)
    rule.onNodeWithTag(TesseraNoteCardTags.Root).assertIsSelected()
  }

  @Test fun outsideSelectionTheCardHasNoSelectedProperty() {
    card()
    rule.onNodeWithTag(TesseraNoteCardTags.Root).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
  }

  @Test fun duringSelectionAnUnselectedCardReportsNotSelected() {
    card(selectionActive = true)
    rule.onNodeWithTag(TesseraNoteCardTags.Root).assertIsNotSelected()
  }

  private fun assertSelectionKeepsTheHeight(preview: String, tags: List<String>) {
    var selected by mutableStateOf(false)
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
        TesseraNoteCard(
          title = "Title",
          preview = preview,
          dateLabel = "Dec 1",
          tags = tags,
          isPinned = false,
          onClick = {},
          onLongClick = {},
          selected = selected,
          selectionActive = true,
          modifier = Modifier.width(360.dp),
        )
      }
    }
    val plain = rule.onNodeWithTag(TesseraNoteCardTags.Root).fetchSemanticsNode().boundsInRoot.height
    selected = true
    rule.waitForIdle()
    val chosen = rule.onNodeWithTag(TesseraNoteCardTags.Root).fetchSemanticsNode().boundsInRoot.height
    assertEquals(plain, chosen, 0.5f)
    val icon = rule.onNodeWithTag(TesseraNoteCardTags.SelectedCheck, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val date = rule.onNodeWithText("Dec 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("the check overlaps the date: $icon vs $date", icon.right <= date.left)
  }

  @Test fun selectionKeepsTheHeightOfATitleOnlyCard() = assertSelectionKeepsTheHeight(preview = "", tags = emptyList())

  @Test fun selectionKeepsTheHeightOfACardWithAPreview() = assertSelectionKeepsTheHeight(preview = "Preview", tags = emptyList())

  @Test fun selectionKeepsTheHeightOfACardWithTags() = assertSelectionKeepsTheHeight(preview = "Preview", tags = listOf("work", "home"))

  @Test fun aHighlightedCardOutsideSelectionHasNoSelectedProperty() {
    card(highlighted = true)
    rule.onNodeWithTag(TesseraNoteCardTags.Root).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
  }

  @Test fun narrowCardShowsOnlyTagsThatFitAndCountsTheRest() {
    card(width = 160, tags = listOf("work", "personal", "longtagname"))
    val cardRight = rule.onNodeWithTag(TesseraNoteCardTags.Root).getBoundsInRoot().right
    val shown = listOf("#work", "#personal", "#longtagname").flatMap { tag ->
      rule.onAllNodesWithText(tag, useUnmergedTree = true).fetchSemanticsNodes().map { node ->
        node.boundsInRoot.right
      }
    }
    val density = rule.density.density
    shown.forEach { right -> assertTrue("tag sticks out: $right > ${cardRight.value * density}", right <= cardRight.value * density) }
    val counters = rule.onAllNodesWithText("+", substring = true, useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    assertTrue("hidden tags are not counted", counters.isNotEmpty())
  }

  private fun tagBounds(vararg tags: String) = tags.flatMap { tag ->
    rule.onAllNodesWithText(tag, useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.map { it.boundsInRoot }
  }

  @Test fun tilesWithALongDateShowTheTagsOnTheFullCardWidth() {
    card(width = 185, tags = listOf("android", "compose"), dateLabel = "1 Jan 1970", isPinned = true)
    val cardRight = rule.onNodeWithTag(TesseraNoteCardTags.Root).fetchSemanticsNode().boundsInRoot.right
    val shown = tagBounds("#android", "#compose")
    assertTrue("expected both tags, got ${shown.size}", shown.size == 2)
    shown.forEach { assertTrue("tag sticks out", it.right <= cardRight) }
  }

  @Test fun tagsThatDoNotFitGiveWayToTheCounterButTheFirstOneStays() {
    card(width = 125, tags = listOf("android", "compose"), dateLabel = "1 Jan 1970", isPinned = true)
    val shown = tagBounds("#android", "#compose")
    val counters = rule.onAllNodesWithText("+", substring = true, useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    assertTrue("shown ${shown.size}, counters ${counters.size}", shown.size == 1 && counters.size == 1)
  }

  @Test fun aTagWiderThanTheCardIsShortenedNotDropped() {
    card(width = 90, tags = listOf("averyveryverylongtagname", "other"))
    val cardRight = rule.onNodeWithTag(TesseraNoteCardTags.Root).fetchSemanticsNode().boundsInRoot.right
    val shown = tagBounds("#averyveryverylongtagname")
    assertTrue("the first tag is not shown", shown.isNotEmpty())
    shown.forEach { assertTrue("tag sticks out: ${it.right} > $cardRight", it.right <= cardRight) }
  }
}
