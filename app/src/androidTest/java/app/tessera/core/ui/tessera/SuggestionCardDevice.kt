package app.tessera.core.ui.tessera

import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import app.tessera.ui.inject
import app.tessera.ui.lift
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.notes.UiNode
import app.tessera.ui.sleepUntil
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

internal const val SuggestQaTag = "ShareSuggestQa"
internal const val SuggestShotDir = "/data/local/tmp/share-suggestions-qa"
internal const val EdgeTolerancePx = 2
internal val SuggestionRowPrefix = MembersSheetTags.suggestionRow("")

internal fun suggestFact(what: String, text: String) {
    Log.i(SuggestQaTag, "FACT [$what] $text")
}

internal data class CardFrame(
    val at: Long,
    val card: Rect?,
    val scaleX: Float,
    val scaleY: Float,
    val shield: Rect?,
    val content: Rect? = null,
    val field: Rect? = null,
    val imeTop: Int? = null,
) {
    val settled: Boolean get() = card != null && scaleX >= 0.999f && scaleY >= 0.999f
}

internal data class InviteLayout(val field: Rect, val badge: Rect, val invite: Rect)

internal data class DoubleTap(val x: Int, val y: Int, val plannedMs: Long, val actualMs: Long, val firstDownAt: Long, val secondDownAt: Long)

private fun composeRoots(): List<ViewRootForTest> {
    val out = mutableListOf<ViewRootForTest>()
    fun collect(v: View) {
        if (v is ViewRootForTest) {
            out += v
            return
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
    }
    WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.isShown }.forEach(::collect)
    return out
}

private fun SemanticsNode.screenRect(): Rect {
    val p = positionOnScreen
    return Rect(p.x.roundToInt(), p.y.roundToInt(), (p.x + size.width).roundToInt(), (p.y + size.height).roundToInt())
}

private fun SemanticsNode.scaledScreenRect(): Rect {
    val p = positionOnScreen
    val scaled = boundsInRoot
    return Rect(p.x.roundToInt(), p.y.roundToInt(), (p.x + scaled.width).roundToInt(), (p.y + scaled.height).roundToInt())
}

private val probedTags = setOf(MembersSheetTags.SuggestionCard, MembersSheetTags.SuggestionShield, MembersSheetTags.Root, MembersSheetTags.InviteField)

private fun View.imeTopOnScreen(): Int? {
    val insets = rootWindowInsets ?: return null
    if (!insets.isVisible(WindowInsets.Type.ime())) return null
    val imeHeight = insets.getInsets(WindowInsets.Type.ime()).bottom
    if (imeHeight <= 0) return null
    val origin = IntArray(2).also { rootView.getLocationOnScreen(it) }
    return origin[1] + rootView.height - imeHeight
}

internal fun probeCardOnMainThread(): CardFrame {
    val found = HashMap<String, SemanticsNode>()
    fun walk(n: SemanticsNode) {
        val tag = n.config.getOrNull(SemanticsProperties.TestTag)
        if (tag in probedTags) found[tag!!] = n
        n.children.forEach(::walk)
    }
    val roots = composeRoots()
    roots.forEach { walk(it.semanticsOwner.unmergedRootSemanticsNode) }
    val card = found[MembersSheetTags.SuggestionCard]
    val scaleX = card?.let { if (it.size.width == 0) 0f else it.boundsInRoot.width / it.size.width } ?: 0f
    val scaleY = card?.let { if (it.size.height == 0) 0f else it.boundsInRoot.height / it.size.height } ?: 0f
    return CardFrame(
        SystemClock.uptimeMillis(),
        card?.scaledScreenRect(),
        scaleX,
        scaleY,
        found[MembersSheetTags.SuggestionShield]?.screenRect(),
        found[MembersSheetTags.Root]?.screenRect(),
        found[MembersSheetTags.InviteField]?.screenRect(),
        roots.firstNotNullOfOrNull { it.view.imeTopOnScreen() },
    )
}

internal val liveSamplers = CopyOnWriteArrayList<CardSampler>()

internal class CardSampler(private val d: AppearanceDevice) : Choreographer.FrameCallback {
    val frames = CopyOnWriteArrayList<CardFrame>()

    @Volatile private var running = false

