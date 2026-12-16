package app.tessera.ui.editor

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareRole
import app.tessera.ui.editor.components.TableOverlayHost
import app.tessera.ui.editor.engine.HighlightSelection
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class HighlightScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val body = "alpha beta gamma"

    private fun editor(): TesseraEditText {
        fun find(v: View): TesseraEditText? =
            if (v is TesseraEditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TesseraEditText")
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle() {
        rule.waitForIdle()
        idle(120)
        rule.waitForIdle()
    }

    private fun dispatchInsets(imeVisible: Boolean) = rule.runOnUiThread {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 72))
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, if (imeVisible) 800 else 0))
            .setVisible(WindowInsetsCompat.Type.ime(), imeVisible)
            .build()
        val content = rule.activity.findViewById<ViewGroup>(android.R.id.content)
        ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
    }

    private val screen = mutableStateOf(NoteEditorState())

    private fun show(classic: Boolean, md: String = body, state: NoteEditorState = NoteEditorState(content = md, isLoading = false)) {
        screen.value = state
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                NoteEditorScreen(
                    state = screen.value,
                    onContentChange = {},
                    onAddTag = {},
                    onRemoveTag = {},
                    onTogglePin = {},
                    onBack = {},
                    onDelete = {},
                )
            }
        }
        idle(100)
        dispatchInsets(imeVisible = true)
        settle()
    }

    private fun select(from: Int, to: Int = from) {
        rule.runOnUiThread {
            val e = editor()
            e.requestFocus()
            e.setSelection(from, to)
        }
        settle()
    }

    private fun selection() = editor().selectionStart to editor().selectionEnd

    private fun cards() = rule.onAllNodesWithTag(UiTestTags.PopupCard).fetchSemanticsNodes().size

    private fun tap(description: String) {
        rule.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        settle()
    }

    private fun spans() = editor().text!!.getSpans(0, editor().text!!.length, HighlightMarkSpan::class.java).toList()

    private fun openCard() = tap("Highlight")

    private fun write(block: () -> Unit) {
        rule.runOnUiThread { block() }
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        settle()
    }

    private fun hasText(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ranges(): List<Pair<Int, Int>> = spans().map { editor().text!!.getSpanStart(it) to editor().text!!.getSpanEnd(it) }.sortedBy { it.first }

    private fun opens(classic: Boolean) {
        show(classic)
        select(0, 5)
        assertEquals(0, cards())
        openCard()
        assertEquals(1, cards())
        assertEquals(0 to 5, selection())
    }

    @Test fun `the button opens the card and keeps the selection in tessera`() = opens(classic = false)

    @Test fun `the button opens the card and keeps the selection in classic`() = opens(classic = true)

    private fun picks(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        tap("Pink")
        assertEquals(listOf(0 to 5), ranges())
        assertEquals(HighlightColor.Pink, spans().single().color)
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
        assertTrue(editor().markdown(), editor().markdown().contains("<mark class=\"pink\">alpha</mark>"))
    }

    @Test fun `a color picked in the card marks the selection and closes it in tessera`() = picks(classic = false)

    @Test fun `a color picked in the card marks the selection and closes it in classic`() = picks(classic = true)

    private fun none(classic: Boolean) {
        show(classic, md = "<mark class=\"pink\">alpha</mark> beta")
        select(0, 5)
        openCard()
        rule.onNodeWithContentDescription("Pink").assertIsSelected()
        tap("None")
        assertTrue(spans().isEmpty())
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
    }

    @Test fun `none removes the marker in tessera`() = none(classic = false)

    @Test fun `none removes the marker in classic`() = none(classic = true)

    private fun backgroundTap(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        rule.onNodeWithTag(UiTestTags.PopupScrim).performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        settle()
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
        assertTrue(spans().isEmpty())
    }

    @Test fun `a tap on the background closes the card and keeps the selection in tessera`() = backgroundTap(classic = false)

    @Test fun `a tap on the background closes the card and keeps the selection in classic`() = backgroundTap(classic = true)

    private fun secondTap(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        assertEquals(1, cards())
        tap("Highlight")
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
    }

    @Test fun `a second tap on the button closes the card in tessera`() = secondTap(classic = false)

    @Test fun `a second tap on the button closes the card in classic`() = secondTap(classic = true)

    private fun otherButton(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        tap("Bold")
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
        assertTrue(editor().markdown(), editor().markdown().contains("**alpha**"))
    }

    @Test fun `another bar button closes the card and does its job in tessera`() = otherButton(classic = false)

    @Test fun `another bar button closes the card and does its job in classic`() = otherButton(classic = true)

    private fun keyboardGoes(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        dispatchInsets(imeVisible = false)
        settle()
        assertEquals(0, cards())
        dispatchInsets(imeVisible = true)
        settle()
        assertEquals(0, cards())
    }

    @Test fun `the card closes when the keyboard goes in tessera`() = keyboardGoes(classic = false)

    @Test fun `the card closes when the keyboard goes in classic`() = keyboardGoes(classic = true)

    private fun moreAfterCard(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        tap("More formats")
        assertEquals(1, cards())
        assertTrue(hasText("Paragraph style"))
        assertFalse(hasText("Highlight"))
        tap("Highlight")
        assertEquals(1, cards())
        assertTrue(hasText("Highlight"))
        assertFalse(hasText("Paragraph style"))
        tap("Highlight")
        assertEquals(0, cards())
    }

    @Test fun `the formats menu and the card never stand together in tessera`() = moreAfterCard(classic = false)

    @Test fun `the formats menu and the card never stand together in classic`() = moreAfterCard(classic = true)

    private fun followsSelection(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        select(6, 10)
        assertEquals(1, cards())
        tap("Pink")
        assertEquals(listOf(6 to 10), ranges())
    }

    @Test fun `the card follows the selection and colors the new one in tessera`() = followsSelection(classic = false)

    @Test fun `the card follows the selection and colors the new one in classic`() = followsSelection(classic = true)

    private fun markFollows(classic: Boolean) {
        show(classic, md = "<mark class=\"pink\">alpha</mark> beta")
        select(0, 5)
        openCard()
        rule.onNodeWithContentDescription("Pink").assertIsSelected()
        select(6, 10)
        rule.onNodeWithContentDescription("None").assertIsSelected()
    }

    @Test fun `the mark in the card follows the current selection in tessera`() = markFollows(classic = false)

    @Test fun `the mark in the card follows the current selection in classic`() = markFollows(classic = true)

    private fun typingWhileOpen(classic: Boolean) {
        show(classic, md = "alpha <mark class=\"blue\">beta</mark>")
        select(2)
        openCard()
        assertEquals(1, cards())
        val before = editor().text!!.length
        rule.runOnUiThread { editor().onCreateInputConnection(android.view.inputmethod.EditorInfo())!!.commitText("xy", 1) }
        settle()
        assertEquals(before + 2, editor().text!!.length)
        assertTrue(editor().text!!.toString().startsWith("alxypha"))
        assertEquals(1, cards())
        val beta = editor().text!!.toString().indexOf("beta")
        select(beta, beta + 4)
        assertEquals(1, cards())
        rule.onNodeWithContentDescription("Blue").assertIsSelected()
    }

    @Test fun `typing with the card open goes into the text and the mark follows the blue word in tessera`() = typingWhileOpen(classic = false)

    @Test fun `typing with the card open goes into the text and the mark follows the blue word in classic`() = typingWhileOpen(classic = true)

    private fun swipes(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        assertEquals(1, cards())
        rule.onNodeWithTag(UiTestTags.PopupCard).performTouchInput { swipeDown() }
        settle()
        idle(1500)
        rule.waitForIdle()
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
        assertTrue(spans().isEmpty())
    }

    @Test fun `a swipe down on the card closes it and keeps the selection in tessera`() = swipes(classic = false)

    @Test fun `a swipe down on the card closes it and keeps the selection in classic`() = swipes(classic = true)

    private val withTable = "top text\n| h0 | h1 |\n| --- | --- |\n| r1c0 | r1c1 |\nbottom"

    private fun tableHost(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { tableHost().viewTreeObserver.dispatchOnPreDraw() }
        idle(60)
        rule.waitForIdle()
    }

    private fun tableCellTakesTheCaret(classic: Boolean) {
        show(classic, md = withTable)
        drawn()
        select(0, 3)
        openCard()
        assertEquals(1, cards())
        rule.onNodeWithText("r1c0").performSemanticsAction(SemanticsActions.RequestFocus)
        drawn()
        assertEquals(0, cards())
        select(0, 3)
        drawn()
        assertEquals(0, cards())
    }

    @Test fun `the card closes when the caret goes into a table cell in tessera`() = tableCellTakesTheCaret(classic = false)

    @Test fun `the card closes when the caret goes into a table cell in classic`() = tableCellTakesTheCaret(classic = true)

    private fun imageSelected(classic: Boolean) {
        show(classic, md = "text\n![](tessera-img://x)\nmore")
        select(0, 4)
        openCard()
        assertEquals(1, cards())
        val at = editor().text!!.indexOf('\uFFFC')
        select(at, at + 1)
        assertEquals(0, cards())
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
        select(0, 4)
        assertEquals(0, cards())
    }

    @Test fun `the card closes and the button goes off when an image is selected in tessera`() = imageSelected(classic = false)

    @Test fun `the card closes and the button goes off when an image is selected in classic`() = imageSelected(classic = true)

    private fun caretInInlineCode(classic: Boolean) {
        show(classic, md = "a `code` b")
        select(0, 1)
        openCard()
        assertEquals(1, cards())
        select(editor().text!!.toString().indexOf("code") + 2)
        assertEquals(0, cards())
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
        select(0, 1)
        assertEquals(0, cards())
    }

    @Test fun `the card closes and the button goes off when the caret is inside inline code in tessera`() = caretInInlineCode(classic = false)

    @Test fun `the card closes and the button goes off when the caret is inside inline code in classic`() = caretInInlineCode(classic = true)

    private val withCode = "text\n```\ncode\n```"

    private fun codeCloses(classic: Boolean) {
        show(classic, md = withCode)
        select(0, 4)
        openCard()
        assertEquals(1, cards())
        select(editor().text!!.toString().indexOf("code") + 1)
        assertEquals(0, cards())
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
        select(0, 4)
        assertEquals(0, cards())
    }

    @Test fun `the card closes and the button goes off when the caret enters a code block in tessera`() = codeCloses(classic = false)

    @Test fun `the card closes and the button goes off when the caret enters a code block in classic`() = codeCloses(classic = true)

    private fun disabledInCode(classic: Boolean) {
        show(classic, md = withCode)
        select(editor().text!!.toString().indexOf("code") + 1)
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
        assertEquals(0, cards())
    }

    @Test fun `the button is off inside a code block in tessera`() = disabledInCode(classic = false)

    @Test fun `the button is off inside a code block in classic`() = disabledInCode(classic = true)

    private fun readOnly(classic: Boolean) {
        show(classic, state = NoteEditorState(content = body, isLoading = false, isShared = true, myRole = ShareRole.VIEWER))
        assertEquals(0, rule.onAllNodesWithTag(UiTestTags.EditorBottomBar).fetchSemanticsNodes().size)
        assertEquals(0, cards())
        assertFalse(rule.onAllNodesWithContentDescriptionCount("Highlight") > 0)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionsProvider.onAllNodesWithContentDescriptionCount(d: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(d)).fetchSemanticsNodes().size

    @Test fun `a viewer has no highlight button in tessera`() = readOnly(classic = false)

    @Test fun `a viewer has no highlight button in classic`() = readOnly(classic = true)

    private fun closesWhenTheNoteBecomesReadOnly(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        assertEquals(1, cards())
        write { screen.value = screen.value.copy(isShared = true, myRole = ShareRole.VIEWER) }
        assertEquals(0, cards())
        write { screen.value = screen.value.copy(isShared = false, myRole = null) }
        assertEquals(0, cards())
    }

    @Test fun `the card closes when the note becomes read only in tessera`() = closesWhenTheNoteBecomesReadOnly(classic = false)

    @Test fun `the card closes when the note becomes read only in classic`() = closesWhenTheNoteBecomesReadOnly(classic = true)

    private fun sameColorAgain(classic: Boolean) {
        show(classic, md = "<mark class=\"pink\">alpha</mark> beta")
        select(0, 5)
        val before = editor().markdown()
        openCard()
        tap("Pink")
        assertEquals(0, cards())
        assertEquals(0 to 5, selection())
        assertEquals(before, editor().markdown())
        assertFalse(editor().formatState().canUndo)
    }

    @Test fun `the same color again closes the card and changes nothing in tessera`() = sameColorAgain(classic = false)

    @Test fun `the same color again closes the card and changes nothing in classic`() = sameColorAgain(classic = true)

    private fun pickAtACaret(classic: Boolean) {
        show(classic)
        select(2)
        openCard()
        tap("Pink")
        assertEquals(0, cards())
        assertEquals(2 to 2, selection())
        assertEquals(HighlightSelection.Single(HighlightColor.Pink), editor().formatState().highlight)
    }

    @Test fun `a color picked at a caret closes the card and leaves the caret in tessera`() = pickAtACaret(classic = false)

    @Test fun `a color picked at a caret closes the card and leaves the caret in classic`() = pickAtACaret(classic = true)

    private fun linkClosesTheCard(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        assertEquals(1, cards())
        tap("Link")
        assertFalse(hasText("Highlight"))
    }

    @Test fun `the link button closes the card in tessera`() = linkClosesTheCard(classic = false)

    @Test fun `the link button closes the card in classic`() = linkClosesTheCard(classic = true)

    private fun immediate(classic: Boolean) {
        show(classic)
        select(0, 5)
        openCard()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Pink").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        assertEquals(listOf(0 to 5), ranges())
    }

    @Test fun `the color is in the text on the frame of the tap in tessera`() = immediate(classic = false)

    @Test fun `the color is in the text on the frame of the tap in classic`() = immediate(classic = true)

    private fun markOnOpen(classic: Boolean) {
        show(classic, md = "<mark class=\"orange\">alpha</mark> beta")
        select(0, 5)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Highlight").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(48)
        rule.onNodeWithContentDescription("Orange").assertIsSelected()
    }

    @Test fun `the current color is already marked on the first frames of the card in tessera`() = markOnOpen(classic = false)

    @Test fun `the current color is already marked on the first frames of the card in classic`() = markOnOpen(classic = true)
}
