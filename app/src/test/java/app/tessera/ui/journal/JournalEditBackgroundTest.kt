package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.tessera.ui.journal.components.JournalEntryCardTags

import app.tessera.ui.journal.components.JournalImeHideConfirmMillis
import app.tessera.ui.journal.components.JournalImeRetryMillis
import app.tessera.ui.journal.components.JournalImeSettleMillis
import app.tessera.ui.journal.components.JournalImeTapGuardMillis
import app.tessera.ui.journal.components.LocalJournalImeVisible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalEditBackgroundTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { MoveHost(rule) }
    private val line = jline(0, minutes(9, 0), "Утро")
    private val focused = mutableStateOf(true)
    private val imeVisible = mutableStateOf(false)
    private val registry = mutableStateOf(SaveableStateRegistry(null) { true })
    private val alive = mutableStateOf(true)
    private val editState = mutableStateOf<JournalEdit?>(null)
    private val frozenState = mutableStateOf(false)
    private var hides = 0
    private var done = 0
    private var shows = 0

    private val info = object : WindowInfo {
        override val isWindowFocused: Boolean get() = focused.value
    }
    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val keyboard = object : SoftwareKeyboardController {
        override fun show() {
            shows++
        }

        override fun hide() {
            hides++
        }
    }

    private fun start(inherited: Boolean = false) {
        imeVisible.value = inherited
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        editState.value = JournalEdit(line.id, JournalToday, line.minuteOfDay, line.body, false, 0L, line.body)
        host.show(listOf(line)) { timeline, body ->
            CompositionLocalProvider(
                LocalWindowInfo provides info,
                LocalLifecycleOwner provides owner,
                LocalSoftwareKeyboardController provides keyboard,
                LocalJournalImeVisible provides { imeVisible.value },
                LocalSaveableStateRegistry provides registry.value,
            ) {
                if (alive.value) JournalDayTimeline(
                    date = JournalToday,
                    today = JournalToday,
                    nowMinute = minutes(14, 7),
                    lines = host.lines,
                    bodyState = body,
                    timelineState = timeline,
                    frozen = frozenState.value,
                    editing = JournalEditing(edit = editState.value, onFinish = { done++ }),
                )
            }
        }
        host.settle()
        if (!inherited) {
            imeVisible.value = true
            frames(3)
        }
    }

    private fun frames(count: Int) = repeat(count) {
        host.sync()
        rule.mainClock.advanceTimeByFrame()
    }

    private fun pastTheHideConfirmation() {
        rule.mainClock.advanceTimeBy(JournalImeHideConfirmMillis + 100)
        frames(3)
    }

    @Test
    fun theSystemHidingTheKeyboardWhenTheWindowLosesFocusDoesNotEndTheEditAndTheKeyboardComesBack() {
        start()
        val shownBefore = shows
        focused.value = false
        frames(2)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        focused.value = true
        frames(3)
        imeVisible.value = true
        frames(3)
        assertEquals(0, done)
        assertTrue("keyboard requests $shows after $shownBefore", shows > shownBefore)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsFocused()
    }

    @Test
    fun theSystemHidingTheKeyboardWhenTheLifecycleLeavesResumedDoesNotEndTheEditAndTheKeyboardComesBack() {
        start()
        val shownBefore = shows
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        frames(2)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        frames(3)
        imeVisible.value = true
        frames(3)
        assertEquals(0, done)
        assertTrue("keyboard requests $shows after $shownBefore", shows > shownBefore)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsFocused()
    }

    @Test
    fun theUserHidingTheKeyboardInTheForegroundEndsTheEdit() {
        start()
        imeVisible.value = false
        frames(3)
        assertEquals(0, done)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    @Test
    fun aSystemHideOfAKeyboardTheRecreatedWindowInheritedDoesNotEndTheEdit() {
        start()
        val saved = registry.value.performSave()
        alive.value = false
        frames(2)
        registry.value = SaveableStateRegistry(saved) { true }
        alive.value = true
        host.settle()
        assertEquals("after restore", 0, done)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        imeVisible.value = true
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    @Test
    fun aKeyboardHideRightAfterTheWindowWasRecreatedAsksForTheKeyboardAgainInsteadOfEndingTheEdit() {
        start()
        val saved = registry.value.performSave()
        alive.value = false
        frames(2)
        registry.value = SaveableStateRegistry(saved) { true }
        alive.value = true
        host.settle()
        imeVisible.value = false
        frames(3)
        imeVisible.value = true
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        assertTrue("keyboard requests $shows after $requests", shows > requests)
    }

    @Test
    fun aKeyboardHideRightAfterTheReturnFromTheBackgroundAsksForTheKeyboardAgainInsteadOfEndingTheEdit() {
        start()
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        frames(2)
        imeVisible.value = false
        frames(2)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        frames(3)
        imeVisible.value = true
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        assertTrue("keyboard requests $shows after $requests", shows > requests)
    }

    @Test
    fun theUserHidingAKeyboardThatWasAlreadyVisibleWhenTheEditOpenedEndsTheEdit() {
        start(inherited = true)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    @Test
    fun theSystemHidingTheKeyboardOnReturnFromTheBackgroundDoesNotEndTheEdit() {
        start()
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        frames(2)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        frames(3)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
    }

    @Test
    fun aKeyboardHideFollowedByTheWindowLosingFocusWithinThePauseDoesNotEndTheEdit() {
        start()
        imeVisible.value = false
        frames(2)
        focused.value = false
        frames(2)
        pastTheHideConfirmation()
        assertEquals(0, done)
    }

    @Test
    fun aKeyboardThatComesBackWithinThePauseDoesNotEndTheEdit() {
        start()
        imeVisible.value = false
        frames(2)
        rule.mainClock.advanceTimeBy(JournalImeHideConfirmMillis / 2)
        imeVisible.value = true
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    private fun recreate() {
        val saved = registry.value.performSave()
        alive.value = false
        frames(2)
        registry.value = SaveableStateRegistry(saved) { true }
        alive.value = true
        host.settle()
        imeVisible.value = false
        frames(3)
        imeVisible.value = true
        frames(3)
    }

    private fun returnFromTheBackground() {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        frames(2)
        imeVisible.value = false
        frames(2)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        frames(3)
        imeVisible.value = true
        frames(3)
    }

    private fun openTheTimeDialog() {
        rule.onNodeWithContentDescription("Change time, 09:00").performClick()
        frames(12)
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog, useUnmergedTree = true).assertExists()
    }

    private fun pressBack() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        frames(3)
    }

    @Test
    fun theConfirmationPauseIsNotLongerThanOneAndAHalfSeconds() {
        assertTrue("pause $JournalImeHideConfirmMillis", JournalImeHideConfirmMillis in 1L..1_500L)
    }

    @Test
    fun aHideOfTheKeyboardEndsTheEditOnlyAfterThePauseAndOneFrameLater() {
        start()
        imeVisible.value = false
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeHideConfirmMillis - 100)
        frames(2)
        assertEquals(0, done)
        rule.mainClock.advanceTimeBy(200)
        frames(2)
        assertEquals(1, done)
    }

    @Test
    fun aSecondBackInThePauseEndsTheEditAtOnce() {
        start()
        imeVisible.value = false
        frames(3)
        pressBack()
        assertEquals(1, done)
    }

    @Test
    fun everyHideInsideTheWindowAfterTheRecreationAsksForTheKeyboardAgain() {
        start()
        recreate()
        val requests = shows
        imeVisible.value = false
        frames(3)
        assertEquals(requests + 1, shows)
        imeVisible.value = true
        frames(3)
        imeVisible.value = false
        frames(3)
        assertEquals(requests + 2, shows)
        pastTheHideConfirmation()
        assertEquals(0, done)
    }

    @Test
    fun aHideAfterTheWindowOfTheRecreationEndsTheEditAfterThePause() {
        start()
        recreate()
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
        assertEquals(requests, shows)
    }

    @Test
    fun aHideAfterTheWindowOfTheReturnFromTheBackgroundEndsTheEditAfterThePause() {
        start()
        returnFromTheBackground()
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
        assertEquals(requests, shows)
    }

    @Test
    fun theTimeDialogOpenedInTheWindowAfterTheRecreationKeepsTheKeyboardDown() {
        start()
        recreate()
        val requests = shows
        openTheTimeDialog()
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        assertEquals(requests, shows)
        assertEquals(0, done)
    }

    @Test
    fun theTimeDialogOpenedInTheWindowAfterTheReturnFromTheBackgroundKeepsTheKeyboardDown() {
        start()
        returnFromTheBackground()
        val requests = shows
        openTheTimeDialog()
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        assertEquals(requests, shows)
        assertEquals(0, done)
    }

    @Test
    fun afterTheTimeDialogAHideEndsTheEditAfterThePauseAndTheKeyboardIsNotAskedAgain() {
        start()
        openTheTimeDialog()
        imeVisible.value = false
        frames(3)
        rule.onNodeWithTag(JournalTimeDialogTags.Confirm, useUnmergedTree = true).performClick()
        frames(3)
        imeVisible.value = true
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        assertEquals(requests, shows)
        assertEquals(0, done)
        pastTheHideConfirmation()
        assertEquals(1, done)
        assertEquals(requests, shows)
    }

    @Test
    fun afterTheShadeALostFocusOnlyHideEndsTheEditAfterThePauseWithoutAskingForTheKeyboard() {
        start()
        focused.value = false
        frames(3)
        focused.value = true
        frames(3)
        imeVisible.value = false
        frames(2)
        imeVisible.value = true
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
        assertEquals(requests, shows)
    }

    @Test
    fun theKeyboardIsNotAskedForWhileTheWindowIsWithoutFocusInsideTheWindowAfterTheRecreation() {
        start()
        recreate()
        focused.value = false
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(requests, shows)
        assertEquals(0, done)
        assertFalse(focused.value)
    }

    @Test
    fun aKeyboardThatDoesNotComeUpInsideTheWindowAfterTheRecreationIsAskedForAgain() {
        start()
        val saved = registry.value.performSave()
        alive.value = false
        frames(2)
        registry.value = SaveableStateRegistry(saved) { true }
        imeVisible.value = false
        alive.value = true
        host.settle()
        val requests = shows
        rule.mainClock.advanceTimeBy(JournalImeRetryMillis + 100)
        frames(3)
        assertTrue("keyboard requests $shows after $requests", shows > requests)
        assertEquals(0, done)
    }

    @Test
    fun aKeyboardThatIsUpInsideTheWindowAfterTheRecreationIsNotAskedForAgain() {
        start()
        recreate()
        val requests = shows
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        assertEquals(requests, shows)
    }

    @Test
    fun endingTheEditWhileTheDayIsFrozenInsideTheWindowAfterTheRecreationDoesNotAskForTheKeyboard() {
        start()
        recreate()
        val requests = shows
        frozenState.value = true
        editState.value = null
        frames(3)
        imeVisible.value = false
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeRetryMillis + 100)
        frames(3)
        assertEquals(requests, shows)
    }

    @Test
    fun endingTheEditWhileTheDayIsFrozenInsideTheWindowAfterTheReturnFromTheBackgroundDoesNotAskForTheKeyboard() {
        start()
        returnFromTheBackground()
        val requests = shows
        frozenState.value = true
        editState.value = null
        frames(3)
        imeVisible.value = false
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeRetryMillis + 100)
        frames(3)
        assertEquals(requests, shows)
    }

    @Test
    fun aTimeDialogThatSurvivedTheBackgroundGivesNoWindowAfterOk() {
        start()
        openTheTimeDialog()
        focused.value = false
        imeVisible.value = false
        frames(3)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        frames(2)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        frames(3)
        confirmTheTimeDialogAndHideTheKeyboardAgain()
    }

    @Test
    fun aTimeDialogThatSurvivedTheRecreationGivesNoWindowAfterOk() {
        start()
        openTheTimeDialog()
        focused.value = false
        imeVisible.value = false
        frames(3)
        val saved = registry.value.performSave()
        alive.value = false
        frames(2)
        registry.value = SaveableStateRegistry(saved) { true }
        imeVisible.value = false
        alive.value = true
        frames(12)
        confirmTheTimeDialogAndHideTheKeyboardAgain()
    }

    private fun confirmTheTimeDialogAndHideTheKeyboardAgain() {
        rule.onNodeWithTag(JournalTimeDialogTags.Confirm, useUnmergedTree = true).performClick()
        focused.value = true
        frames(3)
        imeVisible.value = true
        frames(3)
        val requests = shows
        imeVisible.value = false
        frames(3)
        assertEquals(requests, shows)
        assertEquals(0, done)
        pastTheHideConfirmation()
        assertEquals(1, done)
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        assertEquals(requests, shows)
    }

    @Test
    fun openingTheTimeDialogHidesTheKeyboardAtOnceAndDoesNotAskForItUnderTheDialog() {
        start()
        val requests = shows
        val before = hides
        openTheTimeDialog()
        assertTrue("hides $hides after $before", hides > before)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        rule.mainClock.advanceTimeBy(JournalImeSettleMillis + 100)
        frames(3)
        assertEquals(requests, shows)
        assertEquals(0, done)
    }

    private fun tapTheField() {
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTouchInput { click() }
    }

    @Test
    fun aTapOnTheFieldWhileTheKeyboardIsLeavingKeepsTheEditGoing() {
        start()
        imeVisible.value = false
        frames(3)
        rule.mainClock.advanceTimeBy(200)
        tapTheField()
        frames(3)
        rule.mainClock.advanceTimeBy(1_200)
        imeVisible.value = true
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
    }

    @Test
    fun aTapOnTheFieldRightBeforeTheKeyboardIsSeenHiddenKeepsTheEditGoing() {
        start()
        tapTheField()
        frames(3)
        rule.mainClock.advanceTimeBy(100)
        imeVisible.value = false
        frames(3)
        rule.mainClock.advanceTimeBy(1_200)
        imeVisible.value = true
        frames(3)
        pastTheHideConfirmation()
        assertEquals(0, done)
    }

    @Test
    fun aTapOnTheFieldLongBeforeTheHideDoesNotKeepTheEdit() {
        start()
        tapTheField()
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeTapGuardMillis + 500)
        frames(3)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    private fun hideRightAfterATap() {
        tapTheField()
        frames(3)
        rule.mainClock.advanceTimeBy(300)
        imeVisible.value = false
        frames(3)
    }

    @Test
    fun aHideSeenRightAfterATapLeavesTheEditOpenWithoutTheKeyboardAndBackEndsIt() {
        start()
        hideRightAfterATap()
        val requests = shows
        rule.mainClock.advanceTimeBy(JournalImeTapGuardMillis + JournalImeHideConfirmMillis + 100)
        frames(3)
        assertEquals(0, done)
        assertEquals(requests, shows)
        pressBack()
        assertEquals(1, done)
    }

    @Test
    fun theTapGuardIsNotLongerThanOneAndAHalfSecondsAndATapBeyondItDoesNotKeepTheEdit() {
        assertTrue("guard $JournalImeTapGuardMillis", JournalImeTapGuardMillis <= 1_500L)
        start()
        tapTheField()
        frames(3)
        rule.mainClock.advanceTimeBy(1_600)
        frames(3)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    @Test
    fun aNewTapAfterAHideTheGuardSwallowedLetsTheNextHideEndTheEdit() {
        start()
        hideRightAfterATap()
        rule.mainClock.advanceTimeBy(JournalImeTapGuardMillis + JournalImeHideConfirmMillis + 100)
        frames(3)
        assertEquals(0, done)
        tapTheField()
        frames(3)
        imeVisible.value = true
        frames(3)
        rule.mainClock.advanceTimeBy(JournalImeTapGuardMillis + 100)
        frames(3)
        imeVisible.value = false
        frames(3)
        pastTheHideConfirmation()
        assertEquals(1, done)
    }

    @Test
    fun everyClickableNodeOfTheEditedCardCarriesItsOwnLabel() {
        start()
        val actions = hasAnyAncestor(hasTestTag(JournalEntryCardTags.Actions))
        val clickable = rule.onAllNodes(hasClickAction() and actions, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(2, clickable.size)
        clickable.forEach {
            assertTrue("clickable node ${it.id} has no label", it.config.contains(SemanticsProperties.ContentDescription))
        }
        rule.onNodeWithTag(JournalEntryCardTags.Delete, useUnmergedTree = true).assertHasClickAction().assertContentDescriptionEquals("Delete")
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).assertHasClickAction().assertContentDescriptionEquals("Done")
    }
}
