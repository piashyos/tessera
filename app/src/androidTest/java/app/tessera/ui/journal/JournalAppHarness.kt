package app.tessera.ui.journal

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextRange
import app.tessera.R
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.ui.classic.navBarBottom
import app.tessera.ui.journal.components.JournalCreateButtonTags
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.AppearanceDevice
import app.tessera.ui.notes.UiNode
import app.tessera.ui.sleepUntil
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

internal const val JournalShotDir = "/data/local/tmp/journal-qa"

internal data class FieldState(val text: String, val selection: TextRange, val focused: Boolean, val bounds: Rect)

internal data class Haptic(val at: LocalDateTime, val constant: Int, val played: String)

internal class HapticMark(val at: LocalDateTime, val seen: Set<String>)

abstract class JournalAppHarness : AppearanceAppTest() {

    private val restore = mutableListOf<() -> Unit>()
    private var placed = 0L

    internal val journal get() = db.journalDao()
    internal val today: LocalDate get() = LocalDate.now()

    @get:org.junit.Rule
    val testName = org.junit.rules.TestName()

    @Before
    fun journalBefore() {
        Touch.releaseStuck(d)
        d.shell("mkdir -p $JournalShotDir")
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("record") == "on") record("rec_${testName.methodName}")
        d.shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        runBlocking {
            prefs.setJournalViewMode(JournalViewMode.Feed)
            prefs.setClassicMaterial(false)
        }
    }

    @After
    fun journalAfter() {
        Touch.live.toList().forEach { runCatching { it.upAll() } }
        restore.asReversed().forEach { runCatching(it) }
        restore.clear()
        runBlocking {
            prefs.setClassicMaterial(false)
            prefs.setJournalViewMode(JournalViewMode.Feed)
        }
    }

    internal fun onExit(block: () -> Unit) {
        restore += block
    }

    internal fun softKeyboard() {
        d.shell("settings put secure show_ime_with_hard_keyboard 1")
        onExit { d.shell("settings put secure show_ime_with_hard_keyboard 0") }
    }

    internal fun nowMinute(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

    internal fun entry(id: String, day: LocalDate, minute: Int, text: String) = runBlocking {
        val at = System.currentTimeMillis() - 3_600_000 + placed++
        journal.upsert(
            JournalEntryEntity(
                id = id, epochDay = day.toEpochDay(), minuteOfDay = minute, text = text, placedAt = at, updatedAt = at, syncedAt = at,
            ),
        )
    }

    internal fun seedMock() {
        entry("t1", today, 13 * 60 + 20, "Созвон с командой: план на неделю и разбор задач")
        entry("t2", today, 14 * 60 + 5, "Пишу спеку журнала")
        entry("t3", today, 15 * 60 + 30, "Кофе")
        val y = today.minusDays(1)
        entry("y1", y, 8 * 60 + 40, "Зарядка и душ")
        entry("y2", y, 10 * 60 + 15, "Рынок: овощи, сыр и хлеб на неделю")
        entry("y3", y, 12 * 60 + 30, "Обед у родителей")
        entry("y4", y, 15 * 60, "Прогулка по набережной")
        entry("y5", y, 17 * 60 + 20, "Дочитал книгу")
        entry("y6", y, 19 * 60, "Ужин дома")
        entry("y7", y, 22 * 60 + 10, "Сериал")
        entry("f1", today.minusDays(3), 19 * 60 + 20, "Ужин с друзьями в грузинском ресторане на Петроградке")
        entry("e1", today.minusDays(6), 9 * 60 + 5, "Стоматолог, плановый осмотр")
        entry("e2", today.minusDays(6), 13 * 60, "Обед с Олей")
        entry("e3", today.minusDays(6), 21 * 60 + 40, "Собрал вещи в поездку")
        entry("o1", today.minusDays(13), 7 * 60 + 50, "Первый снег, до работы ехал полтора часа")
    }

    internal fun longDay(day: LocalDate, count: Int = 30, prefix: String = "L", from: Int = 6 * 60) {
        repeat(count) { i -> entry("$prefix$i", day, (from + i * 25).coerceAtMost(23 * 60 + 55), "Запись номер $i") }
    }

    internal fun row(id: String): JournalEntryEntity? = runBlocking { journal.getById(id) }

    internal fun live(): List<JournalEntryEntity> = runBlocking { journal.getLive() }

    internal fun liveOn(day: LocalDate) = live().filter { it.epochDay == day.toEpochDay() }

    internal var locale: java.util.Locale = java.util.Locale.getDefault()

    internal fun t(res: Int): String {
        val cfg = android.content.res.Configuration(ctx.resources.configuration).apply { setLocale(locale) }
        return ctx.createConfigurationContext(cfg).getString(res)
    }

    internal fun language(tag: String) {
        locale = java.util.Locale.forLanguageTag(tag)
        runBlocking { prefs.setLanguageTag(tag) }
        ctx.getSystemService(android.app.LocaleManager::class.java).applicationLocales = android.os.LocaleList.forLanguageTags(tag)
        onExit {
            runBlocking { prefs.setLanguageTag("") }
            ctx.getSystemService(android.app.LocaleManager::class.java).applicationLocales = android.os.LocaleList.getEmptyLocaleList()
        }
    }

    internal fun clockAt(hhmm: String = "1407", mmdd: String = "1214") {
        d.shell("su 0 date ${mmdd}${hhmm}2026.00")
    }

    internal fun dump(name: String) {
        d.nodes().filter { (it.tag != null || it.text.isNotEmpty() || it.desc.isNotEmpty()) && it.bounds.width() > 0 && d.onScreen(it) }
            .forEach { android.util.Log.i("JournalQA", "$name|${it.tag ?: ""}|${it.text.replace("\n", "⏎")}|${it.desc}|${it.bounds.left},${it.bounds.top},${it.bounds.right},${it.bounds.bottom}") }
        android.util.Log.i("JournalQA", "$name|screen|${d.screenWidth()}x${d.screenHeight()}|density ${d.density}|status ${d.statusBarBottom()}|nav ${navBar()}")
    }

    internal fun openJournal() {
        d.launch()
        d.tap(d.await("the drawer button") { d.descs(t(R.string.folders_open_drawer)).firstOrNull { d.onScreen(it) } })
        d.awaitTrue("the drawer open") { d.texts(t(R.string.drawer_folders_section)).any { d.onScreen(it) } }
        d.settle(500)
        val label = t(R.string.journal_title)
        d.tap(d.await("Journal in the drawer") { d.byTag(TesseraDrawerItemTags.row(label)).firstOrNull { d.onScreen(it) } })
        d.await("the journal", 15_000) { d.byTag(JournalScreenTags.Root).firstOrNull() }
        d.settle(800)
    }

    internal fun feedCard(date: LocalDate): UiNode? = d.byTag(JournalScreenTags.card(date)).firstOrNull { d.onScreen(it) }

    internal fun calendarCell(date: LocalDate): UiNode? = d.byTag(JournalScreenTags.cell(date)).firstOrNull { d.onScreen(it) }

    internal fun container(): UiNode? = d.byTag(JournalTags.Container).firstOrNull()

    internal fun dayFull(): Boolean {
        val c = container() ?: return false
        return abs(c.bounds.left) <= 2 && abs(c.bounds.top) <= 2 && abs(c.bounds.width() - d.screenWidth()) <= 2 &&
            abs(c.bounds.height() - d.screenHeight()) <= 2
    }

    internal fun dayClosed(): Boolean = container() == null

    internal fun openDay(date: LocalDate) {
        d.tap(d.await("the card of $date") { feedCard(date) })
        d.awaitTrue("the day $date open", 8_000) { dayFull() && d.byTag(JournalTimelineTags.Root).isNotEmpty() }
        d.settle(600)
    }

    internal fun openCell(date: LocalDate) {
        d.tap(d.await("the cell of $date") { calendarCell(date) })
        d.awaitTrue("the day $date open", 8_000) { dayFull() && d.byTag(JournalTimelineTags.Root).isNotEmpty() }
        d.settle(600)
    }

    internal fun header(): UiNode = d.byTag(JournalDayTags.Header).first()

    internal fun headerGripY(): Int {
        val h = header()
        val y = y(arrow()).coerceIn(h.bounds.top, h.bounds.bottom)
        d.log("header ${h.bounds}, status bar bottom ${d.statusBarBottom()}, grip y $y")
        return y
    }

    internal fun title(): String = d.nodes()
        .filter { JournalDayTags.Header in it.tags && JournalDayTags.TodayButton !in it.tags && it.text.isNotEmpty() }
        .joinToString("|") { it.text }

    internal fun arrow(): UiNode = d.descs(t(R.string.editor_back)).filter { d.onScreen(it) }.minByOrNull { it.bounds.top } ?: error("no back arrow")

    internal fun todayButton(): UiNode? = d.byTag(JournalDayTags.TodayButton).firstOrNull { d.onScreen(it) }

    internal fun strip(): UiNode? = d.byTag(JournalDayTags.Strip).firstOrNull()

    internal fun block(): UiNode? = d.byTag(JournalDayTags.Block).firstOrNull()

    internal fun month(): UiNode? = d.byTag(JournalDayTags.Month).firstOrNull()

    internal fun monthOpen(): Boolean = block()?.let { it.bounds.height() > d.dp(150f) } == true

    internal fun handle(): UiNode = d.byTag(JournalDayTags.Handle).first()

    internal fun timeline(): UiNode = d.byTag(JournalTimelineTags.Root).first()

    internal fun stripDay(date: LocalDate): UiNode? {
        val prefix = formatJournalDate(date, today, locale) + ","
        return d.nodes().firstOrNull { JournalDayTags.Strip in it.tags && it.desc.startsWith(prefix) && d.onScreen(it) }
    }

    internal fun selectedStripDay(): UiNode? = d.nodes().firstOrNull { JournalDayTags.Strip in it.tags && it.selected == true && d.onScreen(it) }

    internal fun card(id: String): UiNode? = d.byTag("journal_timeline_card_$id").firstOrNull()

    internal fun timeOf(id: String): UiNode? = d.byTag("journal_timeline_time_$id").firstOrNull()

    internal fun cardText(id: String): UiNode? = d.nodes().firstOrNull { "journal_timeline_card_$id" in it.tags && it.text.isNotEmpty() && !it.editable }

    internal fun hourLabels(): Int = d.nodes().count { it.tag?.startsWith("journal_timeline_hour_") == true }

    internal fun plate(): String? = d.nodes().firstOrNull { JournalTimelineTags.MovePlate in it.tags && it.text.isNotEmpty() }?.text

    internal fun nowRow(): UiNode? = d.byTag(JournalTimelineTags.NowRow).firstOrNull()

    internal fun plus(): UiNode? = d.byTag(JournalCreateButtonTags.Button).firstOrNull { d.onScreen(it) }

    internal fun fieldNode(): UiNode? = d.byTag(JournalEntryCardTags.Field).firstOrNull()

    internal fun editing(): Boolean = fieldNode() != null

    internal fun done(): UiNode? = d.byTag(JournalEntryCardTags.Done).firstOrNull()

    internal fun dialogOpen(): Boolean = d.byTag(JournalTimeDialogTags.Dialog).isNotEmpty() ||
        d.texts(s(R.string.journal_time_picker_title)).isNotEmpty()

    internal fun field(): FieldState? = d.ui {
        val roots = mutableListOf<ViewRootForTest>()
        fun collect(v: View) {
            if (v is ViewRootForTest) roots += v else if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
        }
        WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.isShown }.forEach(::collect)
        var found: FieldState? = null
        fun walk(n: SemanticsNode) {
            val c = n.config
            if (c.getOrNull(SemanticsProperties.TestTag) == JournalEntryCardTags.Field) {
                val p = n.positionOnScreen
                found = FieldState(
                    text = c.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty(),
                    selection = c.getOrNull(SemanticsProperties.TextSelectionRange) ?: TextRange.Zero,
                    focused = c.getOrNull(SemanticsProperties.Focused) == true,
                    bounds = Rect(p.x.roundToInt(), p.y.roundToInt(), (p.x + n.size.width).roundToInt(), (p.y + n.size.height).roundToInt()),
                )
            }
            n.children.forEach(::walk)
        }
        roots.forEach { walk(it.semanticsOwner.unmergedRootSemanticsNode) }
        found
    }

    internal fun navBar(): Int = d.navBarBottom()

    internal fun x(n: UiNode) = n.bounds.centerX()

    internal fun y(n: UiNode) = n.bounds.centerY()

    internal fun freeSpotBelow(id: String): Pair<Int, Int> {
        val c = card(id) ?: error("no card $id")
        return (d.dp(24f)) to (c.bounds.bottom + d.dp(40f))
    }

    internal fun hold(n: UiNode, ms: Long = 900): Touch = Touch(d).apply {
        down(0, x(n), y(n))
        Thread.sleep(ms)
    }

    internal fun awaitLifted(what: String = "the card lifted", ms: Long = 4_000) =
        d.await(what, ms) { if (hourLabels() > 0 && plate() != null) Unit else null }

    internal fun awaitStack(ms: Long = 6_000) = d.awaitTrue("the stack (no hour labels, no plate)", ms) { hourLabels() == 0 && plate() == null }

    internal fun shot(name: String) {
        d.shell("screencap -p $JournalShotDir/$name.png")
        d.log("shot $name")
    }

    private var recording: android.os.ParcelFileDescriptor? = null

    internal val slowScale: Float = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("slow")?.toFloatOrNull() ?: 1f

    internal fun slow(ms: Long): Long = (ms * slowScale).toLong()

    private fun animatorScale(scale: Float) {
        if (slowScale == 1f) return
        d.shell("settings put global animator_duration_scale $scale")
        Thread.sleep(300)
        d.log("animator_duration_scale ${d.shell("settings get global animator_duration_scale").trim()}")
    }

    internal fun record(name: String) {
        animatorScale(slowScale)
        d.shell("rm -f $JournalShotDir/$name.mp4")
        val width = 576
        val height = d.screenHeight() * width / d.screenWidth() / 2 * 2
        recording = d.ua.executeShellCommand("screenrecord --size ${width}x$height --bit-rate 8000000 --time-limit 60 $JournalShotDir/$name.mp4")
        Thread.sleep(800)
        onExit { stopRecording() }
    }

    internal fun stopRecording() {
        val pfd = recording ?: return
        Thread.sleep(600)
        d.shell("pkill -INT screenrecord")
        Thread.sleep(1_200)
        runCatching { pfd.close() }
        recording = null
        animatorScale(1f)
    }

    internal fun haptics(since: HapticMark): List<Haptic> =
        parseHaptics(d.shell("dumpsys vibrator_manager"), since.at.minusYears(1), since.seen)

    internal fun deviceNow(): HapticMark =
        HapticMark(LocalDateTime.now(), hapticLines(d.shell("dumpsys vibrator_manager")).toSet())

    internal fun a11yClick(text: String): Boolean {
        val root = d.ua.rootInActiveWindow ?: return false
        val node = root.findAccessibilityNodeInfosByText(text).firstOrNull { it.isVisibleToUser } ?: return false
        var target: AccessibilityNodeInfo? = node
        while (target != null && !target.isClickable) target = target.parent
        return (target ?: node).performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}

