package app.tessera.core.ui.tessera

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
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
class MembersSheetSuggestionsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val me = UserId("me")
    private val bob = contact("bob", "Bob Lee", "bob.lee@example.com", 50)
    private val bella = contact("bella", "Bella Ray", "bella@example.com", 40)
    private val boris = contact("boris", "Boris Orlov", "boris@example.com", 30)
    private val bruno = contact("bruno", "Bruno Diaz", "bruno@example.com", 20)
    private val bianca = contact("bianca", "Bianca Fox", "bianca@example.com", 10)
    private val allB = listOf(bob, bella, boris, bruno, bianca)

    private var candidates by mutableStateOf(allB)
    private var inviteState by mutableStateOf<InviteUiState>(InviteUiState.Idle)
    private var inputChanges = 0
    private var invites = 0
    private val invitedWith = mutableListOf<String>()

    private fun contact(uid: String, name: String, email: String, sharedAt: Long) =
        ShareContact(UserId(uid), name, email, null, sharedAt)

    private fun show(
        role: ShareRole = ShareRole.OWNER,
        classic: Boolean = false,
        members: List<ShareMember> = listOf(
            ShareMember(me, "Me", "me@example.com", null, ShareRole.OWNER, 1L),
            ShareMember(UserId("carol"), "Carol Diaz", "carol@example.com", null, ShareRole.EDITOR, 2L),
        ),
    ) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 400.dp)) {
                        MembersSheetContent(
                            members = members,
                            myRole = role,
                            currentUserId = me,
                            inviteState = inviteState,
                            onChangeRole = { _, _ -> },
                            onRemoveMember = {},
                            onInvite = { email, _ ->
                                invites++
                                invitedWith += email
                            },
                            onInviteInputChanged = {
                                inputChanges++
                                inviteState = InviteUiState.Idle
                            },
                            inviteCandidates = candidates,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun field() = composeRule.onNode(hasSetTextAction())

    private fun type(text: String) {
        field().performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun assertCard(visible: Boolean) {
        composeRule.onAllNodesWithTag(MembersSheetTags.SuggestionCard).assertCountEquals(if (visible) 1 else 0)
    }

    private fun assertRow(contact: ShareContact, visible: Boolean) {
        composeRule.onAllNodesWithTag(MembersSheetTags.suggestionRow(contact.uid.value))
            .assertCountEquals(if (visible) 1 else 0)
    }

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun cardHeight(): Float? = composeRule.onAllNodesWithTag(MembersSheetTags.SuggestionCard)
        .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.height

    private fun rowHeight(contact: ShareContact): Float? =
        composeRule.onAllNodesWithTag(MembersSheetTags.suggestionRow(contact.uid.value))
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.height

    private fun framesOf(read: () -> Float?, frames: Int = 60): List<Float?> = buildList {
        repeat(frames) {
            composeRule.mainClock.advanceTimeByFrame()
            add(read())
        }
    }

    private val changingRows get() = listOf(bella, bruno, bianca)

    private fun rowFramesOf(rows: List<ShareContact>, frames: Int): Map<ShareContact, List<Float?>> {
        val result = rows.associateWith { mutableListOf<Float?>() }
        repeat(frames) {
            composeRule.mainClock.advanceTimeByFrame()
            rows.forEach { result.getValue(it).add(rowHeight(it)) }
        }
        return result
    }

    private fun selection(): TextRange = field().fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.TextSelectionRange)!!

    @Test fun emptyFieldShowsNoCard() {
        show()
        assertCard(false)
        field().performClick()
        composeRule.waitForIdle()
        assertCard(false)
    }

    @Test fun blankInputShowsNoCard() {
        show()
        type("   ")
        assertCard(false)
    }

    @Test fun inputWithoutMatchesShowsNoCard() {
        show()
        type("z")
        assertCard(false)
    }

    @Test fun noCandidatesShowNoCardAndFieldStillWorks() {
        candidates = emptyList()
        show()
        type("b")
        assertCard(false)
        field().assertTextEquals("b", includeEditableText = true)
    }

    @Test fun matchingInputShowsCard() {
        show()
        type("b")
        assertCard(true)
        allB.forEach { assertRow(it, true) }
    }

    @Test fun sheetMembersAreNotSuggested() {
        candidates = allB + contact("carol", "Carol Diaz", "carol@example.com", 99)
        show()
        type("ca")
        assertCard(false)
    }

    @Test fun cardClosedByBackStaysClosedUntilTextEdit() {
        show()
        type("b")
        assertCard(true)
        pressBack()
        assertCard(false)
        candidates = allB + contact("barb", "Barb Cole", "barb@example.com", 60)
        composeRule.waitForIdle()
        assertCard(false)
        field().performClick()
        field().performTextInputSelection(TextRange(0))
        composeRule.waitForIdle()
        assertCard(false)
        type("ba")
        assertCard(true)
    }

    @Test fun pickHidesCardAndTextEditBringsItBack() {
        show()
        type("b")
        composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob")).performClick()
        composeRule.waitForIdle()
        assertCard(false)
        type("bob.lee@example.co")
        assertCard(true)
        assertRow(bob, true)
    }

    @Test fun rowIsOneButtonWithNameAndEmailAtLeast48dp() {
        show()
        type("bob")
        val row = composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob"))
        row.assertHasClickAction()
        row.assertHeightIsAtLeast(48.dp)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
        val texts = row.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertEquals(listOf("Bob Lee", "bob.lee@example.com"), texts)
        assertTrue(row.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick) != null)
    }

    @Test fun classicRowIsOneButtonWithNameAndEmailAtLeast48dp() {
        show(classic = true)
        type("bob")
        val row = composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob"))
        row.assertHasClickAction()
        row.assertHeightIsAtLeast(48.dp)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
        val texts = row.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertEquals(listOf("Bob Lee", "bob.lee@example.com"), texts)
    }

    @Test fun contactWithoutNameIsOneLineRow() {
        candidates = listOf(contact("zed", "", "zed@example.com", 1))
        show()
        type("z")
        val texts = composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("zed"))
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertEquals(listOf("zed@example.com"), texts)
    }

    @Test fun pickReplacesTextCursorAtEndAndResetsInviteResult() {
        inviteState = InviteUiState.UserNotFound
        show()
        composeRule.onAllNodesWithTag(MembersSheetTags.InviteFeedback).assertCountEquals(1)
        type("b")
        assertEquals(InviteUiState.Idle, inviteState)
        composeRule.onAllNodesWithTag(MembersSheetTags.InviteFeedback).assertCountEquals(0)

        inviteState = InviteUiState.UserNotFound
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(MembersSheetTags.InviteFeedback).assertCountEquals(1)
        val before = inputChanges
        composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob")).performClick()
        composeRule.waitForIdle()
        assertTrue(inputChanges > before)
        composeRule.onAllNodesWithTag(MembersSheetTags.InviteFeedback).assertCountEquals(0)
        field().assertTextEquals("bob.lee@example.com", includeEditableText = true)
        assertEquals(TextRange("bob.lee@example.com".length), selection())
        assertEquals(0, invites)
        assertCard(false)
    }

    @Test fun cursorMoveWithoutTextChangeDoesNotCallInputChangedNorReopenCard() {
        show()
        type("b")
        val calls = inputChanges
        field().performTextInputSelection(TextRange(0))
        composeRule.waitForIdle()
        assertEquals(calls, inputChanges)
        assertCard(true)
        pressBack()
        assertCard(false)
        field().performTextInputSelection(TextRange(1))
        composeRule.waitForIdle()
        assertEquals(calls, inputChanges)
        assertCard(false)
    }

    private fun closeByTapOutside() {
        composeRule.onNodeWithTag(MembersSheetTags.memberBadge("carol")).performClick()
        composeRule.waitForIdle()
    }

    @Test fun tapOnMemberBadgeClosesCardAndOpensRoleMenu() {
        show()
        type("bob")
        assertCard(true)
        composeRule.onNodeWithTag(MembersSheetTags.memberBadge("carol")).performClick()
        composeRule.waitForIdle()
        assertCard(false)
        composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
    }

    @Test fun tapOnInviteBadgeClosesCardAndOpensRoleMenu() {
        show()
        type("bob")
        assertCard(true)
        composeRule.onNodeWithTag(MembersSheetTags.InviteBadge).performClick()
        composeRule.waitForIdle()
        assertCard(false)
        composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(1)
    }

    @Test fun tapOnInviteButtonClosesCardAndInvitesTypedText() {
        show()
        type("bob")
        assertCard(true)
        composeRule.onNodeWithTag(MembersSheetTags.InviteButton).performClick()
        composeRule.waitForIdle()
        assertCard(false)
        assertEquals(listOf("bob"), invitedWith)
    }

    @Test fun tapOnFieldKeepsCard() {
        show()
        type("bob")
        field().performClick()
        composeRule.waitForIdle()
        assertCard(true)
        assertRow(bob, true)
    }

    @Test fun cardClosedByTapOutsideStaysClosedUntilTextEdit() {
        show()
        type("b")
        assertCard(true)
        closeByTapOutside()
        assertCard(false)
        composeRule.onAllNodesWithTag(TesseraMenuTags.Group).assertCountEquals(2)
        candidates = allB + contact("barb", "Barb Cole", "barb@example.com", 60)
        composeRule.waitForIdle()
        assertCard(false)
        field().performClick()
        field().performTextInputSelection(TextRange(0))
        composeRule.waitForIdle()
        assertCard(false)
        type("ba")
        assertCard(true)
    }

    @Test fun tapOutsideWithoutCardDoesNotBlockLaterCandidates() {
        candidates = listOf(bob)
        show()
        type("be")
        closeByTapOutside()
        candidates = listOf(bob, contact("bea", "Bea Wu", "bea@example.com", 70))
        composeRule.waitForIdle()
        assertCard(true)
    }

    @Test fun leavingRowIsNotClickable() {
        show()
        type("b")
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("bo")
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertRow(bella, true)
        composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bella")).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        field().assertTextEquals("bo", includeEditableText = true)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        field().assertTextEquals("bo", includeEditableText = true)
    }

    @Test fun managerSeesFieldAndCard() {
        show(role = ShareRole.MANAGER)
        type("b")
        assertCard(true)
    }

    @Test fun editorHasNoFieldAndNoCard() {
        show(role = ShareRole.EDITOR)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertCard(false)
    }

    @Test fun viewerHasNoFieldAndNoCard() {
        show(role = ShareRole.VIEWER)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertCard(false)
    }

    @Test fun newCandidatesForTypedTextShowCardWithoutEdit() {
        candidates = listOf(bob)
        show()
        type("be")
        assertCard(false)
        candidates = listOf(bob, contact("bea", "Bea Wu", "bea@example.com", 70))
        composeRule.waitForIdle()
        assertCard(true)
        assertRow(contact("bea", "", "", 0), true)
    }

    @Test fun updatedCandidateNameShowsInRow() {
        candidates = listOf(bob)
        show()
        type("b")
        candidates = listOf(bob.copy(displayName = "Robert Lee", email = "bob.lee@example.com"))
        composeRule.waitForIdle()
        val texts = composeRule.onNodeWithTag(MembersSheetTags.suggestionRow("bob"))
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertTrue(texts.toString(), "Robert Lee" in texts)
    }

    @Test fun cardGrowsAndShrinksWhenItAppearsAndLeaves() {
        show()
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("b")
        val entering = framesOf(::cardHeight).filterNotNull()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val full = cardHeight()!!
        assertTrue("no intermediate frame on enter: $entering full=$full", entering.any { it > 0f && it < full - 1f })

        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("")
        val leaving = framesOf(::cardHeight).filterNotNull()
        assertTrue("no intermediate frame on exit: $leaving full=$full", leaving.any { it > 0f && it < full - 1f })
    }

    @Test fun rowsLeaveSmoothlyWhenInputNarrows() {
        show()
        type("b")
        val fullCard = cardHeight()!!
        val fullRows = changingRows.associateWith { rowHeight(it)!! }
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("bo")
        val rowFrames = rowFramesOf(changingRows, 30)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val twoRows = cardHeight()!!
        assertTrue(twoRows < fullCard)
        changingRows.forEach { row ->
            assertTrue(
                "leaving row ${row.uid.value} not seen between 0 and full: ${rowFrames.getValue(row)}",
                rowFrames.getValue(row).filterNotNull().any { it > 0f && it < fullRows.getValue(row) - 1f },
            )
        }
        assertRow(bella, false)
        assertRow(bob, true)
        assertRow(boris, true)
    }

    @Test fun rowsThatLeftComeBackSmoothly() {
        show()
        type("b")
        type("bo")
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("b")
        val frames = rowFramesOf(changingRows, 30)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        changingRows.forEach { row ->
            val fullRow = rowHeight(row)!!
            assertTrue(
                "returning row ${row.uid.value} not seen between 0 and full: ${frames.getValue(row)}",
                frames.getValue(row).filterNotNull().any { it > 0f && it < fullRow - 1f },
            )
        }
    }

    @Test fun cardHeightIsBetweenFiveAndTwoRowsWhileNarrowing() {
        show()
        type("b")
        val fullCard = cardHeight()!!
        type("bo")
        val twoRows = cardHeight()!!
        type("b")
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("bo")
        val frames = framesOf(::cardHeight, 30).filterNotNull()
        assertTrue("$frames between $twoRows and $fullCard", frames.any { it > twoRows + 1f && it < fullCard - 1f })
    }

    @Test fun rowsArriveSmoothlyWhenInputWidens() {
        show()
        type("bo")
        composeRule.mainClock.autoAdvance = false
        field().performTextReplacement("b")
        val frames = rowFramesOf(changingRows, 30)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        changingRows.forEach { row ->
            val fullRow = rowHeight(row)!!
            assertTrue(
                "arriving row ${row.uid.value} not seen between 0 and full: ${frames.getValue(row)}",
                frames.getValue(row).filterNotNull().any { it > 0f && it < fullRow - 1f },
            )
        }
    }
}
