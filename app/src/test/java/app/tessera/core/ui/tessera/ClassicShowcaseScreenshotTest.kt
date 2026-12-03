package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.components.TesseraInputField
import app.tessera.core.ui.components.TesseraPopup
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.InviteUiState
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.HazeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicShowcaseScreenshotTest {
  @get:Rule val composeRule = createComposeRule()

  @Test fun topBar_light() = topBar(dark = false)
  @Test fun topBar_dark() = topBar(dark = true)
  @Test fun cards_light() = cards(dark = false)
  @Test fun cards_dark() = cards(dark = true)
  @Test fun popup_light() = popup(dark = false)
  @Test fun popup_dark() = popup(dark = true)
  @Test fun chips_light() = chips(dark = false)
  @Test fun chips_dark() = chips(dark = true)
  @Test fun drawer_light() = drawer(dark = false)
  @Test fun drawer_dark() = drawer(dark = true)

  @Test fun tiles_light() = tiles(dark = false)
  @Test fun tiles_dark() = tiles(dark = true)
  @Test fun cardsNarrow_light() = cardsNarrow(dark = false)
  @Test fun cardsNarrow_dark() = cardsNarrow(dark = true)
  @Test fun sheet_light() = sheet(dark = false)
  @Test fun sheet_dark() = sheet(dark = true)
  @Test fun dialog_light() = dialog(dark = false)
  @Test fun dialog_dark() = dialog(dark = true)
  @Test fun inputs_light() = inputs(dark = false)
  @Test fun inputs_dark() = inputs(dark = true)
  @Test fun members_light() = members(dark = false)
  @Test fun members_dark() = members(dark = true)
  @Test fun avatars_light() = avatars(dark = false)
  @Test fun avatars_dark() = avatars(dark = true)

  private fun capture(
    dark: Boolean,
    name: String,
    background: @Composable () -> androidx.compose.ui.graphics.Color = { MaterialTheme.colorScheme.background },
    content: @Composable () -> Unit,
  ) {
    composeRule.setContent {
      TesseraTheme(darkTheme = dark, dynamicColor = false, classic = true) {
        Surface(color = background(), modifier = Modifier.fillMaxSize()) { content() }
      }
    }
    composeRule.waitForIdle()
    composeRule.onRoot().captureRoboImage("ui/classic/${name}_${if (dark) "dark" else "light"}.png")
  }

  private fun topBar(dark: Boolean) = capture(dark, "topbar") {
    Column(verticalArrangement = Arrangement.spacedBy(TesseraSpacing.lg)) {
      TesseraTopBar(
        title = { Text("Notes") },
        navigationIcon = { TesseraTopBarIconButton(onClick = {}, contentDescription = "Back") { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
        actions = { TesseraTopBarIconButton(onClick = {}, contentDescription = "Search") { Icon(Icons.Rounded.Search, null) } },
      )
      TesseraTopBar(
        title = { Text("Notes") },
        centerTitle = true,
        navigationIcon = { TesseraTopBarIconButton(onClick = {}, contentDescription = "Back") { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
        actions = { TesseraTopBarIconButton(onClick = {}, contentDescription = "More") { Icon(Icons.Rounded.MoreVert, null) } },
      )
    }
  }

  private fun cards(dark: Boolean) = capture(dark, "cards") {
    val tagAppearances = mapOf("work" to TagStyle(AccentColor.Blue, null), "idea" to TagStyle(AccentColor.Orange, null))
    CompositionLocalProvider(LocalTagAppearances provides tagAppearances) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(TesseraSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
      ) {
        Card("Plain")
        Card("Pinned", isPinned = true)
        Card("Selected", selected = true)
        Card("Highlighted", highlighted = true)
        Card("Folder colour", tint = AccentColor.Green.cardTint())
        Card("With tags", tags = listOf("work", "idea", "reading", "plans", "extra"))
        Card("No preview", preview = "", tags = listOf("work"))
      }
    }
  }

  @Composable
  private fun Card(
    title: String,
    isPinned: Boolean = false,
    selected: Boolean = false,
    highlighted: Boolean = false,
    tint: androidx.compose.ui.graphics.Color? = null,
    tags: List<String> = emptyList(),
    preview: String = "A line of the note text that is long enough to be cut off at the end of the row",
    dateLabel: String = "Dec 1",
  ) = TesseraNoteCard(
    title = title,
    preview = preview,
    dateLabel = dateLabel,
    tags = tags,
    isPinned = isPinned,
    onClick = {},
    onLongClick = {},
    selected = selected,
    tint = tint,
    highlighted = highlighted,
  )

  private fun popup(dark: Boolean) = capture(dark, "popup") {
    Box(Modifier.fillMaxSize()) {
      Text("Screen behind", modifier = Modifier.padding(TesseraSpacing.lg))
      TesseraPopup(
        visible = true,
        onDismiss = {},
        hazeState = HazeState(),
        footer = { Button(onClick = {}) { Text("Done") } },
      ) {
        Text("Popup title", style = MaterialTheme.typography.titleLarge)
        Text("Popup body text")
      }
    }
  }

  private fun chips(dark: Boolean) = capture(dark, "chips") {
    val tagAppearances = mapOf("idea" to TagStyle(AccentColor.Blue, null))
    CompositionLocalProvider(LocalTagAppearances provides tagAppearances) {
      TesseraChipRow(
        chips = listOf(
          TesseraChip("all", "All", selected = true),
          TesseraChip("folder", "Folder", selected = false, leadingIcon = { Icon(Icons.Rounded.Folder, null) }),
          TesseraChip("work", "#work", selected = true),
          TesseraChip("idea", "#idea", selected = false),
          TesseraChip("plans", "#plans", selected = false),
        ),
        onChipClick = {},
        onChipLongClick = {},
      )
    }
  }

  private fun drawer(dark: Boolean) = capture(dark, "drawer") {
    TesseraDrawerShell(
      drawerState = rememberDrawerState(initialValue = DrawerValue.Open),
      header = { Text("Tessera") },
      content = {
        TesseraDrawerItem(label = "All notes", selected = true, onClick = {}, leadingIcon = { Icon(Icons.Rounded.Folder, null) })
        TesseraDrawerItem(label = "Work", selected = false, onClick = {}, leadingIcon = { Icon(Icons.Rounded.Folder, null) })
        TesseraDrawerItem(label = "Nested", selected = false, onClick = {}, indentLevel = 1, leadingIcon = { Icon(Icons.Rounded.Folder, null) })
      },
      footer = { TesseraDrawerItem(label = "Settings", selected = false, onClick = {}) },
    ) { Text("Screen") }
  }

  private val me = UserId("me")

  private fun shareMembers() = listOf(
    ShareMember(me, "You", "you@example.com", null, ShareRole.OWNER, 1L),
    ShareMember(UserId("bob"), "Bob Lee", "bob@example.com", null, ShareRole.EDITOR, 2L),
    ShareMember(UserId("ann"), "Ann Park", "ann@example.com", null, ShareRole.VIEWER, 3L),
    ShareMember(UserId("kim"), "Kim Roe", "kim@example.com", null, ShareRole.MANAGER, 4L),
  )

  private fun sheet(dark: Boolean) = capture(dark, "sheet") {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
      Column {
        TesseraSheetItem(label = "Pin", leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = {})
        TesseraSheetItem(label = "Move to folder", leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = {})
        TesseraSheetItem(label = "Delete", leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = {}, destructive = true)
      }
    }
  }

  private fun dialog(dark: Boolean) {
    composeRule.setContent {
      TesseraTheme(darkTheme = dark, dynamicColor = false, classic = true) {
        TesseraDialog(
          onDismissRequest = {},
          title = "Delete note?",
          text = "The note will be removed from all devices.",
          confirmLabel = "Delete",
          onConfirm = {},
          dismissLabel = "Cancel",
          destructive = true,
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNode(isDialog()).captureRoboImage("ui/classic/dialog_${if (dark) "dark" else "light"}.png")
  }

  private fun inputs(dark: Boolean) = capture(dark, "inputs") {
    Column(
      modifier = Modifier.fillMaxWidth().padding(TesseraSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(TesseraSpacing.lg),
    ) {
      TesseraInputField(value = "", onValueChange = {}, placeholder = "Folder name")
      TesseraInputField(value = "Groceries", onValueChange = {}, placeholder = "Folder name")
      TesseraInputField(
        value = "A longer text\nover two lines",
        onValueChange = {},
        placeholder = "Description",
        singleLine = false,
      )
      TesseraInputField(
        value = "Shared text over\nseveral lines",
        onValueChange = {},
        placeholder = "Note text",
        singleLine = false,
        minHeight = 120.dp,
      )
    }
  }

  private fun members(dark: Boolean) = capture(dark, "members") {
    Column(modifier = Modifier.fillMaxWidth()) {
      MembersSheetContent(
        members = shareMembers(),
        myRole = ShareRole.OWNER,
        currentUserId = me,
        inviteState = InviteUiState.Idle,
        onChangeRole = { _, _ -> },
        onRemoveMember = {},
        onInvite = { _, _ -> },
        onInviteInputChanged = {},
      )
    }
  }

  private fun avatars(dark: Boolean) = capture(dark, "avatars") {
    Column(
      modifier = Modifier.padding(TesseraSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(TesseraSpacing.lg),
    ) {
      MemberAvatarStack(members = shareMembers(), currentUserId = me)
      MemberAvatarStack(members = shareMembers(), currentUserId = null, maxVisible = 3)
    }
  }

  private fun tiles(dark: Boolean) = capture(dark, "tiles", background = { MaterialTheme.colorScheme.surfaceContainer }) {
    val tagAppearances = mapOf("work" to TagStyle(AccentColor.Blue, null), "idea" to TagStyle(AccentColor.Orange, null))
    CompositionLocalProvider(LocalTagAppearances provides tagAppearances) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(TesseraSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
      ) {
        Card("Plain")
        Card("Folder colour", tint = AccentColor.Green.cardTint())
        Card("With tag chips", tags = listOf("work", "idea", "reading"))
        Card("Selected", selected = true)
        Card("Open in the pane", highlighted = true)
      }
    }
  }

  private fun cardsNarrow(dark: Boolean) = capture(dark, "cards_narrow") {
    val tagAppearances = mapOf("work" to TagStyle(AccentColor.Blue, null), "idea" to TagStyle(AccentColor.Orange, null))
    CompositionLocalProvider(LocalTagAppearances provides tagAppearances) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(TesseraSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
      ) {
        Column(modifier = Modifier.width(160.dp), verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm)) {
          Card("Two tags", tags = listOf("work", "idea"))
          Card("Many tags", tags = listOf("work", "idea", "reading", "plans", "extra"))
          Card("Long tag", tags = listOf("work", "considerations"))
        }
        Column(modifier = Modifier.width(185.dp), verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm)) {
          Card("Material You redesign", isPinned = true, tags = listOf("android", "compose"), dateLabel = "1 Jan 1970")
        }
      }
    }
  }
}
