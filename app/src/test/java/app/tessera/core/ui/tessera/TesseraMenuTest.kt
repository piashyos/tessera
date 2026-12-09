package app.tessera.core.ui.tessera

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TesseraMenuTest {
  @get:Rule val composeRule = createComposeRule()

  private fun show(classic: Boolean = false, content: @Composable () -> Unit) {
    composeRule.setContent { TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) { content() } }
    composeRule.waitForIdle()
  }

  private fun textColor(text: String): Color {
    val results = mutableListOf<TextLayoutResult>()
    composeRule.onNodeWithText(text).fetchSemanticsNode().config
      .getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.single().layoutInput.style.color
  }

  @Test fun emptyGroupsAreNotDrawn() {
    show {
      TesseraMenu(
        expanded = true,
        onDismissRequest = {},
        groups = listOf(
          listOf(TesseraMenuItem("One", {})),
          emptyList(),
          listOf(TesseraMenuItem("Two", {})),
          emptyList(),
        ),
      )
    }
    composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
    composeRule.onNodeWithText("One").assertIsDisplayed()
    composeRule.onNodeWithText("Two").assertIsDisplayed()
  }

  @Test fun oneCardPerNonEmptyGroup() {
    show {
      TesseraMenu(
        expanded = true,
        onDismissRequest = {},
        groups = listOf(
          listOf(TesseraMenuItem("A", {}), TesseraMenuItem("B", {})),
          listOf(TesseraMenuItem("C", {})),
          listOf(TesseraMenuItem("D", {}), TesseraMenuItem("E", {}), TesseraMenuItem("F", {})),
        ),
      )
    }
    composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(3)
  }

  @OptIn(ExperimentalMaterial3ExpressiveApi::class)
  @Test fun groupsAreSeparatedByTheGroupSpacing() {
    show {
      TesseraMenu(
        expanded = true,
        onDismissRequest = {},
        groups = listOf(
          listOf(TesseraMenuItem("A", {})),
          listOf(TesseraMenuItem("B", {})),
          listOf(TesseraMenuItem("C", {})),
        ),
      )
    }
    val cards = composeRule.onAllNodesWithTag(TesseraMenuTags.Group).fetchSemanticsNodes().map { it.boundsInRoot }
    val gaps = cards.zipWithNext { above, below -> with(composeRule.density) { (below.top - above.bottom).toDp().value } }
    assertEquals(2, gaps.size)
    gaps.forEach { assertEquals(MenuDefaults.GroupSpacing.value, it, 0.5f) }
  }

  @Test fun collapsedMenuDrawsNothing() {
    show {
      TesseraMenu(expanded = false, onDismissRequest = {}, groups = listOf(listOf(TesseraMenuItem("One", {}))))
    }
    composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(0)
  }

  @Test fun clickDismissesBeforeRunningTheAction() {
    val calls = mutableListOf<String>()
    show {
      TesseraMenu(
        expanded = true,
        onDismissRequest = { calls += "dismiss" },
        groups = listOf(listOf(TesseraMenuItem("Go", { calls += "click" }))),
      )
    }
    composeRule.onNodeWithText("Go").performClick()
    assertEquals(listOf("dismiss", "click"), calls)
  }

  @Test fun destructiveItemUsesErrorColorInTessera() = assertDestructiveColors(classic = false)

  @Test fun destructiveItemUsesErrorColorInClassic() = assertDestructiveColors(classic = true)

  private fun assertDestructiveColors(classic: Boolean) {
    var error = Color.Unspecified
    var onSurface = Color.Unspecified
    show(classic) {
      error = MaterialTheme.colorScheme.error
      onSurface = MaterialTheme.colorScheme.onSurface
      TesseraMenu(
        expanded = true,
        onDismissRequest = {},
        groups = listOf(
          listOf(TesseraMenuItem("Keep", {}, icon = TesseraIcons.Pencil)),
          listOf(TesseraMenuItem("Delete", {}, icon = TesseraIcons.Trash, destructive = true)),
        ),
      )
    }
    assertEquals(error, textColor("Delete"))
    assertEquals(onSurface, textColor("Keep"))
  }

  @Test fun testTagReachesTheItemNode() {
    show {
      TesseraMenu(
        expanded = true,
        onDismissRequest = {},
        groups = listOf(listOf(TesseraMenuItem("Tagged", {}, testTag = "menu_item_tagged"))),
      )
    }
    composeRule.onNodeWithTag("menu_item_tagged").assertIsDisplayed()
  }
}
