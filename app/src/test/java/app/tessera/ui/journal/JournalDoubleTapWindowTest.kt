package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.center
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import app.tessera.ui.journal.components.JournalCreateButtonTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalDoubleTapWindowTest {
    private val noMotion = object : MotionDurationScale {
        override val scaleFactor: Float = 0f
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>(noMotion)

    private val host by lazy { JournalHost(rule) }

    private class Calls {
        var created = 0
        var freeTaps = 0
        var edits = 0
        val editing get() = JournalEditing(
            onCreate = { created++ },
            onFreeTap = { _, _ -> freeTaps++ },
            onStartEdit = { _, _ -> edits++ },
        )
        val total get() = created + freeTaps + edits
    }

    private fun secondTapAt(offsetFromFirstUp: Long): Calls {
        val calls = Calls()
        host.editing = calls.editing
        host.doubleTapTimeoutMillis = 300L
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays()))
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        val card = JournalScreenTags.card(dec(13))
        rule.onNodeWithTag(card, useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(50)
            up()
        }
        val down = host.layer.firstSourceDown
        val up = host.layer.firstSourceUp
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        val now = rule.mainClock.currentTime
        val target = up + offsetFromFirstUp
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).performTouchInput {
            advanceEventTime(target - now)
            click(center)
        }
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        assertEquals("up-down ${up - down}", 50L, up - down)
        return calls
    }

    @Test fun aTapAt200msAfterTheFirstReleaseIsAbsorbed() {
        assertEquals(0, secondTapAt(200).total)
    }

    @Test fun aTapAt250msAfterTheFirstReleaseIsAbsorbed() {
        assertEquals(0, secondTapAt(250).total)
    }

    @Test fun aTapJustPastTheDoubleTapTimeoutAfterTheFirstReleaseIsHandledAsUsual() {
        assertEquals(1, secondTapAt(350).created)
    }
}
