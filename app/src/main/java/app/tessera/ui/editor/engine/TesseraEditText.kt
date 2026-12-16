package app.tessera.ui.editor.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.Spanned
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.text.method.ArrowKeyMovementMethod
import android.text.method.KeyListener
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ContentInfoCompat
import androidx.core.view.OnReceiveContentListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.core.text.notedoc.ListType
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.NoteMarkdown
import app.tessera.core.text.notedoc.ParagraphKind
import app.tessera.ui.editor.engine.EditHistory.Snapshot
import app.tessera.ui.editor.engine.spans.AutoLinkSpan
import app.tessera.ui.editor.engine.spans.ListItemSpan
import app.tessera.ui.editor.engine.spans.MarkSpan
import app.tessera.ui.editor.engine.spans.ObjectSpan
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** A selected image: its paragraph, its `src`, and where it is in the view (the host draws the resize and rotate handles there). */
data class ImageSelection(val ps: Int, val src: String, val rect: Rect)

/** A tap target of a check box: where it is in the view, and what TalkBack says about it. */
internal class CheckboxZone(val ps: Int, val rect: Rect, val checked: Boolean, val label: String)

/**
 * The native editor (spec §6, D13): an `AppCompatEditText` over an `Editable` with the engine's spans. It owns the whole edit loop:
 * `TextWatcher` (history run, typing attributes, [Normalizer], auto-replace), the commands of [EditRules] behind the panel buttons, Enter
 * and Backspace from every path (hardware keys, [TesseraInputConnection]), copy / paste, check box taps, and the emitting of Markdown
 * (§6.9): [onMarkdownChange] only after a user edit, 300 ms after it; load, [setMarkdown] from outside, [editorStyle], [editable] and
 * [dispose] without a pending edit emit nothing.
 *
 * Every edit the host makes itself runs under one recursion guard, so its own changes do not come back through the watcher.
 * The state a screen needs is [formatState], pushed through [onFormatStateChanged] whenever it changes.
 */
