package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.InviteUiState
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot baselines for [MembersSheet] (Phase 4, spec §6.3): owner-view (role menus + invite),
 * viewer-view (read-only roster), and the "user not found" invite feedback.
 *
 * Captures the [MembersSheetContent] directly rather than the wrapping ModalBottomSheet, which
 * doesn't lay out under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class MembersSheetScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val me = UserId("me")

    private fun members() = listOf(
        ShareMember(me, "You", "you@example.com", null, ShareRole.OWNER, 1L),
        ShareMember(UserId("bob"), "Bob Lee", "bob@example.com", null, ShareRole.EDITOR, 2L),
        ShareMember(UserId("ann"), "Ann Park", "ann@example.com", null, ShareRole.VIEWER, 3L),
    )

    private fun capture(
        name: String,
        darkTheme: Boolean,
        myRole: ShareRole,
        inviteState: InviteUiState = InviteUiState.Idle,
    ) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        MembersSheetContent(
                            members = members(),
                            myRole = myRole,
                            currentUserId = me,
                            inviteState = inviteState,
                            onChangeRole = { _, _ -> },
                            onRemoveMember = {},
                            onInvite = { _, _ -> },
                            onInviteInputChanged = {},
                        )
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/members/$name.png")
    }

    @Test fun ownerLight() = capture("members_owner_light", darkTheme = false, myRole = ShareRole.OWNER)

    @Test fun ownerDark() = capture("members_owner_dark", darkTheme = true, myRole = ShareRole.OWNER)

    @Test fun viewerLight() = capture("members_viewer_light", darkTheme = false, myRole = ShareRole.VIEWER)

    @Test fun viewerDark() = capture("members_viewer_dark", darkTheme = true, myRole = ShareRole.VIEWER)

    @Test
    fun notFoundLight() = capture(
        "members_not_found_light",
        darkTheme = false,
        myRole = ShareRole.OWNER,
        inviteState = InviteUiState.UserNotFound,
    )

    private fun contacts() = listOf(
        ShareContact(UserId("bob-contact"), "Bob Lee", "bob.park@example.com", null, 3L),
        ShareContact(UserId("ivan"), "Иван Петров", "ivan.petrov@example.com", null, 2L),
        ShareContact(UserId("ann-contact"), "Ann Park", "ann.park@example.com", null, 1L),
    )

    private fun captureCard(
        name: String,
        darkTheme: Boolean,
        classic: Boolean,
        candidates: List<ShareContact> = contacts(),
        palette: ThemePalette = ThemePalette.Default,
    ) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, palette = palette, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 220.dp)) {
                        MembersSheetContent(
                            members = members(),
                            myRole = ShareRole.OWNER,
                            currentUserId = me,
                            inviteState = InviteUiState.Idle,
                            onChangeRole = { _, _ -> },
                            onRemoveMember = {},
                            onInvite = { _, _ -> },
                            onInviteInputChanged = {},
                            inviteCandidates = candidates,
                        )
                    }
                }
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("p")
        composeRule.waitForIdle()
        captureScreenRoboImage("ui/members/$name.png")
    }

    @Test fun suggestionsTesseraLight() = captureCard("members_suggestions_light", darkTheme = false, classic = false)

    @Test fun suggestionsTesseraDark() = captureCard("members_suggestions_dark", darkTheme = true, classic = false)

    @Test fun suggestionsClassicLight() = captureCard("members_classic_suggestions_light", darkTheme = false, classic = true)

    @Test fun suggestionsClassicDark() = captureCard("members_classic_suggestions_dark", darkTheme = true, classic = true)

    @Test
    fun suggestionsSlatePaletteDark() = captureCard(
        "members_suggestions_slate_dark",
        darkTheme = true,
        classic = false,
        palette = ThemePalette.SLATE,
    )

    @Test
    fun suggestionWithoutName() = captureCard(
        "members_suggestions_no_name_light",
        darkTheme = false,
        classic = false,
        candidates = contacts() + ShareContact(UserId("anon"), "", "p.anonymous@example.com", null, 0L),
    )

    @Test
    fun suggestionWithoutNameClassic() = captureCard(
        "members_classic_suggestions_no_name_light",
        darkTheme = false,
        classic = true,
        candidates = contacts() + ShareContact(UserId("anon"), "", "p.anonymous@example.com", null, 0L),
    )

    private fun longContacts() = listOf(
        ShareContact(UserId("long"), "P" + "n".repeat(59), "p" + "e".repeat(45) + "@example.com", null, 1L),
    )

    @Test
    fun suggestionLongTextTessera() = captureCard(
        "members_suggestions_long_light",
        darkTheme = false,
        classic = false,
        candidates = longContacts(),
    )

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi", fontScale = 1.3f)
    fun suggestionLongTextTesseraFontScale() = captureCard(
        "members_suggestions_long_x13_light",
        darkTheme = false,
        classic = false,
        candidates = longContacts(),
    )

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi", fontScale = 1.3f)
    fun suggestionLongTextClassicFontScale() = captureCard(
        "members_classic_suggestions_long_x13_light",
        darkTheme = false,
        classic = true,
        candidates = longContacts(),
    )
}
