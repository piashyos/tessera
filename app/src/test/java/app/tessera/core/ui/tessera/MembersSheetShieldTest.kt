package app.tessera.core.ui.tessera

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.InviteUiState
import org.junit.Assert.assertEquals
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
class MembersSheetShieldTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private companion object {
        const val GAP_112_MS = 7
        const val GAP_288_MS = 18
        const val GAP_400_MS = 25
    }

    private val me = UserId("me")
    private val candidates = listOf(
        contact("bob", "Bob Lee", "bob.lee@example.com", 50),
        contact("bella", "Bella Ray", "bella@example.com", 40),
        contact("boris", "Boris Orlov", "boris@example.com", 30),
        contact("bruno", "Bruno Diaz", "bruno@example.com", 20),
        contact("bianca", "Bianca Fox", "bianca@example.com", 10),
    )

    private var dismissed = 0
    private var invites = 0
    private var roleChanges = 0
    private var removals = 0
    private var menuGroupsSeen = 0

    private fun contact(uid: String, name: String, email: String, sharedAt: Long) =
        ShareContact(UserId(uid), name, email, null, sharedAt)

    private fun member(uid: String, name: String, role: ShareRole, joinedAt: Long) =
        ShareMember(UserId(uid), name, "$uid@example.com", null, role, joinedAt)

    private val owner get() = member("me", "Me", ShareRole.OWNER, 1L)
    private val carol get() = member("carol", "Carol Diaz", ShareRole.EDITOR, 2L)
    private val dan get() = member("dan", "Dan Roe", ShareRole.EDITOR, 3L)

    private fun show(members: List<ShareMember>) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                MembersSheet(
                    members = members,
                    myRole = ShareRole.OWNER,
                    currentUserId = me,
                    inviteState = InviteUiState.Idle,
                    onChangeRole = { _, _ -> roleChanges++ },
                    onRemoveMember = { removals++ },
                    onInvite = { _, _ -> invites++ },
                    onInviteInputChanged = {},
                    onDismiss = { dismissed++ },
                    inviteCandidates = candidates,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("b")
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun screenRect(node: SemanticsNode): Rect {
        val coordinates = node.layoutInfo.coordinates
        val origin = coordinates.positionOnScreen() - coordinates.positionInWindow()
        val bounds = node.boundsInWindow
        return Rect(bounds.left + origin.x, bounds.top + origin.y, bounds.right + origin.x, bounds.bottom + origin.y)
    }

    private fun nodes(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()

    private fun rectOf(tag: String): Rect = screenRect(nodes(tag).first())

    private fun rowRects(): Map<ShareContact, Rect> = candidates
        .mapNotNull { c -> nodes(MembersSheetTags.suggestionRow(c.uid.value)).firstOrNull()?.let { c to screenRect(it) } }
        .toMap()

    private val windowsTopToBottom = listOf(
        MembersSheetTags.SuggestionShield,
        MembersSheetTags.SuggestionCard,
        MembersSheetTags.memberBadge("carol"),
        MembersSheetTags.memberBadge("dan"),
        MembersSheetTags.InviteBadge,
        MembersSheetTags.InviteButton,
        MembersSheetTags.Root,
    )

    private fun tapAt(point: Offset) {
        val tag = windowsTopToBottom.firstOrNull { tag ->
            nodes(tag).any { screenRect(it).contains(point) }
        }
        if (tag == null) {
            val scrim = composeRule.onNodeWithContentDescription("Close sheet")
            val origin = screenRect(scrim.fetchSemanticsNode()).topLeft
            scrim.performTouchInput { down(point - origin); up() }
            return
        }
        val index = nodes(tag).indexOfFirst { screenRect(it).contains(point) }
        val origin = screenRect(nodes(tag)[index]).topLeft
        composeRule.onAllNodesWithTag(tag)[index].performTouchInput { down(point - origin); up() }
    }

    private fun assertFieldIs(email: String) {
        composeRule.onNode(hasSetTextAction()).assertTextEquals(email, includeEditableText = true)
    }

    private fun assertNoRoleMenu() {
        assertEquals("menu groups seen", 0, menuGroupsSeen)
        composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(0)
    }

    private fun assertNothingElseHappened(expectedDismissed: Int = 0) {
        assertEquals("dismissed", expectedDismissed, dismissed)
        assertEquals("invites", 0, invites)
        assertEquals("roleChanges", 0, roleChanges)
        assertEquals("removals", 0, removals)
    }

    private fun pickRowOverCarolBadge(): Pair<ShareContact, Offset> {
        val badge = rectOf(MembersSheetTags.memberBadge("carol"))
        val hit = rowRects().entries.firstNotNullOfOrNull { (contact, row) ->
            val common = row.intersect(badge)
            if (common.width > 0f && common.height > 0f) contact to common.center else null
        }
        assertTrue("no point lies inside both a suggestion row and Carol's badge: badge=$badge rows=${rowRects()}", hit != null)
        return hit!!
    }

    private fun pickTopRowAboveSheet(): Pair<ShareContact, Offset> {
        val sheetTop = rectOf(MembersSheetTags.Root).top
        val rows = rowRects()
        val (top, row) = rows.entries.minByOrNull { it.value.top }!!
        assertTrue("top row is not above the sheet top: row=$row sheetTop=$sheetTop", row.top + 4f < sheetTop)
        return top to Offset(row.center.x, (row.top + minOf(row.bottom, sheetTop)) / 2f)
    }

    private fun runFrames(count: Int) {
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            menuGroupsSeen = maxOf(menuGroupsSeen, nodes(TesseraMenuTags.Group).size)
        }
    }

    private fun doubleTap(point: Offset, gapFrames: Int) {
        tapAt(point)
        runFrames(gapFrames)
        tapAt(point)
        runFrames(40)
    }

    private fun roleMenuOfCarolOpen() {
        composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
    }

    @Test fun r23a_second_tap_100ms_after_row_pick_does_not_open_carol_menu() {
        show(listOf(owner, carol, dan))
        val (picked, point) = pickRowOverCarolBadge()
        doubleTap(point, GAP_112_MS)
        assertFieldIs(picked.email)
        assertNoRoleMenu()
        assertNothingElseHappened()
    }

    @Test fun r23a_second_tap_280ms_after_row_pick_does_not_open_carol_menu() {
        show(listOf(owner, carol, dan))
        val (picked, point) = pickRowOverCarolBadge()
        doubleTap(point, GAP_288_MS)
        assertFieldIs(picked.email)
        assertNoRoleMenu()
        assertNothingElseHappened()
    }

    @Test fun r23b_second_tap_100ms_after_top_row_pick_does_not_dismiss_sheet() {
        show(listOf(owner))
        val (picked, point) = pickTopRowAboveSheet()
        doubleTap(point, GAP_112_MS)
        assertFieldIs(picked.email)
        assertNothingElseHappened()
    }

    @Test fun r23b_second_tap_280ms_after_top_row_pick_does_not_dismiss_sheet() {
        show(listOf(owner))
        val (picked, point) = pickTopRowAboveSheet()
        doubleTap(point, GAP_288_MS)
        assertFieldIs(picked.email)
        assertNothingElseHappened()
    }

    @Test fun r23c_second_tap_400ms_after_row_pick_opens_carol_menu() {
        show(listOf(owner, carol, dan))
        val (picked, point) = pickRowOverCarolBadge()
        doubleTap(point, GAP_400_MS)
        assertFieldIs(picked.email)
        roleMenuOfCarolOpen()
        assertNothingElseHappened()
    }
}