    fun start(): CardSampler {
        running = true
        liveSamplers += this
        d.ui { Choreographer.getInstance().postFrameCallback(this) }
        d.awaitTrue("the frame sampler's first frame", 5_000) { frames.isNotEmpty() }
        return this
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        frames += probeCardOnMainThread()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop(): List<CardFrame> {
        running = false
        liveSamplers -= this
        d.settle(100)
        return frames.toList()
    }
}

internal fun List<CardFrame>.gapsSummary(): String {
    val gaps = zipWithNext { a, b -> b.at - a.at }
    val worst = zipWithNext().sortedByDescending { (a, b) -> b.at - a.at }.take(4).map { (a, b) -> "${a.at}+${b.at - a.at}" }
    return "frames=$size maxGap=${gaps.maxOrNull()} gapsOver50=${gaps.count { it > 50 }} worst=$worst"
}

internal fun AppearanceDevice.cardFrame(): CardFrame = ui { probeCardOnMainThread() }

internal fun AppearanceDevice.awaitCardStill(what: String, ms: Long = 10_000, state: () -> String = { "" }): Rect {
    var last: Rect? = null
    var stable = 0
    val until = SystemClock.uptimeMillis() + ms
    while (SystemClock.uptimeMillis() < until) {
        val frame = cardFrame()
        val rect = frame.card?.takeIf { frame.settled }
        if (rect != null && rect == last) {
            if (++stable >= 3) return rect
        } else {
            stable = 0
        }
        last = rect
        Thread.sleep(100)
    }
    fail("$what: the card did not come up and stay still within $ms ms; last ${cardFrame()} ${state()}")
    error("unreachable")
}

internal fun AppearanceDevice.awaitCardGone(what: String, ms: Long = 10_000, state: () -> String = { "" }) {
    val until = SystemClock.uptimeMillis() + ms
    while (SystemClock.uptimeMillis() < until) {
        if (cardFrame().card == null) return
        Thread.sleep(50)
    }
    fail("$what: the card is still there after $ms ms: ${cardFrame()} ${state()}")
}

internal fun AppearanceDevice.awaitCardStillOrGone(what: String, ms: Long = 10_000): Rect? {
    var last: Rect? = null
    var stable = 0
    val until = SystemClock.uptimeMillis() + ms
    while (SystemClock.uptimeMillis() < until) {
        val frame = cardFrame()
        if (frame.card == null) return null
        val rect = frame.card.takeIf { frame.settled }
        if (rect != null && rect == last) {
            if (++stable >= 3) return rect
        } else {
            stable = 0
        }
        last = rect
        Thread.sleep(100)
    }
    fail("$what: the card neither settled nor left within $ms ms: ${cardFrame()}")
    error("unreachable")
}

internal fun AppearanceDevice.fieldNode(): UiNode? = nodes().firstOrNull { it.tag == MembersSheetTags.InviteField }

internal fun AppearanceDevice.fieldText(): String? = nodes().firstOrNull { it.editable && MembersSheetTags.InviteField in it.tags }?.text

internal fun AppearanceDevice.boundsOf(tag: String): Rect? = nodes().firstOrNull { it.tag == tag }?.bounds

internal fun AppearanceDevice.suggestionRows(): List<Pair<String, Rect>> = nodes().mapNotNull { n ->
    n.tag?.takeIf { it.startsWith(SuggestionRowPrefix) }?.let { it.removePrefix(SuggestionRowPrefix) to n.bounds }
}

internal fun AppearanceDevice.rowTexts(uid: String): List<String> =
    nodes().filter { MembersSheetTags.suggestionRow(uid) in it.tags && it.text.isNotEmpty() }.map { it.text }

internal fun AppearanceDevice.inviteLayout(): InviteLayout = InviteLayout(
    field = boundsOf(MembersSheetTags.InviteField) ?: error("no invite field"),
    badge = boundsOf(MembersSheetTags.InviteBadge) ?: error("no role badge by the field"),
    invite = boundsOf(MembersSheetTags.InviteButton) ?: error("no invite button"),
)

internal fun AppearanceDevice.focusInviteField(what: String): InviteLayout {
    tap(await("$what: the invite field", 20_000) { fieldNode() })
    val imeTop = awaitIme()
    val layout = inviteLayout()
    suggestFact(what, "pre: imeTop=$imeTop $layout statusBar=${statusBarBottom()} screen=${screenWidth()}x${screenHeight()}")
    assertTrue(
        "$what: precondition §4 — the field and «Invite» wholly above the keyboard before typing: $layout imeTop=$imeTop",
        layout.field.bottom <= imeTop && layout.invite.bottom <= imeTop,
    )
    return layout
}

internal fun AppearanceDevice.ensureKeyboard(what: String) {
    if (imeTop() != null) return
    tap(await("$what: the invite field") { fieldNode() })
    awaitIme()
}

internal fun AppearanceDevice.tapAt(x: Int, y: Int, holdMs: Long = 50) {
    val down = SystemClock.uptimeMillis()
    inject(down, MotionEvent.ACTION_DOWN, x, y, down)
    sleepUntil(down + holdMs)
    lift(down, x, y)
}

internal fun AppearanceDevice.tapCenter(r: Rect) = tapAt(r.centerX(), r.centerY())

internal fun AppearanceDevice.imeKeys(): List<Pair<String, Rect>> {
    val root = ua.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root ?: return emptyList()
    return buildList {
        fun walk(n: AccessibilityNodeInfo) {
            val label = n.contentDescription?.toString() ?: n.text?.toString()
            if (!label.isNullOrEmpty()) add(label to Rect().also(n::getBoundsInScreen))
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
    }
}

internal fun AppearanceDevice.imeKey(what: String, match: (String) -> Boolean): Rect {
    val keys = imeKeys()
    return keys.firstOrNull { match(it.first) }?.second
        ?: run {
            fail("no keyboard key $what; keys: ${keys.map { it.first }.take(60)}")
            error("unreachable")
        }
}

internal fun AppearanceDevice.pressKey(what: String, match: (String) -> Boolean) = tapCenter(imeKey(what, match))

internal val isDeleteKey: (String) -> Boolean = { it.equals("Delete", ignoreCase = true) || it.equals("Удалить", ignoreCase = true) }

internal fun AppearanceDevice.typeKeys(s: String, pauseMs: Long = 300) {
    s.forEach { ch ->
        pressKey("\"$ch\"") { it.equals(ch.toString(), ignoreCase = true) }
        settle(pauseMs)
    }
}

internal fun AppearanceDevice.pressDelete() {
    pressKey("Delete", isDeleteKey)
    settle(300)
}

internal fun AppearanceDevice.pressShift() {
    pressKey("Shift") { it.contains("Shift", ignoreCase = true) || it.contains("Caps", ignoreCase = true) }
    settle(300)
}

internal fun AppearanceDevice.a11yField(): AccessibilityNodeInfo? {
    val roots = ua.windows.mapNotNull { it.root }.filter { it.packageName == ctx.packageName }
    fun find(n: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        if (n.isEditable) n else (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::find) }
    return roots.firstNotNullOfOrNull(::find)
}

internal fun AppearanceDevice.fieldSelection(): IntRange? = a11yField()?.let { n ->
    n.refresh()
    n.textSelectionStart..n.textSelectionEnd
}

internal fun AppearanceDevice.pointBetweenChars(index: Int): Pair<Int, Int> {
    val n = a11yField() ?: run {
        fail("no editable accessibility node")
        error("unreachable")
    }
    val args = Bundle().apply {
        putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, index - 1)
        putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 2)
    }
    n.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, args)
    val rects = n.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, RectF::class.java)
    val before = rects?.getOrNull(0)
    val after = rects?.getOrNull(1)
    if (before == null || after == null) {
        fail("no character locations for $index in the field: ${rects?.toList()} text='${n.text}'")
        error("unreachable")
    }
    return ((before.right + after.left) / 2).roundToInt() to before.centerY().roundToInt()
}

