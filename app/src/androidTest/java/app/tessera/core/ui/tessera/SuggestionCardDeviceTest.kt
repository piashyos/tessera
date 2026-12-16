package app.tessera.core.ui.tessera

import android.graphics.Rect
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.R
import app.tessera.core.preferences.ThemePalette
import app.tessera.domain.model.ShareContact
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.notes.UiNode
import app.tessera.ui.notes.near
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.rules.Timeout

abstract class SuggestionCardDeviceTest {
    @get:Rule(order = 0)
    val timeout: Timeout = Timeout.builder().withTimeout(8, TimeUnit.MINUTES).withLookingForStuckThread(true).build()

    @get:Rule(order = 1)
    val testName = TestName()

    internal val f = SuggestionFixture
    internal lateinit var d: AppearanceDevice
    private var scenario: ActivityScenario<ComponentActivity>? = null
    private var fontScaleBefore: String? = null

    protected val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    protected fun s(res: Int): String = ctx.getString(res)

    protected val name: String get() = "${javaClass.simpleName}.${testName.methodName}"

    @Before
    fun setUpSuggestionDevice() {
        d = AppearanceDevice()
        d.shell("mkdir -p $SuggestShotDir")
        assertEquals(
            "adb shell settings put secure show_ime_with_hard_keyboard 1 first: with the AVD's hardware keyboard Gboard stays hidden",
            "1",
            d.shell("settings get secure show_ime_with_hard_keyboard").trim(),
        )
        d.shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
    }

    @After
    fun tearDownSuggestionDevice() {
        liveSamplers.toList().forEach { sampler -> runCatching { sampler.stop() } }
        runCatching { d.shell("pkill -INT screenrecord") }
        runCatching {
            d.ui { f.close() }
            d.settle(600)
        }
        scenario?.let { s -> runCatching { s.close() }.onFailure { suggestFact(name, "scenario close: $it") } }
        scenario = null
        fontScaleBefore?.let { d.shell("settings put system font_scale $it") }
        fontScaleBefore = null
    }

    internal fun openSheet(classic: Boolean = false, oneMember: Boolean = false, dark: Boolean = false, palette: ThemePalette = ThemePalette.WARM) {
        d.ui { f.open(classic, oneMember, dark, palette) }
        if (scenario == null) {
            scenario = ActivityScenario.launch(ComponentActivity::class.java).also { s ->
                s.onActivity { a ->
                    a.enableEdgeToEdge()
                    a.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                    a.setContent { SuggestionFixtureScreen() }
                }
            }
        }
        d.await("$name: the members sheet", 20_000) { d.fieldNode() }
        var last: Rect? = null
        var stable = 0
        val until = SystemClock.uptimeMillis() + 8_000
        while (stable < 3 && SystemClock.uptimeMillis() < until) {
            val b = d.fieldNode()?.bounds
            if (b != null && b == last) stable++ else stable = 0
            last = b
            Thread.sleep(120)
        }
        suggestFact(name, "sheet open: classic=$classic oneMember=$oneMember field=$last")
    }

    private var restSheetTop: Int? = null

    internal fun focusField(): InviteLayout = d.focusInviteField(name).also {
        d.settle(300)
        restSheetTop = sheetTopByPixels().takeIf { it > 0 }
        suggestFact(name, "sheet top at rest by pixels $restSheetTop, sheet tag ${d.boundsOf(SuggestionFixture.SheetTag)}")
    }

    internal fun sheetOpen(): Boolean = d.ui { f.sheetOpen } && d.boundsOf(SuggestionFixture.SheetTag) != null

    internal fun sheetTop(): Int = restSheetTop ?: sheetTopByPixels()

    internal fun sheetTopByPixels(): Int {
        val shot = d.screenshot()
        val x = shot.width / 2
        val colour = Color(f.sheetColor)
        return (0 until shot.height - 4).firstOrNull { y -> (0..3).all { near(shot.getPixel(x, y + it), colour, 4) } } ?: -1
    }

    internal fun titleNode(): UiNode = d.await("$name: the sheet title") { d.texts(s(R.string.members_title)).firstOrNull() }

    internal fun labelNode(): UiNode = d.await("$name: «Invite by email»") { d.texts(s(R.string.members_invite_label)).firstOrNull() }

    internal fun inviteBadgeText(): String =
        d.nodes().filter { MembersSheetTags.InviteBadge in it.tags && it.text.isNotEmpty() }.joinToString("") { it.text }

    internal fun badge(uid: String): Rect = d.boundsOf(MembersSheetTags.memberBadge(uid)) ?: error("no role badge of $uid")

    internal fun openMenuOwner(): String? {
        val groups = d.byTag(TesseraMenuTags.Group).map { it.bounds }
        if (groups.isEmpty()) return null
        val top = groups.minOf { it.top }
        val bottom = groups.maxOf { it.bottom }
        val anchors = listOfNotNull(
            d.boundsOf(MembersSheetTags.InviteBadge)?.let { "invite" to it },
            d.boundsOf(MembersSheetTags.memberBadge(f.carol.uid.value))?.let { "carol" to it },
            d.boundsOf(MembersSheetTags.memberBadge(f.dan.uid.value))?.let { "dan" to it },
        )
        return anchors.minByOrNull { (_, b) -> min(abs(top - b.bottom), abs(bottom - b.top)) }?.first
    }