internal fun hapticLines(dump: String): List<String> =
    dump.substringAfter("Recent vibrations:", "").substringBefore("Aggregated vibration history").lines()
        .filter { it.contains("performHapticFeedback(constant=") }

internal fun parseHaptics(dump: String, since: LocalDateTime, seen: Set<String> = emptySet()): List<Haptic> {
    val year = LocalDateTime.now().year
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    return hapticLines(dump).filter { it !in seen }.mapNotNull { line ->
        val m = Regex("""^\s*(\d\d-\d\d \d\d:\d\d:\d\d\.\d\d\d) \|.*performHapticFeedback\(constant=(\d+)\).*played: ([^|]*)""").find(line)
            ?: return@mapNotNull null
        val at = LocalDateTime.parse("$year-${m.groupValues[1]}", fmt)
        Haptic(at, m.groupValues[2].toInt(), m.groupValues[3].trim())
    }.filter { !it.at.isBefore(since) }
}

internal class Touch(private val d: AppearanceDevice) {
    private var downAt = 0L
    private val fingers = linkedMapOf<Int, Pair<Float, Float>>()

    val count get() = fingers.size

    val sent = mutableListOf<String>()

    fun down(id: Int, x: Int, y: Int, at: Long = SystemClock.uptimeMillis(), sync: Boolean = true) {
        val first = fingers.isEmpty()
        if (first) {
            downAt = at
            live += this
        }
        fingers[id] = x.toFloat() to y.toFloat()
        val index = fingers.keys.indexOf(id)
        send(if (first) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at, sync)
    }

