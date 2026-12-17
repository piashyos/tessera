package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.domain.model.JournalEntryId
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val J07 = listOf(
    jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(15, 30), "Кофе"),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalMoveScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { MoveHost(rule) }
    private val first = JournalEntryId("e0")

    private fun shot(name: String) {
        rule.onRoot().captureRoboImage("ui/journal/$name.png")
    }

    private fun lifted(dark: Boolean = false, classic: Boolean = false) {
        host.show(J07, dark = dark, classic = classic)
        host.press(first)
        host.framesUntil(100) { host.mover.active }
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(first, 165)
        host.frame(30)
    }

    private fun moveShot(name: String, dark: Boolean = false, classic: Boolean = false) {
        lifted(dark, classic)
        shot(name)
    }

    private fun expandAt(p: Float, name: String, dark: Boolean = false, classic: Boolean = false) {
        host.show(J07, dark = dark, classic = classic)
        host.press(first)
        host.framesUntil(100) { host.mover.active }
        host.framesUntil { host.timeline.expanded >= p }
        host.jumpTo(p)
        shot(name)
    }

    private fun collapseAt(p: Float, name: String, dark: Boolean = false, classic: Boolean = false) {
        lifted(dark, classic)
        host.release()
        when {
            p >= 1f -> {
                host.frame()
                host.jumpTo(1f)
            }
            p > 0f -> {
                host.framesUntil { host.timeline.expanded <= p }
                host.jumpTo(p)
            }
            else -> {
                host.framesUntil { !host.mover.active }
                host.frame(10)
            }
        }
        shot(name)
    }

    @Test fun moveLight() = moveShot("journal_move_light", false, false)

    @Test fun moveDark() = moveShot("journal_move_dark", true, false)

    @Test fun moveClassic() = moveShot("journal_move_classic", false, true)

    @Test fun moveClassicDark() = moveShot("journal_move_classic_dark", true, true)

    @Test fun expand1Light() = expandAt(0.1f, "journal_expand_1_light", false, false)

    @Test fun expand1Dark() = expandAt(0.1f, "journal_expand_1_dark", true, false)

    @Test fun expand1Classic() = expandAt(0.1f, "journal_expand_1_classic", false, true)

    @Test fun expand2Light() = expandAt(0.5f, "journal_expand_2_light", false, false)

    @Test fun expand2Dark() = expandAt(0.5f, "journal_expand_2_dark", true, false)

    @Test fun expand2Classic() = expandAt(0.5f, "journal_expand_2_classic", false, true)

    @Test fun expand3Light() = expandAt(1f, "journal_expand_3_light", false, false)

    @Test fun expand3Dark() = expandAt(1f, "journal_expand_3_dark", true, false)

    @Test fun expand3Classic() = expandAt(1f, "journal_expand_3_classic", false, true)

    @Test fun collapse1Light() = collapseAt(1f, "journal_collapse_1_light", false, false)

    @Test fun collapse1Dark() = collapseAt(1f, "journal_collapse_1_dark", true, false)

    @Test fun collapse1Classic() = collapseAt(1f, "journal_collapse_1_classic", false, true)

    @Test fun collapse2Light() = collapseAt(0.5f, "journal_collapse_2_light", false, false)

    @Test fun collapse2Dark() = collapseAt(0.5f, "journal_collapse_2_dark", true, false)

    @Test fun collapse2Classic() = collapseAt(0.5f, "journal_collapse_2_classic", false, true)

    @Test fun collapse3Light() = collapseAt(0f, "journal_collapse_3_light", false, false)

    @Test fun collapse3Dark() = collapseAt(0f, "journal_collapse_3_dark", true, false)

    @Test fun collapse3Classic() = collapseAt(0f, "journal_collapse_3_classic", false, true)
}