    internal fun awaitMenuOwner(what: String, ms: Long = 8_000): String? {
        val until = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < until) {
            openMenuOwner()?.let {
                d.settle(500)
                return openMenuOwner()
            }
            Thread.sleep(100)
        }
        suggestFact(name, "$what: no role menu within $ms ms")
        return null
    }

    internal fun rowRect(c: ShareContact): Rect =
        d.suggestionRows().firstOrNull { it.first == c.uid.value }?.second ?: error("no suggestion row of ${c.uid.value}: ${d.suggestionRows()}")

    internal fun state(): String =
        "field='${d.fieldText()}' sel=${d.fieldSelection()} card=${d.cardFrame()} rows=${d.suggestionRows().map { it.first }} " +
            "imeTop=${d.imeTop()} menu=${openMenuOwner()} ${f.counters()}"

    internal fun awaitCardStill(what: String): Rect = d.awaitCardStill("$name: $what") { state() }

    internal fun awaitCardGone(what: String) = d.awaitCardGone("$name: $what") { state() }

    internal fun assertNoCardFor(what: String, ms: Long) {
        val sampler = CardSampler(d).start()
        Thread.sleep(ms)
        val frames = sampler.stop()
        val shown = frames.filter { it.card != null }
        suggestFact(name, "$what: no card for $ms ms: ${frames.gapsSummary()} shown=${shown.take(3)}")
        assertTrue("$what: a card showed up: ${shown.take(3)} | ${state()}", shown.isEmpty())
    }

    internal fun assertCardStaysFor(what: String, ms: Long, during: () -> Unit = {}): List<CardFrame> {
        val sampler = CardSampler(d).start()
        val started = SystemClock.uptimeMillis()
        during()
        val left = started + ms - SystemClock.uptimeMillis()
        if (left > 0) Thread.sleep(left)
        val frames = sampler.stop()
        val bad = frames.filter { it.card == null || it.scaleX < 0.98f || it.scaleY < 0.98f }
        suggestFact(name, "$what: card stays: ${frames.gapsSummary()} bad=${bad.take(5)}")
        assertTrue("$what: the card left or rescaled on ${bad.size} of ${frames.size} frames: ${bad.take(5)} | ${state()}", bad.isEmpty())
        assertTrue("$what: the frame sampler recorded nothing", frames.isNotEmpty())
        return frames
    }

    internal fun assertCountersUntouched(what: String) {
        assertTrue(
            "$what: invite / role change / removal / sheet dismissal must not fire: ${f.counters()}",
            f.invites.isEmpty() && f.roleChanges.isEmpty() && f.removals.isEmpty() && f.sheetDismissals.get() == 0,
        )
    }

    internal fun assertGeometry(what: String, card: Rect, before: InviteLayout?) {
        val now = d.inviteLayout()
        val label = labelNode().bounds
        val status = d.statusBarBottom()
        val width = d.screenWidth()
        val problems = buildList {
            if (card.bottom > now.field.top + EdgeTolerancePx) add("card bottom ${card.bottom} below the field top ${now.field.top}")
            if (card.bottom <= label.top) add("card bottom ${card.bottom} not below the label top ${label.top}")
            if (abs(card.left - now.field.left) > EdgeTolerancePx) add("left ${card.left} vs the input row ${now.field.left}")
            if (abs(card.right - now.badge.right) > EdgeTolerancePx) add("right ${card.right} vs the input row ${now.badge.right}")
            if (before != null && before != now) add("field/badge/button moved: before $before, with the card $now")
            if (card.top < status) add("card top ${card.top} above the status bar bottom $status")
            if (card.left < 0 || card.right > width) add("card sides outside the screen 0..$width")
        }
        suggestFact(name, "$what: geometry card=$card layout=$now label=$label statusBar=$status screenWidth=$width problems=$problems")
        assertTrue("$what: geometry «Г» broken: $problems | ${state()}", problems.isEmpty())
    }

    internal fun cardOnBob(): Rect {
        openSheet()
        focusField()
        d.typeKeys("bob")
        val card = awaitCardStill("«bob»")
        assertEquals("«bob» gives one row", listOf(f.bob.uid.value), d.suggestionRows().map { it.first })
        return card
    }

    internal fun requireFontScale(expected: Float) {
        val actual = d.shell("settings get system font_scale").trim().toFloatOrNull() ?: 1f
        assertEquals("font_scale of the device (adb shell settings put system font_scale $expected)", expected, actual, 0.01f)
    }

    internal fun setFontScale(value: String) {
        if (fontScaleBefore == null) {
            fontScaleBefore = d.shell("settings get system font_scale").trim().takeIf { it.toFloatOrNull() != null } ?: "1.0"
        }
        d.shell("settings put system font_scale $value")
        Thread.sleep(1_000)
    }

    internal fun requireInterval(tap: DoubleTap) {
        assertTrue(
            "the host did not hold the interval of the second tap: planned ${tap.plannedMs} ms, sent ${tap.actualMs} ms — re-run on a free host",
            abs(tap.actualMs - tap.plannedMs) <= 25,
        )
    }

    internal fun scrimPoint(cardTop: Int?): Pair<Int, Int> {
        val top = min(sheetTop(), cardTop ?: Int.MAX_VALUE)
        val status = d.statusBarBottom()
        if (top - status < d.dp(24f)) {
            fail("no scrim to tap: sheet/card top $top, status bar $status | ${state()}")
        }
        return d.screenWidth() / 2 to (status + top) / 2
    }
}