    fun move(id: Int, x: Int, y: Int) {
        fingers[id] = x.toFloat() to y.toFloat()
        send(MotionEvent.ACTION_MOVE)
    }

    fun slide(id: Int, x: Int, y: Int, steps: Int = 20, frameMs: Long = 16) {
        val (x0, y0) = fingers[id] ?: error("finger $id is not down")
        var t = SystemClock.uptimeMillis()
        for (i in 1..steps) {
            t += frameMs
            sleepUntil(t)
            move(id, (x0 + (x - x0) * i / steps).roundToInt(), (y0 + (y - y0) * i / steps).roundToInt())
        }
    }

    fun fling(id: Int, x: Int, y: Int, steps: Int, frameMs: Long, holdMs: Long = 0) {
        val (x0, y0) = fingers[id] ?: error("finger $id is not down")
        var t = SystemClock.uptimeMillis()
        for (i in 1..steps) {
            t += frameMs
            sleepUntil(t)
            fingers[id] = (x0 + (x - x0) * i / steps) to (y0 + (y - y0) * i / steps)
            send(MotionEvent.ACTION_MOVE, t, sync = false)
        }
        t += frameMs + holdMs
        sleepUntil(t)
        up(id, t, sync = false)
    }

    fun up(id: Int, at: Long = SystemClock.uptimeMillis(), sync: Boolean = true) {
        val index = fingers.keys.indexOf(id)
        check(index >= 0) { "finger $id is not down" }
        val last = fingers.size == 1
        send(if (last) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at, sync)
        fingers.remove(id)
        if (fingers.isEmpty()) live -= this
    }