class TesseraEditText(context: Context, style: EditorStyle) :
    AppCompatEditText(context, null, androidx.appcompat.R.attr.editTextStyle) {

    /** The colors and sizes the spans paint with. Setting it repaints the text; nothing is reported as an edit. */
    var editorStyle: EditorStyle = style
        set(value) {
            field = value
            normalizer.style = value
            rules.style = value
            typing.style = value
            applyViewStyle()
            val t = text ?: return
            guard {
                DocBinder.reapplyTheme(t, value)
                Normalizer.refreshNeighbours(t, 0, t.length)
            }
        }

    /** Called with the Markdown of the document, 300 ms after a user edit (and at once by [flushPendingEdit] / [dispose]). */
    var onMarkdownChange: ((String) -> Unit)? = null

    /** Called before a new value from outside is looked at (not for an echo): the host commits what it holds outside the text (a table cell being edited). */
    var onBeforeExternalUpdate: (() -> Unit)? = null

    /** Called when what the format bar shows changes; the current state is delivered when the callback is set. */
    var onFormatStateChanged: ((FormatState) -> Unit)? = null
        set(value) {
            field = value
            lastFormatState = null
            notifyFormatState()
        }

    /** `false` for a viewer of a shared note: no input, check boxes stay as they are, the text can be selected and copied (§6.10). */
    var editable: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            val s = selectionStart.coerceAtLeast(0)
            val t = selectionEnd.coerceAtLeast(0)
            guard {
                if (value) {
                    setTextIsSelectable(false) // sets the text again: a new Editable, no movement method, not focusable
                    keyListener = editKeyListener
                    movementMethod = ArrowKeyMovementMethod.getInstance()
                    isFocusable = true
                    isFocusableInTouchMode = true
                    isClickable = true
                    isLongClickable = true
                } else {
                    keyListener = null
                    setTextIsSelectable(true)
                }
            }
            val len = text?.length ?: 0
            setSelection(s.coerceAtMost(len), t.coerceAtMost(len))
            typing.reset()
            text?.let { t2 -> guard { AutoLinks.refresh(t2, 0, t2.length, editorStyle) } }
            applyObjectWidth()
            a11y.invalidateRoot()
            notifyFormatState()
            restartBlink()
        }

    /**
     * The host opens [url] (a link, a bare address, a card): a tap of a finger in the view mode, TalkBack's click on a link span. The engine does not
     * start an Activity itself (link spec §4.3).
     */
    var onOpenLink: ((String) -> Unit)? = null

    internal fun openLink(url: String) { onOpenLink?.invoke(url) }

    /** Is the keyboard on screen. A parameter of the tests: Robolectric has no window insets. */
    internal var imeShown: () -> Boolean = { ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true }

    /** Is a physical keyboard attached: the keyboard is not on the screen then, and the editor in focus is still typed in. */
    internal var hardKeyboard: () -> Boolean = { resources.configuration.hardKeyboardHidden == android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO }

    /** Where the metadata of the link cards comes from (link spec §4.5); without it a card shows its address only. */
    var linkCardSource: LinkCardSource? = null
        set(value) {
            field = value
            cards.setSource(value)
            if (ready) guard { applyObjectWidth() }
        }

    /** Where the pictures of the image objects come from (phase 2 §3.1); without it they are tiles. */
    var imageSource: ObjectImageSource? = null
        set(value) {
            field = value
            images.setSource(value)
            if (ready) guard { applyObjectWidth() }
        }

    /**
     * An image that arrived through the keyboard (rich content) or the clipboard: a `file:` URI of a copy in the app's cache, made while the system's
     * grant is held. `true` when the host takes it (the editor's insert command is `insertImage`, called when the image is stored).
     */
    var onImageCommitted: ((android.net.Uri) -> Boolean)? = null

    /** The selected image, `null` when the selection is not exactly one image or the editor is read-only. Delivered on the main thread after a draw. */
    var onImageSelectionChanged: ((ImageSelection?) -> Unit)? = null
    private var lastImageSelection: ImageSelection? = null

    /**
     * Images of the keyboard's rich content and of a paste go to [onImageCommitted]; whatever else came with them (text) goes on to the default
     * handling. Here, on the main thread, only the URIs are taken (and the keyboard's grant, if it gave one). The bytes are copied into a file of the
     * app on [copyExecutor] — a big picture must not stop the screen — and the grant is released after the copy. The host gets the file on the main
     * thread; a file the host did not take is deleted.
     */
    private val receiveImages =
        OnReceiveContentListener { _, payload ->
            if (onImageCommitted == null || !editable) return@OnReceiveContentListener payload
            val clipHasImage = payload.clip.description.hasMimeType("image/*")
            val split = payload.partition { item -> clipHasImage && item.uri != null }
            val taken = split.first
            if (taken != null) {
                val uris = (0 until taken.clip.itemCount).mapNotNull { taken.clip.getItemAt(it).uri }
                val grant = keyboardGrant(taken)
                copyExecutor.execute {
                    val files = try { uris.mapNotNull { copyToCache(it) } } finally { grant?.let { runCatching { it.releasePermission() } } }
                    emitHandler.post { for (f in files) if (disposed || onImageCommitted?.invoke(android.net.Uri.fromFile(f)) != true) f.delete() }
                }
            }
            split.second
        }

    /** Where the bytes of an image are copied (not the main thread). */
    internal var copyExecutor: java.util.concurrent.Executor = copyPool

    private val images = ImageObjects { span -> deliverImage(span) }
    private val cards = LinkCardObjects { span -> deliverImage(span) } // the same delivery: the span is set again, quietly, the card keeps its height
    private val normalizer = Normalizer(style)
    private val rules = EditRules(style)
    private val typing = TypingAttributes(style)
    private val autoReplace = AutoReplace(rules)
    private val history = EditHistory()
    private val emitHandler = Handler(Looper.getMainLooper())
    private val emitRunnable = Runnable { emitDebounced() }

    /** Where the Markdown of a pending edit is written when the debounce fires: not on the main thread (a note of a thousand paragraphs takes tens of ms). */
    internal var emitExecutor: java.util.concurrent.Executor = emitPool
    private var emitToken = 0
    private var disposed = false
    private val a11y = CheckboxAccessibilityHelper(this)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    // the caret is ours (see [caretRect]): the platform one stretches over the whole line, margins of a block included
    private val caretPaint = Paint().apply { this.style = Paint.Style.FILL }
    private val caretBox = RectF()
    private val bandPaint = TextPaint()
    private val blink: Runnable = Runnable {
        caretOn = !caretOn
        invalidate()
        if (caretShown()) emitHandler.postDelayed(blink, CARET_BLINK_MS)
    }

    /** The blink phase: `true` right after an edit or a move, then every [CARET_BLINK_MS]. */
    internal var caretOn = true
        private set

    private var ready = false
    private enum class ScrollHold { None, InMode, AfterMode }

    private var scrollHold = ScrollHold.None
    internal var onEditInSelectionMode: (() -> Unit)? = null
    private var guarded = false
    private var inCommand = false // the history step of what the watcher sees is taken by the caller
    private var pasting = false
    private var editKeyListener: KeyListener? = null
    private var originKind: ParagraphKind = ParagraphKind.Body
    private var changeStart = 0
    private var changeEnd = 0

    private var lastLoadedMarkdown: String? = null
    private var lastIncoming: String? = null
    private var hasPendingUserEdit = false
    private var lastFormatState: FormatState? = null

    /**
     * The object paragraph that was selected whole (and the version of the document then): the next Backspace deletes it. An IME moves the caret
     * to the end of the selection first (AOSP LatinIME, Gboard) and that keeps the mark; any other move or edit drops it. A caret that
     * got after an object by itself (a tap, an arrow) has no mark: Backspace selects the object first.
     */
    private var selectedObject = -1
    private var selectedObjectVersion = -1
    private var selectedObjectIn: Editable? = null

    private fun trackSelectedObject(s: Int, e: Int) {
        val t = text as? EngineEditable ?: return
        if (e - s == 1 && isObjectParagraph(t, s)) {
            selectedObject = s
            selectedObjectVersion = t.version
            selectedObjectIn = t
        } else if (!(s == e && s == selectedObject + 1 && selectedObjectVersion == t.version && selectedObjectIn === t)) {
            selectedObject = -1
        }
    }

    private fun caretAfterSelectedObject(at: Int): Boolean {
        val t = text as? EngineEditable ?: return false
        return selectedObject >= 0 && selectedObjectVersion == t.version && selectedObjectIn === t && at == selectedObject + 1 && selectionStart == selectionEnd
    }

    private var linkTap: String? = null // the address of the link or bare address under this gesture's DOWN; dropped when the finger moves
    private var linkTapOpens = false
    private var downCardPs = -1 // the paragraph of the link card this gesture began on, else -1: a long press selects it whole
    private var tapTarget: Int? = null
    private var imageTapTarget: Int? = null
    private var tableTapTarget: Int? = null
    private var downOutside: Outside? = null // this gesture began off the text (no target under it); known to the viewer too; ends with the gesture
    private var outsideMoved = false // the finger drifted past the slop: the long press stays ours, a lift is no tap
    private var outsideLongPress = false // performLongClick took this gesture: its lift must not reach the platform
    private var menu: ActionMode? = null // "Paste / Select all" over the caret after a long press off the text
    private var downX = 0f
    private var downY = 0f
    private var longPressMs = 0L

    // ---- inertial scrolling. TextView scrolls a drag with Touch.scrollTo and stops dead on lift: the fling is added here.
    // Velocity decays like UIScrollView's normal deceleration (0.998 per millisecond) and the fling ends at an edge.
    private val viewConfig = ViewConfiguration.get(context)
    private var velocityTracker: VelocityTracker? = null
    private var flingVelocity = 0f // px/s of the content, + = scrolling down; 0 = no fling
    private var flingY = 0f
    private var flingLastMs = 0L
    private var caughtFling = false // this gesture began on a moving fling: it stops it, and is not a tap
    private var scrollYAtDown = 0
    private var selectionAtDown = 0L
    private var flingDownY = 0f
    private val flingStep = Runnable { stepFling() }

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
            if (guarded || !ready) return
            val e = s as Editable
            originKind = normalizer.originKind(e, start)
            typing.beforeChange(e, start, start + count)
            if (!inCommand) history.typing(now()) { snapshot(e) }
        }

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            if (!guarded) {
                if (scrollHold == ScrollHold.InMode) onEditInSelectionMode?.invoke()
                userActed()
            }
            stopFling() // typing scrolls to the caret: the fling must not fight it
            menu?.finish()
            markdownCache = null // the version of the editable changes when the replace is over; a step taken in afterTextChanged needs the text as it is now
            restartBlink()
            if (guarded || !ready) return
            changeStart = start
            changeEnd = start + count
        }

        override fun afterTextChanged(s: Editable) {
            if (guarded || !ready) return
            guard {
                val inserted = typing.afterChange(s, changeEnd)
                normalizer.normalize(s, changeStart, changeEnd, originKind)
                val typed = !pasting
                var repaintFrom = -1
                var heightBefore: Int? = null
                var linesBefore: Int? = null
                if (autoReplace.wouldApply(s, inserted, typed)) {
                    if (!inCommand) history.step(snapshot(s, changeEnd, changeEnd)) // undo right after the replacement gives the typed characters back
                    heightBefore = layout?.height
                    linesBefore = layout?.lineCount
                    autoReplace.tryApply(s, inserted, typed)?.let {
                        setSelection(it.caret.coerceAtMost(s.length))
                        repaintFrom = paragraphStart(s, it.caret.coerceIn(0, s.length))
                    }
                }
                AutoLinks.refresh(s, changeStart, changeEnd, editorStyle)
                applyObjectWidth()
                healLayout()
                if (repaintFrom >= 0) repaintBelow(repaintFrom, heightBefore, linesBefore) // "# " made a heading: the lines under it move (after the layout is healed, as in command())
            }
            commitUserEdit()
        }
    }

    init {
        setEditableFactory(object : Editable.Factory() {
            // a debug build (and the unit tests) refuse a misuse of `quietly`, a release build lets the version grow
            override fun newEditable(source: CharSequence): Editable =
                EngineEditable(source, strict = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
                    .also { it.layoutSource = { layout } }
        })
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        background = null
        gravity = Gravity.TOP or Gravity.START
        editKeyListener = keyListener
        applyViewStyle()
        hidePlatformCaret()
        addTextChangedListener(watcher)
        ViewCompat.setAccessibilityDelegate(this, a11y)
        ViewCompat.setOnReceiveContentListener(this, arrayOf("image/*"), receiveImages)
        ready = true
    }

    // ------------------------------------------------------------------ load and emit (§6.9)

    /**
     * The Markdown the note holds, from the first load and from every later update from outside. Equal to what was last loaded or
     * emitted, or equal to the previous incoming value: ignored (the echo of our own emit, a repeat). A user edit not emitted yet: skipped, the pending emit reconciles. Otherwise the text
     * is rebuilt, the selection kept by offset, the history cleared. Never emits. The live document is not compared with [markdown]:
     * a legacy note in a non-canonical form would never match.
     */
    fun setMarkdown(markdown: String) {
        // the host calls this on every recomposition with whatever value the note holds: only a value that is new is an update. The old value
        // coming again (the note has not caught up with our emit yet) must not roll the text back.
        if (markdown == lastIncoming) return
        lastIncoming = markdown
        if (markdown == lastLoadedMarkdown) return
        onBeforeExternalUpdate?.invoke() // a cell edit that waits for its pause becomes a pending user edit now: it wins over this value (§6.9)
        if (hasPendingUserEdit) { skippedIncoming = markdown; return } // the pending emit reconciles; if it has nothing to say, this value is applied then
        val s = selectionStart.coerceAtLeast(0)
        val t = selectionEnd.coerceAtLeast(0)
        rebuild(NoteMarkdown.parse(markdown))
        setSelection(s.coerceAtMost(text?.length ?: 0), t.coerceAtMost(text?.length ?: 0))
        history.clear()
        typing.reset()
        lastLoadedMarkdown = markdown
        known(markdown)
        skippedIncoming = null
        a11y.invalidateRoot()
        notifyFormatState()
    }

    /** The Markdown of the document as it is now. */
    fun markdown(): String {
        val t = text ?: return ""
        return currentMarkdown(t)
    }

    /** The Markdown of [e], serialized again only after the document changed (a history step and an emit would each walk a long note). */
    private fun currentMarkdown(e: Editable): String {
        val en = e as? EngineEditable ?: return NoteMarkdown.serialize(DocBinder.read(e))
        val c = markdownCache
        if (c != null && c.editable === en && c.version == en.version) return c.markdown
        val md = NoteMarkdown.serialize(DocBinder.read(e))
        markdownCache = MarkdownCache(en, en.version, md)
        return md
    }

    private class MarkdownCache(val editable: EngineEditable, val version: Int, val markdown: String)

    private var markdownCache: MarkdownCache? = null

    /**
     * The debounce fired. A light copy of the document is taken here (it costs a fraction of the serialization), the Markdown is written from it on
     * [emitExecutor], and the result comes back to the main thread: if the note is still the one that was copied, it is cached and emitted (§6.9: the
     * same Markdown, the same moment of the contract); if the user went on, a newer debounce has been started and this result is dropped.
     */
    private fun emitDebounced() {
        if (!hasPendingUserEdit) return
        val t = text as? EngineEditable
        val c = markdownCache
        if (t == null || (c != null && c.editable === t && c.version == t.version)) { flushPendingEdit(); return }
        val token = ++emitToken
        val version = t.version
        val copy = SpannableStringBuilder(t)
        emitExecutor.execute {
            val md = NoteMarkdown.serialize(DocBinder.read(copy))
            emitHandler.post { deliverEmit(token, t, version, md) }
        }
    }

    private fun deliverEmit(token: Int, t: EngineEditable, version: Int, md: String) {
        if (disposed || token != emitToken) return
        if (text !== t || t.version != version) { // the note changed while the Markdown was written: write it again after a pause
            if (hasPendingUserEdit) { emitHandler.removeCallbacks(emitRunnable); emitHandler.postDelayed(emitRunnable, EMIT_DEBOUNCE_MS) }
            return
        }
        markdownCache = MarkdownCache(t, version, md)
        flushPendingEdit()
    }

    /** Emits a pending user edit now (leaving the screen, saving). */
    fun flushPendingEdit() {
        emitHandler.removeCallbacks(emitRunnable)
        emitToken++ // a Markdown that is being written in the background is not needed any more
        if (!hasPendingUserEdit) return
        hasPendingUserEdit = false
        val md = markdown()
        if (md == lastLoadedMarkdown) {
            // edited and put back: nothing to say. A value from outside that came while the edit was pending is the news then: apply it (§6.9), unless it
            // is one this editor has loaded or emitted already (the stale value of a recomposition that has not caught up).
            val skipped = skippedIncoming
            skippedIncoming = null
            if (skipped != null && skipped != md && skipped !in knownValues) { lastIncoming = null; setMarkdown(skipped) }
            return
        }
        lastLoadedMarkdown = md
        known(md)
        skippedIncoming = null // the edit goes out: the owner of the note takes it, a value that was skipped behind it is older
        onMarkdownChange?.invoke(md)
    }

    /** Markdown values this editor has loaded or emitted (the last 32): what comes back as a stale value is not news. */
    private val knownValues = LinkedHashSet<String>()
    private fun known(md: String) { knownValues.remove(md); knownValues.add(md); if (knownValues.size > 32) knownValues.remove(knownValues.first()) }
    private var skippedIncoming: String? = null

    /** The host composable leaves: a pending user edit is emitted, nothing else is; no callback fires after this. */
    fun dispose() {
        menu?.finish()
        flushPendingEdit()
        disposed = true
        images.cancelAll()
        cards.cancelAll()
        emitHandler.removeCallbacksAndMessages(null)
        onImageSelectionChanged = null
        onImageCommitted = null
        onMarkdownChange = null
        onFormatStateChanged = null
        onBeforeExternalUpdate = null
        onOpenLink = null
    }

    private fun commitUserEdit() {
        hasPendingUserEdit = true
        emitHandler.removeCallbacks(emitRunnable)
        emitHandler.postDelayed(emitRunnable, EMIT_DEBOUNCE_MS)
        a11y.invalidateRoot()
        notifyFormatState()
    }

    /** Replaces the whole text with [doc]; the engine's spans, the width of the objects and the IME state follow. */
    private fun rebuild(doc: app.tessera.core.text.notedoc.NoteDoc) {
        images.carryOver(text)
        cards.carryOver(text)
        guard {
            setText(DocBinder.build(doc, editorStyle), TextView.BufferType.EDITABLE)
            text?.let { AutoLinks.refresh(it, 0, it.length, editorStyle) }
        }
        applyObjectWidth()
    }

    // ------------------------------------------------------------------ state for the panel

    fun formatState(): FormatState {
        val t = text ?: return FormatState.Empty
        return FormatState.of(t, selFrom, selTo, typing)
            .copy(canUndo = history.canUndo, canRedo = history.canRedo)
    }

    // The selection in text order: one made backwards (Shift+Left, TalkBack) has its start after its end, and the rules take start ≤ end.
    private val selFrom get() = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
    private val selTo get() = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)

    private fun notifyFormatState() {
        val cb = onFormatStateChanged ?: return
        if (!ready || guarded) return
        val fs = formatState()
        if (fs != lastFormatState) {
            lastFormatState = fs
            cb(fs)
        }
    }

    // ------------------------------------------------------------------ commands (the panel, the keys)

    fun toggleKind(kind: ParagraphKind) { command { e, s, t -> rules.toggleKind(e, s, t, kind) } }

    /** A selection: the mark over it. A caret: the mark of the text typed next (not an edit of the document). */
    fun toggleMark(mark: Mark) {
        if (!editable) return
        val s = selFrom
        val t = selTo
        if (s == t) {
            typing.toggle(text ?: return, s, mark)
            lastFormatState = null
            notifyFormatState()
        } else {
            command { e, a, b -> rules.toggleMark(e, a, b, mark) }
        }
    }

    fun applyHighlight(color: HighlightColor?) {
        if (!editable) return
        val s = selFrom
        val t = selTo
        if (s == t) {
            typing.setHighlight(text ?: return, s, color)
            lastFormatState = null
            notifyFormatState()
        } else {
            command { e, a, b -> rules.applyHighlight(e, a, b, color) }
        }
    }

    /** The link dialog's "Save" (link spec §4.4): [url] is canonical (`normalizeLinkUrl`). One history step. */
    fun applyLink(url: String) { command(range = linkRange()) { e, s, t -> rules.applyLink(e, s, t, url) } }

    /** The link dialog's "Remove": with a selection the links it overlaps go, whole; with a caret the link whose address the dialog shows. One history step. */
    fun removeLink() { command(range = linkRange()) { e, s, t -> rules.removeLinks(e, s, t) } }

    private class LinkTarget(val start: Int, val end: Int, val version: Int?, val keyboard: Boolean)
    private var linkTarget: LinkTarget? = null

    /**
     * The link button was pressed (link spec §4.4): the selection or caret now, and the version of the text. The focus goes to the dialog's field and the
     * platform's selection panel closes and collapses the selection, so [applyLink] / [removeLink] work on this target while the text is the same.
     */
    fun beginLink() {
        val e = text ?: return
        linkTarget = LinkTarget(selFrom, selTo, versionOf(e), isFocused && imeShown())
        // The platform's selection panel (Cut / Copy / Paste) and its handles are windows above the dialog: its "Cut" would cut the word behind it. The
        // target is kept, the selection may collapse. (The editor's own "Paste / Select all" menu is `dismissTextMenu`.)
        platformMode?.finish()
    }

    fun hideSelectionPanel() {
        val from = selectionStart
        val to = selectionEnd
        val mode = platformMode ?: return
        mode.finish()
        if (selectionStart != from || selectionEnd != to) setSelection(from, to)
    }

    /** The platform's selection or insertion ActionMode while one is shown ([platformModes]); `null` otherwise. */
    private var platformMode: ActionMode? = null

    /** Remembers the mode and changes nothing in it: `true` from `onCreate` keeps the default menu, `false` elsewhere leaves the items to the platform. */
    private val platformModes = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean { platformMode = mode; return true }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean = false
        override fun onDestroyActionMode(mode: ActionMode) { if (platformMode === mode) platformMode = null }
    }

    init { // after the declarations above: an initializer runs in the order of the class body
        customSelectionActionModeCallback = platformModes
        customInsertionActionModeCallback = platformModes
    }

    private fun linkRange(): Sel? {
        val tg = linkTarget ?: return null
        val e = text ?: return null
        return if (tg.version == versionOf(e) && tg.end <= e.length) Sel(tg.start, tg.end) else null
    }

    /** The dialog is over: the focus comes back to the editor, and the keyboard if it was up when the button was pressed. */
    fun endLink() {
        val keyboard = linkTarget?.keyboard == true
        linkTarget = null
        if (!editable || disposed) return
        emitHandler.post { // not View.post: that waits for a window
            if (disposed) return@post
            requestFocus()
            if (keyboard) (context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(this, 0)
        }
    }

    fun indent() { command { e, s, t -> rules.changeLevel(e, s, t, +1) } }
    fun outdent() { command { e, s, t -> rules.changeLevel(e, s, t, -1) } }
    fun insertHorizontalRule() { command { e, s, t -> rules.insertHorizontalRule(e, s, t) } }

    /** [block] as a paragraph of its own after the caret's (phase 2 §2). A selection is deleted first. */
    fun insertObject(block: NoteBlock) { command { e, s, t -> rules.insertObject(e, s, t, block) } }

    /** An empty 2×2 table as a paragraph of its own after the caret's (phase 2 §4). */
    fun insertTable() = insertObject(NoteBlock.Table(TableGrid.empty(columns = 2, rows = 2)))

    /**
     * The table of the paragraph [ps] gets [grid] (a cell committed, a row added): one history step, the selection stays where it was (the table is
     * not selected by an edit of its cell). `false` when nothing changed.
     */
    fun replaceTable(ps: Int, grid: TableGrid): Boolean {
        val old = (tableSpanAt(ps)?.block as? NoteBlock.Table)?.grid ?: return false
        if (old == grid) return false
        return command { e, s, t -> if (rules.replaceObject(e, ps, NoteBlock.Table(grid)) != null) Sel(s, t) else null }
    }

    /** The object of the paragraph [ps] goes, its paragraph with it (the table's delete button): one step. */
    fun deleteObjectAt(ps: Int): Boolean = command { e, _, _ -> rules.forwardDelete(e, ps, ps + 1) }

    /** The table of the paragraph [ps] swaps places with the paragraph before it ([delta] −1) or after it (+1): one step. */
    fun moveTable(ps: Int, delta: Int): Boolean = command { e, _, _ -> rules.moveObject(e, ps, delta) }

    /** Whether [moveTable] with [delta] has somewhere to go (the bar's up and down buttons). */
    fun canMoveTable(ps: Int, delta: Int): Boolean { val e = text ?: return false; return editable && rules.canMoveObject(e, ps, delta) }

    /** The caret goes to the paragraph after the table at [ps] (Enter in its last cell) and the editor takes the focus and the keyboard. */
    fun focusAfterTable(ps: Int) {
        val e = text ?: return
        if (!editable || ps !in 0 until e.length) return
        val next = (paragraphEnd(e, ps) + 1).coerceAtMost(e.length)
        requestFocus()
        setSelection(next)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    private fun tableSpanAt(ps: Int): ObjectSpan? {
        val t = text ?: return null
        if (ps !in 0 until t.length) return null
        return t.getSpans(ps, ps + 1, ObjectSpan::class.java).firstOrNull { t.getSpanStart(it) == ps && it.block is NoteBlock.Table }
    }

    /**
     * The overlay of the [index]-th table (document order) measured [heightPx]: the span reserves that much from now on (the same layout pass: the
     * overlay and the text under it never disagree for a frame). Remembered for the grid, so a table that is rebuilt starts at its height.
     */
    internal fun reportTableHeight(index: Int, heightPx: Int) {
        val t = text as? EngineEditable ?: return
        if (disposed || heightPx <= 0) return
        val span = t.getSpans(0, t.length, ObjectSpan::class.java).filter { it.block is NoteBlock.Table }.sortedBy { t.getSpanStart(it) }.getOrNull(index) ?: return
        tableHeights.put((span.block as NoteBlock.Table).grid, heightPx)
        if (span.tableHeightPx == heightPx) return
        span.tableHeightPx = heightPx
        deliverImage(span)
    }

    private val tableHeights = android.util.LruCache<TableGrid, Int>(32)

    /** What a table takes before its overlay has measured it: the height this grid had, else 40dp for each line and the overlay's padding. */
    private fun plannedTableHeight(grid: TableGrid): Int =
        tableHeights.get(grid) ?: (((grid.rowCount + 1) * 32 + 8) * resources.displayMetrics.density).toInt()

    /** The image `tessera-img://<imageId>` at the caret, once the host has stored it. */
    fun insertImage(imageId: String) = insertObject(NoteBlock.Image("tessera-img://$imageId"))

    /** The image of the paragraph [ps] gets [src] (a resize, a rotation): one history step; the old picture stays on screen until the new one comes. */
    fun replaceImageSrc(ps: Int, src: String, expected: String? = null) {
        val current = (imageSpanAt(ps)?.block as? NoteBlock.Image)?.src ?: return
        if (expected != null && current != expected) return // the handles are of an image that is not here any more: they must not touch what stands there now
        if (current == src) { previewImageWidth(ps, null); return }
        command { e, _, _ -> rules.replaceObject(e, ps, NoteBlock.Image(src)) }
    }

    /** While a handle is dragged: the image of [ps] is shown at [percent] of its width (`null` ends the preview). Not an edit. */
    fun previewImageWidth(ps: Int, percent: Int?) {
        val span = imageSpanAt(ps) ?: return
        val st = span.image ?: return
        if (st.previewPercent == percent) return
        st.previewPercent = percent
        deliverImage(span)
    }

    private fun imageSpanAt(ps: Int): ObjectSpan? {
        val t = text ?: return null
        if (ps !in 0 until t.length) return null
        return t.getSpans(ps, ps + 1, ObjectSpan::class.java).firstOrNull { t.getSpanStart(it) == ps && it.block is NoteBlock.Image }
    }

    /** The span was changed in size or picture: the layout measures it again; nothing of the document changed. */
    private fun deliverImage(span: ObjectSpan) {
        val t = text as? EngineEditable ?: return
        if (disposed) return
        val s = t.getSpanStart(span)
        if (s < 0) return
        val heightBefore = layout?.height
        val linesBefore = layout?.lineCount
        guard {
            t.quietly { t.setSpan(span, s, t.getSpanEnd(span), t.getSpanFlags(span)) }
            // a table that grew (a cell wrapped, a row added), a resize preview, a picture that came in another size: the lines below moved, but a block
            // of the text that was recorded keeps its old place on a hardware canvas (see repaintBelow); the marker is no engine span, so no version change
            repaintBelow(s, heightBefore, linesBefore)
        }
        a11y.invalidateRoot()
        invalidate()
    }

    fun undo() { travel { cur -> history.undo(cur) } }
    fun redo() { travel { cur -> history.redo(cur) } }

    private fun travel(pick: (Snapshot) -> Snapshot?) {
        val e = text ?: return
        if (!editable) return
        val target = pick(snapshot(e)) ?: return
        rebuild(NoteMarkdown.parse(target.markdown))
        val len = text?.length ?: 0
        setSelection(target.selStart.coerceAtMost(len), target.selEnd.coerceAtMost(len))
        typing.reset()
        commitUserEdit() // an undo is a user edit: it goes out
    }

    internal fun performEnter(): Boolean {
        if (!editable) return false
        command { e, s, t -> rules.enter(e, s, t) }
        return true
    }

    /**
     * Backspace at [at] (default: the caret). An IME with a composing region deletes before the start of the region, not before the
     * caret ([TesseraInputConnection]): [at] is then the start of the region and the caret keeps its place relative to the text after it.
     */
    internal fun performBackspace(at: Int = -1): Boolean {
        if (!editable) return false
        val e = text ?: return false
        val s = selFrom
        val t = selTo
        val pos = if (at >= 0) at.coerceAtMost(e.length) else s
        val ps = paragraphStart(e, pos)
        if ((at >= 0 || s == t) && pos > contentStart(e, ps) && !isObjectParagraph(e, ps)) {
            // a character of the paragraph: it belongs to the typing run, as it would through the IME
            history.typing(now()) { snapshot(e, s, t) }
            guard {
                val len = e.length
                val r = rules.backspace(e, pos, pos)
                if (at >= 0 && at != s) { // the caret was after the composing text: it moves back by what went
                    val d = len - e.length
                    setSelection((s - d).coerceIn(0, e.length), (t - d).coerceIn(0, e.length))
                } else {
                    setSelection(r.start.coerceAtMost(e.length), r.end.coerceAtMost(e.length))
                }
                AutoLinks.refresh(e, (pos - 1).coerceAtLeast(0), pos, editorStyle)
            }
            commitUserEdit()
        } else {
            val afterSelectedObject = caretAfterSelectedObject(pos)
            command(at = if (at >= 0) at else null) { ed, a, b -> rules.backspace(ed, a, b, afterSelectedObject) }
        }
        return true
    }

    /** Delete over an object: it is selected (the caret before it) or deleted (it is selected). `true` when the rule handled the key, edit or not. */
    private fun performForwardDelete(): Boolean {
        var handled = false
        command { e, s, t -> rules.forwardDelete(e, s, t)?.also { handled = true } }
        return handled
    }

    /** Delete with the caret at the end of the text deletes nothing; the platform's key listener does not take that well (a range before 0). */
    private fun atEndOfText() = selectionStart == selectionEnd && selectionEnd == length()

    internal fun hasCollapsedSelection() = selectionStart == selectionEnd

    /** The caret right after the sentinel of an empty last paragraph is the start of that paragraph (autocapitalization, §6.1). */
    internal fun capsModeAfterSentinel(reqModes: Int): Int? {
        val e = text ?: return null
        val s = selectionStart
        if (s <= 0 || s != selectionEnd) return null
        val ps = paragraphStart(e, s)
        return if (s > ps && contentStart(e, ps) == s) TextUtils.getCapsMode(e, ps, reqModes) else null
    }

    internal fun toggleCheckAt(ps: Int): Boolean {
        if (!editable) return false
        return command { e, s, t -> if (rules.toggleChecked(e, ps)) Sel(s, t) else null }
    }

    /**
     * Runs [op] over the selection under the guard as one history step. [op] returns the new selection, or `null` for a command that
     * did nothing. Whatever changed the document (text, a kind, a mark, a check mark) is a user edit. True when something changed.
     */
    private fun command(at: Int? = null, range: Sel? = null, op: (Editable, Int, Int) -> Sel?): Boolean {
        val e = text ?: return false
        if (!editable) return false
        val s = range?.start ?: at ?: selFrom
        val t = range?.end ?: at ?: selTo
        val before = snapshot(e, s, t)
        val v0 = versionOf(e)
        val heightBefore = layout?.height
        val linesBefore = layout?.lineCount
        val lengthBefore = e.length
        var sel: Sel? = null
        guard {
            inCommand = true
            try { sel = op(e, s, t) } finally { inCommand = false }
            AutoLinks.refresh(e, minOf(s, t), maxOf(s, t) + (e.length - lengthBefore), editorStyle) // what the command touched, shifted by what it added
            applyObjectWidth()
            healLayout()
            repaintBelow(paragraphStart(e, minOf(s, t).coerceIn(0, e.length)), heightBefore, linesBefore)
        }
        sel?.let { setSelection(it.start.coerceAtMost(e.length), it.end.coerceAtMost(e.length)) }
        val changed = sel != null && changedSince(e, v0)
        if (changed) {
            history.step(before)
            commitUserEdit()
        } else {
            notifyFormatState()
        }
        return changed
    }

    /**
     * The state of the note for the history. When the Markdown of the current version is known it is the snapshot; otherwise the snapshot is a light
     * copy of the document and the Markdown is written when a step is used (undo, redo): taking it costs nothing like a serialization of the note.
     */
    private fun snapshot(e: Editable, s: Int = selectionStart.coerceAtLeast(0), t: Int = selectionEnd.coerceAtLeast(0)): Snapshot {
        val en = e as? EngineEditable
        val c = markdownCache
        if (en != null && c != null && c.editable === en && c.version == en.version) return Snapshot(c.markdown, s, t)
        val copy = SpannableStringBuilder(e)
        return Snapshot.lazy(s, t) { NoteMarkdown.serialize(DocBinder.read(copy)) }
    }

    /** Did [op] change the document since [version] (text or the spans of the engine)? */
    private fun changedSince(e: Editable, version: Int?) = version == null || (e as? EngineEditable)?.version != version
    private fun versionOf(e: Editable) = (e as? EngineEditable)?.version

    private fun now() = SystemClock.uptimeMillis()

    // ------------------------------------------------------------------ images from the keyboard and the clipboard

    /** The keyboard's grant on the URI, which it hands over in the extras of the content; it is released when the bytes are copied. */
    private fun keyboardGrant(content: ContentInfoCompat): androidx.core.view.inputmethod.InputContentInfoCompat? =
        runCatching {
            val info = content.extras?.getParcelable<android.view.inputmethod.InputContentInfo>("androidx.core.view.extra.INPUT_CONTENT_INFO")
            info?.let { androidx.core.view.inputmethod.InputContentInfoCompat.wrap(it) }
        }.getOrNull()

    private fun copyToCache(source: android.net.Uri): File? =
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "clip-${UUID.randomUUID()}")
            val copied = context.contentResolver.openInputStream(source)?.use { input -> file.outputStream().use { input.copyTo(it) }; true } ?: false
            if (copied) file else null
        } catch (_: Exception) {
            null
        }

    // ------------------------------------------------------------------ keys

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_BACK) userActed()
        if (ready && editable) {
            val plain = !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
            when (keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (plain) return performEnter()
                KeyEvent.KEYCODE_DEL -> if (plain) return performBackspace()
                KeyEvent.KEYCODE_FORWARD_DEL -> if (plain && (performForwardDelete() || atEndOfText())) return true
                KeyEvent.KEYCODE_TAB -> if (plain && indentByKey(if (event.isShiftPressed) -1 else +1)) return true
            }
            if (handleShortcut(keyCode, event)) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Ctrl+B/I/U/Z go through `onKeyShortcut` on a device, before `onKeyDown`; TextView would take Ctrl+Z for its own undo stack. */
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (ready && editable && handleShortcut(keyCode, event)) return true
        return super.onKeyShortcut(keyCode, event)
    }

    private fun handleShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (!(event.isCtrlPressed || event.isMetaPressed) || event.isAltPressed) return false
        when (keyCode) {
            KeyEvent.KEYCODE_B -> toggleMark(Mark.Bold)
            KeyEvent.KEYCODE_I -> toggleMark(Mark.Italic)
            KeyEvent.KEYCODE_U -> toggleMark(Mark.Underline)
            KeyEvent.KEYCODE_Z -> if (event.isShiftPressed) redo() else undo()
            else -> return false
        }
        return true
    }

    /** Tab / Shift+Tab move list items; on anything else the key keeps its default (focus). */
    private fun indentByKey(delta: Int): Boolean {
        val e = text ?: return false
        val touchesList = touchedParagraphs(e, selFrom, selTo).any { kindOf(e, it) is ParagraphKind.ListItem }
        if (!touchesList) return false
        command { ed, s, t -> rules.changeLevel(ed, s, t, delta) }
        return true
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs)?.let { TesseraInputConnection(it, this) }

    // ------------------------------------------------------------------ clipboard (§6.8)

    override fun onTextContextMenuItem(id: Int): Boolean {
        when (id) {
            android.R.id.undo -> if (editable) undo()
            android.R.id.redo -> if (editable) redo()
            android.R.id.copy -> copySelection()
            android.R.id.cut -> if (editable) cutSelection()
            android.R.id.paste -> if (editable) paste(plainOnly = false)
            android.R.id.pasteAsPlainText -> if (editable) paste(plainOnly = true) // Ctrl+Shift+V: never the fragment
            else -> return super.onTextContextMenuItem(id)
        }
        return true
    }

    private fun copySelection(): Boolean {
        val e = text ?: return false
        val s = selectionStart
        val t = selectionEnd
        if (!ClipboardBridge.copy(context, e, minOf(s, t), maxOf(s, t))) return false
        setSelection(maxOf(s, t)) // as TextView does: the selection is done with
        return true
    }

    private fun cutSelection() {
        val s = selectionStart
        val t = selectionEnd
        if (s == t) return
        if (ClipboardBridge.copy(context, text ?: return, minOf(s, t), maxOf(s, t))) command { e, a, b -> rules.backspace(e, a, b) }
    }

    private fun paste(plainOnly: Boolean) {
        val fragment = if (plainOnly) null else ClipboardBridge.fragment(context)
        if (fragment != null) {
            command { e, s, t -> rules.insertDoc(e, s, t, fragment) }
            return
        }
        val e = text ?: return
        if (!plainOnly && pasteAsCard(e)) return
        val before = snapshot(e)
        val v0 = versionOf(e)
        pasting = true
        inCommand = true
        try { super.onTextContextMenuItem(android.R.id.pasteAsPlainText) } finally { pasting = false; inCommand = false }
        if (changedSince(e, v0)) {
            history.step(before)
            notifyFormatState() // the watcher notified before the step: canUndo / canRedo were stale
        }
    }

    /**
     * A web address alone on the clipboard, pasted into an empty Body line with no selection, is a link card (link spec §4.6). Only here: "Paste as plain
     * text" and the text an IME commits are text, or a typed address would turn into a card. `true` when it was taken.
     */
    private fun pasteAsCard(e: Editable): Boolean {
        if (selFrom != selTo) return false
        val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 } ?: return false
        val url = app.tessera.core.text.singleUrlOrNull(clip.getItemAt(0).coerceToText(context).toString()) ?: return false
        val ps = paragraphStart(e, selFrom)
        if (kindOf(e, ps) != ParagraphKind.Body || isObjectParagraph(e, ps) || contentStart(e, ps) != paragraphEnd(e, ps)) return false
        insertObject(NoteBlock.LinkCard(url))
        return true
    }

    /**
     * Only an image is taken by a drop (to [onImageCommitted], as from the keyboard). With the platform cursor hidden ([hidePlatformCaret]) TextView
     * hands a drop to View's default: a plain-text replace of the selection, not a move — a fragment dragged inside the note lost its objects,
     * marks and kinds and moved nothing. A text drag is refused, so a drag of a selection drops nowhere here.
     */
    override fun onDragEvent(event: android.view.DragEvent): Boolean =
        if (event.action == android.view.DragEvent.ACTION_DRAG_STARTED && event.clipDescription?.hasMimeType("image/*") != true) false
        else super.onDragEvent(event)

    // ------------------------------------------------------------------ check boxes (§6.10)

    internal fun checkboxZones(): List<CheckboxZone> {
        val l = layout ?: return emptyList()
        val t = text ?: return emptyList()
        if (t.isEmpty()) return emptyList()
        val minPx = (MIN_TOUCH_DP * resources.displayMetrics.density).toInt()
        val offY = totalPaddingTop - scrollY
        val firstLine = l.getLineForVertical((-offY - minPx).coerceAtLeast(0))
        val lastLine = l.getLineForVertical((height - offY + minPx).coerceAtLeast(0))
        val visible = Rect(0, 0, width, height)
        val out = ArrayList<CheckboxZone>()
        for (line in firstLine..lastLine) {
            val ps = l.getLineStart(line)
            if (ps > 0 && t[ps - 1] != '\n') continue // the marker is on the first line of the item
            val span = blockSpanAt(t, ps) as? ListItemSpan ?: continue
            if (span.kind.type != ListType.Check) continue
            val fm = paint.fontMetrics
            val cy = (l.getLineBaseline(line) + ((fm.ascent + fm.descent) / 2).toInt()) + offY // the middle of the text line, not of its margins
            val h = maxOf(l.getLineBottom(line) - l.getLineTop(line), minPx)
            val left = totalPaddingLeft - scrollX
            val rect = Rect(left, cy - h / 2, left + span.getLeadingMargin(true), cy + (h + 1) / 2) // the width of the marker area; the text after it is a caret place
            if (!Rect.intersects(rect, visible)) continue
            out += CheckboxZone(ps, rect, span.kind.checked, t.subSequence(contentStart(t, ps), paragraphEnd(t, ps)).toString())
        }
        return out
    }

    /** The zone [x], [y] (in the view) is in; of overlapping ones the item whose line is nearest. */
    internal fun checkboxZoneAt(x: Float, y: Float): CheckboxZone? =
        checkboxZones().filter { it.rect.contains(x.toInt(), y.toInt()) }.minByOrNull { abs(it.rect.centerY() - y) }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        userActed()
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            tracker.clear()
            caughtFling = flingVelocity != 0f
            stopFling()
            scrollYAtDown = scrollY
            flingDownY = event.y
        }
        tracker.addMovement(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && caughtFling && abs(event.y - flingDownY) <= touchSlop) {
            // a touch that stopped a moving fling is not a tap: no caret, no keyboard
            caughtFling = false
            downOutside = null; downCardPs = -1; outsideLongPress = false; outsideMoved = false // the gesture is over: a TalkBack long click must not read it
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            super.onTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        val selectionBefore = selectionStart.toLong() shl 32 or selectionEnd.toLong()
        touching = true
        val handled = try { handleTouch(event) } finally { touching = false }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (caughtFling) { tapTarget = null; imageTapTarget = null; tableTapTarget = null } // downOutside stays: performLongClick ignores a touch that caught a fling
            // after the DOWN is handled: a touch that focuses the editor puts the caret under the finger right there, and that is not a selection drag
            selectionAtDown = selectionStart.toLong() shl 32 or selectionEnd.toLong()
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> {
                caughtFling = false
                downOutside = null
                downCardPs = -1
                outsideLongPress = false
                outsideMoved = false
                val moved = abs(scrollY - scrollYAtDown) > touchSlop
                val sameSelection = selectionAtDown == selectionBefore // as the drag left it: the lift itself may put the caret down
                tracker.computeCurrentVelocity(1000, viewConfig.scaledMaximumFlingVelocity.toFloat())
                val v = -tracker.yVelocity
                // only a scroll drag flings: a drag that selected text (or moved a handle) leaves the view where it is
                if (moved && sameSelection && abs(v) >= viewConfig.scaledMinimumFlingVelocity) startFling(v)
                tracker.recycle(); velocityTracker = null
            }
            MotionEvent.ACTION_CANCEL -> { caughtFling = false; downOutside = null; downCardPs = -1; outsideLongPress = false; outsideMoved = false; tracker.recycle(); velocityTracker = null }
        }
        return handled
    }

    private fun startFling(velocity: Float) {
        flingVelocity = velocity
        flingY = scrollY.toFloat()
        flingLastMs = AnimationUtils.currentAnimationTimeMillis()
        postOnAnimation(flingStep)
    }

    private fun stopFling() {
        if (flingVelocity == 0f) return
        flingVelocity = 0f
        removeCallbacks(flingStep)
    }

    private fun stepFling() {
        val l = layout
        if (flingVelocity == 0f || l == null) { stopFling(); return }
        val now = AnimationUtils.currentAnimationTimeMillis()
        val dt = (now - flingLastMs).coerceIn(1L, 50L)
        flingLastMs = now
        flingY += flingVelocity * dt / 1000f
        flingVelocity *= FLING_DECAY_PER_MS.pow(dt.toFloat())
        // The range is what Touch.onTouchEvent clamps a drag to (Touch.scrollTo itself does not clamp y): padding and the
        // glass bar's inset are part of the total padding. Reaching either end ends the fling.
        val max = (l.height - (height - totalPaddingTop - totalPaddingBottom)).coerceAtLeast(0)
        val atEdge = flingY <= 0f || flingY >= max
        flingY = flingY.coerceIn(0f, max.toFloat())
        android.text.method.Touch.scrollTo(this, l, scrollX, flingY.roundToInt())
        awakenScrollBars()
        if (atEdge || abs(flingVelocity) < FLING_STOP_VELOCITY) stopFling() else postOnAnimation(flingStep)
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        if (ready) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    menu?.finish()
                    outsideLongPress = false
                    outsideMoved = false
                    downX = event.x
                    downY = event.y
                    downOutside = null
                    if (!editable) downOutside = outsideAt(event.x, event.y) // no targets for a viewer
                    val card = cardZones().firstOrNull { it.rect.contains(event.x.toInt(), event.y.toInt()) }
                    downCardPs = card?.ps ?: -1
                    linkTap = card?.url ?: linkUrlAt(event.x, event.y)
                    // a tap opens a link only when nobody is typing: the editor is not in focus with the keyboard up (link spec §4.3)
                    // typing: the editor in focus with the keyboard up or a physical one attached; a mouse click there is typing too
                    val mouse = event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
                    // a card has no text for a caret: its tap opens it in every mode
                    linkTapOpens = linkTap != null && (card != null || !(editable && isFocused && (imeShown() || hardKeyboard() || mouse)))
                }
                MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) { outsideMoved = true; linkTap = null } // the decision holds to the end of the gesture (§3.2)
                MotionEvent.ACTION_CANCEL -> linkTap = null
                MotionEvent.ACTION_UP -> if (outsideLongPress) { // the long press has put the caret and the menu: the platform must not see the lift
                    cancelToPlatform(event)
                    return true
                }
            }
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                val url = linkTap
                linkTap = null
                if (url != null && linkTapOpens && event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()) {
                    // a tap on a link in the view mode: it opens, no caret, no keyboard, no double opening by the platform
                    tapTarget = null; imageTapTarget = null; tableTapTarget = null
                    cancelToPlatform(event)
                    openLink(url)
                    return true
                }
            }
        }
        if (ready && editable) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    tapTarget = checkboxZoneAt(event.x, event.y)?.ps
                    imageTapTarget = if (tapTarget == null) imageZones().firstOrNull { it.rect.contains(event.x.toInt(), event.y.toInt()) }?.ps else null
                    // what reaches the editor on a table's line is its margin (the overlay takes the table itself): not a place for the caret
                    tableTapTarget = if (tapTarget == null && imageTapTarget == null) tableLineAt(event.y) else null
                    if (tapTarget == null && imageTapTarget == null && tableTapTarget == null) downOutside = outsideAt(event.x, event.y)
                    longPressMs = ViewConfiguration.getLongPressTimeout().toLong()
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) { tapTarget = null; imageTapTarget = null; tableTapTarget = null }
                MotionEvent.ACTION_CANCEL -> { tapTarget = null; imageTapTarget = null; tableTapTarget = null }
                MotionEvent.ACTION_UP -> {
                    val ps = tapTarget
                    tapTarget = null
                    val image = imageTapTarget
                    imageTapTarget = null
                    val table = tableTapTarget
                    tableTapTarget = null
                    if (table != null && event.eventTime - event.downTime < longPressMs) { // a tap in the margin of a table: the caret goes to the paragraph next to it
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        super.onTouchEvent(cancel)
                        cancel.recycle()
                        caretNextToTable(table, above = event.y < (objectRect(table)?.top ?: 0))
                        return true
                    }
                    if (image != null && event.eventTime - event.downTime < longPressMs) { // a tap on an image selects it: no caret, no keyboard
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        super.onTouchEvent(cancel)
                        cancel.recycle()
                        selectImage(image)
                        return true
                    }
                    if (ps != null && event.eventTime - event.downTime < longPressMs) { // a long press is a selection of the word, not a tap // a tap on a check box: the text under the finger gets no caret, no keyboard
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        super.onTouchEvent(cancel)
                        cancel.recycle()
                        toggleCheckAt(ps)
                        return true
                    }
                    if (downOutside == Outside.BelowText && !outsideMoved && event.eventTime - event.downTime < longPressMs) { // a tap under the last line: the caret goes to the end of the note
                        cancelToPlatform(event)
                        caretAtEndOfNote()
                        return true
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun cancelToPlatform(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.onTouchEvent(cancel)
        cancel.recycle()
    }

    /** The address of the link or bare address under the point [x], [y] (in the view): where its text is on that line, not the nearest character. */
    internal fun linkUrlAt(x: Float, y: Float): String? {
        val l = layout ?: return null
        val t = text ?: return null
        if (t.isEmpty() || outsideAt(x, y) != null) return null
        val lx = x - totalPaddingLeft + scrollX
        val line = l.getLineForVertical((y - totalPaddingTop + scrollY).toInt())
        val ls = l.getLineStart(line)
        val le = l.getLineEnd(line)
        fun hit(start: Int, end: Int): Boolean {
            val from = maxOf(start, ls)
            val to = minOf(end, le)
            if (from >= to) return false
            val a = l.getPrimaryHorizontal(from)
            val b = if (to >= le) l.getLineLeft(line) + l.getLineWidth(line) else l.getPrimaryHorizontal(to)
            return lx >= minOf(a, b) && lx <= maxOf(a, b)
        }
        for (s in t.getSpans(ls, le, MarkSpan::class.java)) {
            val url = (s.mark as? Mark.Link)?.url ?: continue
            if (hit(t.getSpanStart(s), t.getSpanEnd(s))) return url
        }
        for (s in t.getSpans(ls, le, AutoLinkSpan::class.java)) if (hit(t.getSpanStart(s), t.getSpanEnd(s))) return s.url
        return null
    }

    /** [x], [y] in the view; `null` when the point is on the text (or there is no layout). */
    internal fun outsideAt(x: Float, y: Float): Outside? {
        val l = layout ?: return null
        return outsideTextAt(l, x - totalPaddingLeft + scrollX, y - totalPaddingTop + scrollY)
    }

    /**
     * A long press off the text puts the caret there and offers the menu; it selects no word (the platform would: the point is moved to the
     * nearest line). A viewer gets nothing.
     */
    override fun performLongClick(): Boolean {
        if (ready && downCardPs >= 0 && !caughtFling) { // a long press on a link card selects its paragraph: the platform's menu (Cut, Copy) is for it
            val ps = downCardPs
            val t = text
            if (t != null && ps + 1 <= t.length && isObjectParagraph(t, ps)) { // the card may be gone since the touch (a key, an undo)
                if (!isFocused) requestFocus()
                setSelection(ps, ps + 1)
                return super.performLongClick()
            }
            downCardPs = -1
        }
        val out = downOutside
        if (!ready || out == null) return super.performLongClick()
        outsideLongPress = true
        if (!editable || caughtFling) return true // a touch that stopped a fling is not a long press
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) // TextView.performLongClick gives it, and is not called
        touching = true // posted, outside onTouchEvent: the caret it puts down is the finger's all the same, not a Left (onSelectionChanged)
        try {
            when (out) {
                Outside.BelowText -> caretAtEndOfNote()
                is Outside.OffLine -> { requestFocus(); setSelection(out.offset.coerceIn(0, text?.length ?: 0)); showKeyboard() }
            }
        } finally {
            touching = false
        }
        if (isFocused) showPasteMenu() // a note of one object has no caret: nothing to anchor the menu to
        return true
    }

    /** Closes the "Paste / Select all" menu: it is a window of its own, a screen that opens a modal layer over the editor must take it down. */
    fun dismissTextMenu() { menu?.finish() }

    private fun showKeyboard() {
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    /** The caret goes to the end of the last paragraph; when that is an object, next to it (as a tap in a table's margin does). */
    private fun caretAtEndOfNote() {
        val e = text ?: return
        val ps = paragraphStart(e, e.length)
        if (isObjectParagraph(e, ps)) { caretNextToTable(ps, above = false); return }
        requestFocus()
        setSelection(e.length)
        showKeyboard()
    }

    private fun showPasteMenu() {
        val t = text ?: return
        // the description only: reading the clip shows the "pasted from clipboard" toast on API 31+; our own clip is text/plain too
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        val canPaste = clipboard?.hasPrimaryClip() == true && clipboard.primaryClipDescription?.hasMimeType("text/*") == true
        if (!canPaste && t.isEmpty()) return // nothing to offer: the caret and the keyboard stay
        menu?.finish()
        menu = startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, items: Menu): Boolean {
                if (canPaste) items.add(Menu.NONE, android.R.id.paste, 0, android.R.string.paste)
                if (t.isNotEmpty()) items.add(Menu.NONE, android.R.id.selectAll, 1, android.R.string.selectAll)
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    android.R.id.paste -> { mode.finish(); onTextContextMenuItem(android.R.id.paste) }
                    android.R.id.selectAll -> { mode.finish(); selectAllWithHandles() }
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) { if (menu === mode) menu = null }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                val c = caretRect() ?: return super.onGetContentRect(mode, view, outRect)
                outRect.set((c.left - scrollX).toInt(), (c.top - scrollY).toInt(), (c.right - scrollX).toInt() + 1, (c.bottom - scrollY).toInt())
            }
        }, ActionMode.TYPE_FLOATING)
    }

    /** `onTextContextMenuItem(selectAll)` only paints the highlight; the accessibility action makes TextView start its own selection mode (handles, Copy). */
    private fun selectAllWithHandles() {
        performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text?.length ?: 0)
        })
    }

    /** The table paragraph whose line is at [y] (view coordinates), else `null`. */
    private fun tableLineAt(y: Float): Int? {
        val l = layout ?: return null
        val ly = (y - totalPaddingTop + scrollY).toInt()
        if (ly < 0 || ly > l.height) return null
        val ps = l.getLineStart(l.getLineForVertical(ly))
        return if (tableSpanAt(ps) != null) ps else null
    }

    /** A tap above a table puts the caret at the end of the paragraph before it, below it at the start of the one after (the only one there is: at the other side). */
    private fun caretNextToTable(ps: Int, above: Boolean) {
        val e = text ?: return
        val pe = paragraphEnd(e, ps)
        val at = when {
            above && ps > 0 -> ps - 1
            pe < e.length -> pe + 1
            ps > 0 -> ps - 1
            else -> return
        }
        requestFocus()
        setSelection(at)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    /** The image of the paragraph [ps] is the selection; the keyboard goes away (a tap on an image is not a place to type). */
    private fun selectImage(ps: Int) {
        requestFocus() // the hardware keys (Backspace, Delete) reach the selected object
        setSelection(ps, ps + 1)
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean = (ready && a11y.dispatchHoverEvent(event)) || super.dispatchHoverEvent(event)

    // ------------------------------------------------------------------ view

    // A selected object is shown by its own frame (the image's handles): the system highlight of its U+FFFC would paint the margins of the
    // line above and below it. The colour the host set is kept and comes back with any other selection.
    private var userHighlight = 0
    private var highlightOff = false

    override fun setHighlightColor(color: Int) {
        if (!ready) { super.setHighlightColor(color); return }
        userHighlight = color
        super.setHighlightColor(if (highlightOff) android.graphics.Color.TRANSPARENT else color)
    }

    private fun updateHighlight(selStart: Int, selEnd: Int) {
        val t = text ?: return
        val off = selEnd - selStart == 1 && isObjectParagraph(t, selStart)
        if (off == highlightOff) return
        if (!highlightOff) userHighlight = highlightColor
        highlightOff = off
        super.setHighlightColor(if (off) android.graphics.Color.TRANSPARENT else userHighlight)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (!ready) return // the TextView constructor gets here before this class is built
        menu?.finish()
        updateHighlight(minOf(selStart, selEnd), maxOf(selStart, selEnd))
        typing.onSelectionChanged(selStart, selEnd)
        trackSelectedObject(minOf(selStart, selEnd), maxOf(selStart, selEnd))
        val t = text
        val from = lastSelEnd
        lastSelEnd = selEnd
        if (!guarded && t != null && selEnd >= 0) {
            val ps = paragraphStart(t, selEnd)
            val cs = contentStart(t, ps)
            // the end of a selection (a caret) never stands before a sentinel (§6.1): one moved there from after it (Left, Shift+Left, TalkBack) goes
            // on to the end of the paragraph above — sending it back where it came from held the caret there for good; a tap goes after the sentinel
            if (selEnd < cs) {
                val to = if (from == cs && ps > 0 && !touching) ps - 1 else cs
                if (selStart == selEnd) setSelection(to) else setSelection(selStart, to)
            }
        }
        notifyFormatState()
        restartBlink()
    }

    private var lastSelEnd = -1
    private var touching = false // a touch event is being handled: a caret it puts down is a tap's

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        menu?.invalidateContentRect() // the caret moved under the menu: the IME scrolled to it, or a drag after the long press
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        if (ready) restartBlink()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (ready) restartBlink()
    }

    override fun onDetachedFromWindow() {
        menu?.finish()
        stopFling()
        emitHandler.removeCallbacks(blink)
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ caret

    /**
     * The platform caret is as tall as the line, and a line carries the margin of its block (quote padding, the gap above a heading, the
     * padding of a list item) in its height, so the editor draws its own. A cursor that is not visible has no insertion handle (the drop under
     * the caret) either: the platform editor turns that controller off with it. Selection handles do not depend on it.
     */
    private fun hidePlatformCaret() {
        isCursorVisible = false
    }

    private fun caretShown() = ready && !disposed && editable && isFocused && selectionStart >= 0 && selectionStart == selectionEnd

    private fun restartBlink() {
        emitHandler.removeCallbacks(blink)
        caretOn = true
        invalidate()
        if (caretShown()) emitHandler.postDelayed(blink, CARET_BLINK_MS)
    }

    /**
     * The text of [line] without what the block adds around it: from the top of its glyphs (baseline + ascent of the font the caret's
     * neighbour is set in) to their bottom (baseline + descent), in layout coordinates. Margins, paddings and `lineSpacingExtra` are outside.
     */
    internal fun textBand(line: Int): Pair<Int, Int> {
        val l = layout ?: return 0 to 0
        val t = text ?: return l.getLineTop(line) to l.getLineBottom(line)
        val start = l.getLineStart(line)
        val at = if (selectionStart in start..l.getLineEnd(line) && selectionStart > start) selectionStart - 1 else start
        bandPaint.set(paint)
        for (span in t.getSpans(at, minOf(at + 1, t.length), MetricAffectingSpan::class.java)) span.updateMeasureState(bandPaint)
        val baseline = l.getLineBaseline(line)
        val fm = bandPaint.fontMetricsInt
        return (baseline + fm.ascent) to (baseline + fm.descent)
    }

    /** Where the caret is drawn (view content coordinates), `null` when it is not: no focus, a selection, a read-only note. Ignores the blink phase. */
    internal fun caretRect(): RectF? {
        if (!caretShown()) return null
        val l = layout ?: return null
        val sel = selectionStart
        if (sel > (text?.length ?: 0)) return null
        val (top, bottom) = textBand(l.getLineForOffset(sel))
        val w = CARET_WIDTH_DP * resources.displayMetrics.density
        val x = (totalPaddingLeft + l.getPrimaryHorizontal(sel) - 0.5f).coerceIn(0f, (width - w).coerceAtLeast(0f))
        return caretBox.apply { set(x, (totalPaddingTop + top).toFloat(), x + w, (totalPaddingTop + bottom).toFloat()) }
    }

    /**
     * Pixels at the bottom that a panel floats over (the glass format bar). They are real bottom padding — scrolling to the caret and to the
     * end of the note stop above them — but the text is also drawn into them, so it shows (blurred) under the panel: `TextView.onDraw` clips
     * to the padding, so while it runs the padding is reported smaller by this much.
     */
    var bottomInset = 0
        set(value) {
            if (value == field) return
            field = value // not `setPadding`: that drops the layout of the whole note; the inset only moves where the view ends
            requestLayout()
            invalidate()
        }

    var topInset = 0
        set(value) {
            if (value == field) return
            field = value
            requestLayout()
            invalidate()
        }

    override fun getCompoundPaddingTop(): Int = super.getCompoundPaddingTop() + topInset

    private val topStripPath = Path()
    private val topStripPaint = Paint()

    private fun drawUnderTopInset(canvas: Canvas) {
        val l = layout ?: return
        if (topInset == 0 || scrollY == 0 || text.isNullOrEmpty()) return
        canvas.save()
        canvas.clipRect(scrollX.toFloat(), scrollY.toFloat(), (scrollX + width).toFloat(), (scrollY + totalPaddingTop).toFloat())
        canvas.translate(compoundPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        if (selectionStart != selectionEnd && (isFocused || isPressed)) {
            topStripPath.rewind()
            l.getSelectionPath(minOf(selectionStart, selectionEnd), maxOf(selectionStart, selectionEnd), topStripPath)
            topStripPaint.color = highlightColor
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                l.draw(canvas, emptyList(), emptyList(), topStripPath, topStripPaint, 0)
            } else {
                l.draw(canvas, topStripPath, topStripPaint, 0)
            }
        } else {
            l.draw(canvas)
        }
        canvas.restore()
    }

    private var drawingUnderInset = false

    // Everything TextView reads for scrolling (bringPointIntoView, Touch.scrollTo, line hit-tests, the scroll range) goes through the compound /
    // extended / total padding, so the inset is part of it; only `onDraw`, which clips to it, sees the plain padding.
    override fun getCompoundPaddingBottom(): Int = super.getCompoundPaddingBottom() + if (drawingUnderInset) 0 else bottomInset

    override fun onDraw(canvas: Canvas) {
        drawingUnderInset = true
        try {
            super.onDraw(canvas)
        } finally {
            drawingUnderInset = false
        }
        drawUnderTopInset(canvas)
        if (caretOn) caretRect()?.let { canvas.drawRect(it, caretPaint) }
        pushImageSelection()
    }

    /**
     * Where the handles of the selected image go: read after each draw, so the scroll, a new layout and a picture that has arrived are all
     * in it. Told to the host (posted: a draw is no place for it to change its state) only when it differs from what it was told last.
     */
    private fun pushImageSelection() {
        val now = currentImageSelection()
        if (now == lastImageSelection) return
        lastImageSelection = now
        val cb = onImageSelectionChanged ?: return
        emitHandler.post { if (!disposed) cb(now) }
    }

    private fun currentImageSelection(): ImageSelection? {
        if (!editable || !isFocused) return null // an editor that is not in use (the keyboard went, another field has the focus) has no handles
        val s = selectionStart
        if (selectionEnd - s != 1) return null
        val span = imageSpanAt(s) ?: return null
        val rect = objectRect(s) ?: return null
        if (!Rect.intersects(rect, Rect(0, 0, width, height))) return null // scrolled out: no frame over the title bar or the tags
        return ImageSelection(s, (span.block as NoteBlock.Image).src, rect)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (ready) applyObjectWidth() // also when only the padding changed
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (ready) applyObjectWidth()
    }

    /**
     * Objects are as wide as the text area. The width is given to the spans, the pictures are brought up to date ([ImageObjects.sync]), then the
     * spans that changed are set again, quietly (nothing of the document changed), so a live layout measures them anew (the size of a
     * replacement span is cached by the layout).
     */
    private fun applyObjectWidth() {
        val w = (width - totalPaddingLeft - totalPaddingRight).coerceAtLeast(0)
        rules.objectWidthPx = w
        val t = text ?: return
        val spans = t.getSpans(0, t.length, ObjectSpan::class.java)
        val again = ArrayList<ObjectSpan>()
        for (o in spans) if (o.widthPx != w) { o.widthPx = w; again += o }
        for (o in spans) {
            val table = o.block as? NoteBlock.Table ?: continue
            if (o.tableHeightPx == 0) { o.tableHeightPx = plannedTableHeight(table.grid); if (o !in again) again += o }
        }
        for (o in images.sync(t, spans, w)) if (o !in again) again += o
        for (o in cards.sync(t, spans)) if (o !in again) again += o
        if (again.isEmpty()) return
        val reset = { for (o in again) t.setSpan(o, t.getSpanStart(o), t.getSpanEnd(o), t.getSpanFlags(o)) }
        if (t is EngineEditable) t.quietly(reset) else reset()
    }

    /**
     * The layout must end where the text does. A `DynamicLayout` that missed part of a change (seen after a command inserted text in front of an
     * object: the line table kept the old length and the next key crashed in `bringPointIntoView`, fuzz seed 100098; a plain `EditText` shows
     * it under Robolectric too, so the root is in the framework's reflow) is thrown away: a poke at the paragraphs cannot repair a line table that
     * is off, so the view makes a new layout at its next measure. One comparison when it is fine.
     */
    private fun healLayout() {
        val l = layout ?: return
        val t = text ?: return
        if (t.isEmpty() || l.getLineEnd(l.lineCount - 1) == t.length) return
        val padding = includeFontPadding
        includeFontPadding = !padding // the setter drops the layout when the value changes; the second call makes the view ask for a new one
        includeFontPadding = padding
    }

    /**
     * `true` while a cell of a table (the host's overlay) has the focus: the editor shows no handle of its own (the caret of the text is parked on the
     * table's paragraph). The platform cursor is hidden always ([hidePlatformCaret]), so there is no insertion handle to hide; the caret itself is drawn
     * by the editor, never by the platform.
     */
    var handlesHidden: Boolean = false

    /**
     * A command that changes how a paragraph looks (a heading turned off, a list item made a quote) changes its height and the margins of its
     * neighbours, and moves every line under it. The `Editor` of a `TextView` draws the text from one `RenderNode` per block of lines and
     * puts a block where it was when it was last recorded: a span change invalidates the blocks of its own lines, so the blocks below keep their old
     * place and recording (LAYOUT-H: the lines under a toggled heading stayed where the heading had pushed them, with a gap above). When the
     * text got another height, the lines from [from] to the end are measured and recorded again, as a span set over them does.
     */
    private fun repaintBelow(from: Int, heightBefore: Int?, linesBefore: Int?) {
        val l = layout ?: return
        val t = text ?: return
        // Only when the number of lines is the same: `DynamicLayout.updateBlocks` shifts the blocks under a change that adds or removes lines
        // itself (Enter, a merge, a paste), and a re-record of the whole tail is what made those commands 4x slower on a note of 1000 paragraphs.
        if (heightBefore == null || linesBefore == null || l.height == heightBefore || l.lineCount != linesBefore || t.isEmpty()) return
        Normalizer.relayout(t, from, t.length)
    }

    private fun applyViewStyle() {
        setTextColor(editorStyle.textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, editorStyle.bodyTextSizePx)
        caretPaint.color = editorStyle.accentColor
        invalidate()
    }

    internal fun holdScrollInMode() { scrollHold = ScrollHold.InMode }

    internal fun scrollModeEnded() { if (scrollHold == ScrollHold.InMode) scrollHold = ScrollHold.AfterMode }

    internal fun releaseScrollHold() { scrollHold = ScrollHold.None }

    private fun userActed() { if (scrollHold == ScrollHold.AfterMode) scrollHold = ScrollHold.None }

    override fun bringPointIntoView(offset: Int): Boolean {
        if (scrollHold != ScrollHold.None) return false
        val l = layout
        if (topInset == 0 || l == null || text.isNullOrEmpty() || isLayoutRequested) return super.bringPointIntoView(offset)
        return bringLineIntoViewUnderTopInset(l, offset)
    }

    private fun lineAtY(y: Float): Int {
        val l = layout ?: return 0
        val last = height - totalPaddingBottom - 1f
        val inText = if (topInset == 0) minOf(last, maxOf(0f, y - totalPaddingTop)) else minOf(last, maxOf(0f, y)) - totalPaddingTop
        return l.getLineForVertical((inText + scrollY).toInt())
    }

    fun getLineAtCoordinate(y: Float): Int = lineAtY(y)

    override fun getOffsetForPosition(x: Float, y: Float): Int {
        val l = layout
        if (topInset == 0 || l == null) return super.getOffsetForPosition(x, y)
        val lineX = minOf(width - totalPaddingRight - 1f, maxOf(0f, x - totalPaddingLeft)) + scrollX
        return l.getOffsetForHorizontal(lineAtY(y), lineX)
    }

    private val caretRequestRect = Rect()

    private fun bringLineIntoViewUnderTopInset(l: Layout, offset: Int): Boolean {
        val line = l.getLineForOffset(offset.coerceIn(0, l.text.length))
        val top = l.getLineTop(line)
        val bottom = l.getLineTop(line + 1)
        val vspace = height - extendedPaddingTop - extendedPaddingBottom
        val slack = minOf((bottom - top) / 2, vspace / 4)
        var vs = scrollY
        if (top + extendedPaddingTop - vs < 0) vs = top + extendedPaddingTop
        if (bottom - vs > vspace - slack) vs = bottom - (vspace - slack)
        if (l.height - vs < vspace) vs = l.height - vspace
        if (vs < 0) vs = 0
        var changed = false
        if (vs != scrollY) {
            scrollTo(scrollX, vs)
            changed = true
        }
        if (isFocused) {
            val x = l.getPrimaryHorizontal(offset.coerceIn(0, l.text.length)).toInt()
            caretRequestRect.set(
                x - 2 + compoundPaddingLeft,
                top + if (line == 0) 0 else extendedPaddingTop,
                x + 2 + compoundPaddingLeft,
                bottom + extendedPaddingTop + if (line == l.lineCount - 1) extendedPaddingBottom else 0,
            )
            if (requestRectangleOnScreen(caretRequestRect)) changed = true
        }
        return changed
    }

    private inline fun guard(block: () -> Unit) {
        if (guarded) return block()
        guarded = true
        try { block() } finally { guarded = false }
    }

    private companion object {
        /** One thread for the copies of images that arrive from the keyboard and the clipboard. */
        val copyPool: java.util.concurrent.Executor by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "tessera-image-copy").apply { isDaemon = true } }
        }

        /** One thread for all editors: the Markdown of the last pending edit is what counts. */
        val emitPool: java.util.concurrent.Executor by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "tessera-emit").apply { isDaemon = true } }
        }
        const val EMIT_DEBOUNCE_MS = 300L
        const val MIN_TOUCH_DP = 48
        const val CARET_BLINK_MS = 500L
        const val CARET_WIDTH_DP = 2
        const val FLING_DECAY_PER_MS = 0.998f // UIScrollView.DecelerationRate.normal
        const val FLING_STOP_VELOCITY = 30f // px/s
    }
}