internal fun AppearanceDevice.imeDump(): String = shell("dumpsys input_method").lines()
    .filter { line -> listOf("mInputShown", "mIsInputViewShown", "mServedView").any { it in line } }
    .joinToString(" / ") { it.trim() }

internal fun AppearanceDevice.doubleTap(x: Int, y: Int, intervalMs: Long): DoubleTap {
    fun send(down: Long, action: Int, at: Long) {
        val e = MotionEvent.obtain(down, at, action, x.toFloat(), y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        ua.injectInputEvent(e, false)
        e.recycle()
    }
    val first = SystemClock.uptimeMillis()
    send(first, MotionEvent.ACTION_DOWN, first)
    sleepUntil(first + 40)
    send(first, MotionEvent.ACTION_UP, first + 40)
    sleepUntil(first + intervalMs)
    val second = SystemClock.uptimeMillis()
    send(second, MotionEvent.ACTION_DOWN, second)
    sleepUntil(second + 40)
    send(second, MotionEvent.ACTION_UP, second + 40)
    return DoubleTap(x, y, intervalMs, second - first, first, second)
}

internal fun AppearanceDevice.shotTo(name: String) {
    shell("mkdir -p $SuggestShotDir")
    shell("screencap -p $SuggestShotDir/$name.png")
    suggestFact("shot", name)
}

internal class ScreenRecording(private val d: AppearanceDevice, val path: String, private val recorder: Thread) {
    fun stop(): Long {
        d.shell("pkill -INT screenrecord")
        recorder.join(15_000)
        return d.shell("stat -c %s $path").trim().toLongOrNull() ?: 0L
    }
}

internal fun AppearanceDevice.startScreenRecord(name: String, seconds: Int = 20): ScreenRecording {
    val video = "$SuggestShotDir/$name.mp4"
    shell("mkdir -p $SuggestShotDir")
    shell("rm -f $video")
    val pfd = ua.executeShellCommand("screenrecord --time-limit $seconds $video")
    val recorder = thread { ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() } }
    awaitTrue("screenrecord started writing $video", 8_000) { shell("ls $video").trim() == video }
    Thread.sleep(300)
    return ScreenRecording(this, video, recorder)
}