    fun upAll() {
        fingers.keys.toList().reversed().forEach { up(it) }
    }

    fun position(id: Int): Pair<Int, Int> = fingers[id]!!.let { it.first.roundToInt() to it.second.roundToInt() }

    private fun send(action: Int, at: Long = SystemClock.uptimeMillis(), sync: Boolean = true) {
        val ids = fingers.keys.toList()
        val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(ids.size) { i ->
            MotionEvent.PointerCoords().apply {
                x = fingers[ids[i]]!!.first
                y = fingers[ids[i]]!!.second
                pressure = 1f
                size = 1f
            }
        }
        val ev = MotionEvent.obtain(
            downAt, at, action, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        val injected = d.ua.injectInputEvent(ev, sync)
        sent += "${MotionEvent.actionToString(action)} t=${ev.eventTime - downAt} y=${coords.first().y.roundToInt()} done=${SystemClock.uptimeMillis() - downAt} ok=$injected"
        ev.recycle()
    }

    companion object {
        val live = mutableSetOf<Touch>()

        fun releaseStuck(d: AppearanceDevice) {
            listOf(listOf(0, 1), listOf(0)).forEach { ids ->
                val now = SystemClock.uptimeMillis()
                val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
                val coords = Array(ids.size) { MotionEvent.PointerCoords() }
                val ev = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
                d.ua.injectInputEvent(ev, true)
                ev.recycle()
            }
        }
    }
}
