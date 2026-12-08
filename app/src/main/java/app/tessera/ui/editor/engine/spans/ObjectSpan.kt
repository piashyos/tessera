package app.tessera.ui.editor.engine.spans

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.Spanned
import android.text.style.LineHeightSpan
import android.text.style.ReplacementSpan
import android.util.Size
import app.tessera.core.text.linkHost
import app.tessera.core.text.linkWithoutScheme
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.domain.model.ImageRef
import app.tessera.domain.model.parseImageRef
import app.tessera.ui.editor.engine.EditorStyle
import app.tessera.ui.editor.engine.Spacing
import app.tessera.ui.editor.engine.SpacingRules

/** The only character of an object paragraph. */
const val OBJECT_CHAR = '￼'

/** Placeholder char of an empty last non-Body paragraph. Only one marked by a [SentinelSpan] is ours. */
const val SENTINEL_CHAR = '​'

/** Marks the [SENTINEL_CHAR] that the normalizer may delete (a `U+200B` of the user text is never touched). */
class SentinelSpan

/**
 * What an image object holds besides its block (phase 2 spec §3). One instance lives through [ObjectSpan.restyled], so a load that is in flight
 * (`ImageObjects`) still reaches the span that stands in the text after a change of the theme.
 */
internal class ImageState {
    /** What is drawn: the decoded image, or one that is shown until the new one comes (a resized or rotated image). `null`: the tile. */
    var drawable: Drawable? = null

    /** The `w` percent the [drawable] was baked at; the span draws it scaled by (its own percent / this), so a resize needs no new decode to show. */
    var bakedPercent = 100

    /** Percent while a handle is dragged (not an edit yet). */
    var previewPercent: Int? = null

    /** The image could not be read: the tile says so. */
    var failed = false

    /** Final size of the image at the text width when it is known before the decode (`ObjectImageSource.size`). */
    var planned: Size? = null

    // the bookkeeping of ImageObjects
    var requested: String? = null
    var cancel: (() -> Unit)? = null
    var span: ObjectSpan? = null

    /** The state that took over this one's load after a rebuild of the text; the result goes there. */
    var forward: ImageState? = null

    fun resolve(): ImageState { var s = this; while (true) s = s.forward ?: return s }
}

/** What a link card holds besides its block (link spec §4.5); one instance lives through [ObjectSpan.restyled], as an [ImageState] does. */
internal class LinkCardState {
    var content: app.tessera.ui.editor.engine.LinkCardContent? = null

    // the bookkeeping of LinkCardObjects
    var requested: String? = null
    var cancel: (() -> Unit)? = null
    var span: ObjectSpan? = null
    var forward: LinkCardState? = null

    fun resolve(): LinkCardState { var s = this; while (true) s = s.forward ?: return s }
}

/**
 * A [NoteBlock.Image] / [NoteBlock.Table] / [NoteBlock.Divider] on a single [OBJECT_CHAR] that fills its paragraph.
 * Holds the source block, so serializing writes it back untouched. Stage 1: divider = a line, image and table =
 * a captioned frame (D9, no icon).
 */
class ObjectSpan internal constructor(val block: NoteBlock, val style: EditorStyle, state: ImageState?, cardState: LinkCardState?) : ReplacementSpan(), LineHeightSpan {
    constructor(block: NoteBlock, style: EditorStyle) : this(block, style, null, null)

    /** The state of a link card; `null` for the other objects. */
    internal val card: LinkCardState? = (block as? NoteBlock.LinkCard)?.let { cardState ?: LinkCardState() }

    /** The state of an image; `null` for the other objects. */
    internal val image: ImageState? = (block as? NoteBlock.Image)?.let { state ?: ImageState() }
    private val ref: ImageRef? = (block as? NoteBlock.Image)?.let { parseImageRef(it.src) }

    init { image?.span = this; card?.span = this }

    /** Width the host gives the object (the text area); until set, the placeholder is as wide as its caption. */
    @Volatile var widthPx: Int = 0

    /**
     * Height the table's overlay takes (phase 2 spec §4, variant A): the span reserves it and draws nothing, the host's overlay sits on it. `0`:
     * not known yet, the editor gives a first value (the height this grid had, or an estimate). Set by the host, quietly.
     */
    @Volatile var tableHeightPx: Int = 0

    /** The caption of a frame (a placeholder, an image that is loading or unavailable, a table); `null` for the divider. */
    private val label: String?
        get() = when (block) {
            is NoteBlock.Image -> if (image?.failed == true) style.imageUnavailableLabel else style.imageLabel
            is NoteBlock.Table -> style.tableLabel
            is NoteBlock.Text, NoteBlock.Divider, is NoteBlock.LinkCard -> null
        }

    /** Margins above and below the object (see [Spacing]), as measured by the last layout pass. */
    @Volatile internal var baked: Spacing? = null

    internal fun spacing(text: Spanned): Spacing = SpacingRules.of(text, text.getSpanStart(this), style)

    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        val t = text as? Spanned ?: return
        if (t.getSpanStart(this) < 0) return
        val sp = spacing(t)
        baked = sp
        fm.ascent -= sp.gapTop; fm.top -= sp.gapTop
        fm.descent += sp.gapBottom; fm.bottom += sp.gapBottom
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    /**
     * The size an image takes (the box the picture or its tile is drawn in), `null` for the other objects. The object defines its size, the
     * layout asks: the decoded image in its own size, scaled by its percent over the one it was baked at (a resize shows at once); else the size that
     * is known before the decode; else the full width and the height of a placeholder. Never wider than the text area. The host sets the span again
     * [app.tessera.ui.editor.engine.EngineEditable.quietly] when this changes.
     */
    internal fun imageBox(): Size? {
        val st = image ?: return null
        val maxW = widthPx
        val d = st.drawable
        val w: Int
        val h: Int
        if (d != null && !st.failed && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
            val scale = (st.previewPercent ?: ref?.wPercent ?: st.bakedPercent).toFloat() / st.bakedPercent
            w = Math.round(d.intrinsicWidth * scale).coerceAtLeast(1)
            h = Math.round(d.intrinsicHeight * scale).coerceAtLeast(1)
        } else if (st.planned != null) {
            w = st.planned!!.width
            h = st.planned!!.height
        } else {
            return Size(if (maxW > 0) maxW else 1, style.imagePlaceholderHeightPx.toInt().coerceAtLeast(1))
        }
        if (maxW > 0 && w > maxW) return Size(maxW, Math.round(h * maxW.toFloat() / w).coerceAtLeast(1))
        return Size(w, h)
    }

    /** The size a table takes: the text width and the height the overlay measured; `null` for the other objects. */
    internal fun tableBox(): Size? =
        if (block is NoteBlock.Table) Size(if (widthPx > 0) widthPx else 1, tableHeightPx.coerceAtLeast(1)) else null

    /** The box of an object whose size its content sets (an image, a table); `null` for a divider. */
    internal fun objectBox(): Size? = imageBox() ?: tableBox() ?: cardBox()

    /** The size of a link card: the text width and the one height of every state (the data that arrives later is a repaint, not a measure); `null` for the other objects. */
    internal fun cardBox(): Size? =
        if (block is NoteBlock.LinkCard) Size(if (widthPx > 0) widthPx else 1, cardHeightPx()) else null

    /**
     * The one height of a card in every state, known before any data: [EditorStyle.cardHeightPx] (80dp), but not less than what the text needs —
     * padding, two lines of the title, 4dp, a line of the site, padding — in the fonts and sizes of the style (the system font scale is in them).
     */
    internal fun cardHeightPx(): Int = maxOf(style.cardHeightPx, cardTextNeedPx).toInt().coerceAtLeast(1)

    private val cardTextNeedPx: Float by lazy {
        val t = titlePaint.fontMetrics
        val d = domainPaint.fontMetrics
        2 * style.cardPaddingPx + 2 * (t.descent - t.ascent) + style.cardPaddingPx / 2 + (d.descent - d.ascent)
    }

    override fun getSize(p: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val box = objectBox()
        if (fm != null && box != null) { // the line is as high as the picture: nothing of the text font is in it
            fm.ascent = -box.height; fm.top = -box.height
            fm.descent = 0; fm.bottom = 0
        } else if (fm != null && label != null) {
            val pad = style.placeholderPaddingPx.toInt()
            fm.ascent -= pad; fm.top -= pad
            fm.descent += pad; fm.bottom += pad
        }
        return width(p).toInt().coerceAtLeast(1)
    }

    private fun width(p: Paint): Float =
        if (widthPx > 0) widthPx.toFloat() else objectBox()?.width?.toFloat() ?: (p.measureText(label ?: "") + 2 * style.placeholderPaddingPx)

    override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, lineTop: Int, y: Int, lineBottom: Int, p: Paint) {
        val top = lineTop + (baked?.gapTop ?: 0) // the margins are not part of the object
        if (block is NoteBlock.Table) return // the overlay of the host is drawn there
        val box = imageBox()
        if (box != null) return drawImage(c, box, x, top, p)
        if (block is NoteBlock.LinkCard) return drawCard(c, x, top)
        val bottom = lineBottom - (baked?.gapBottom ?: 0)
        val right = x + width(p)
        val cy = (top + bottom) / 2f
        paint.style = Paint.Style.STROKE
        if (label == null) {
            paint.color = style.dividerColor
            paint.strokeWidth = style.dividerThicknessPx
            c.drawLine(x, cy, right, cy, paint)
            return
        }
        val half = style.dividerThicknessPx / 2
        paint.color = style.placeholderBorderColor
        paint.strokeWidth = style.dividerThicknessPx
        rect.set(x + half, top + half, right - half, bottom - half)
        c.drawRoundRect(rect, style.placeholderCornerPx, style.placeholderCornerPx, paint)
        drawCaption(c, label ?: return, x, right, cy, p)
    }

    // ---- the link card (spec §4.5): a tile or the picture on the left, the title (two lines) and the site under it
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = this@ObjectSpan.style.cardTitleColor
        textSize = this@ObjectSpan.style.cardTitleSizePx
        typeface = this@ObjectSpan.style.cardTitleTypeface ?: Typeface.DEFAULT_BOLD
    }
    private val domainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = this@ObjectSpan.style.cardDomainColor
        textSize = this@ObjectSpan.style.cardDomainSizePx
        typeface = this@ObjectSpan.style.cardDomainTypeface ?: Typeface.DEFAULT
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val thumbRect = RectF()
    private val thumbPath = Path()
    private val srcRect = Rect()

    /** A copy of the shared icon of the style: it is tinted here, the original (the style is a value that the host shares) stays as it is. */
    private val icon: Drawable? by lazy {
        style.cardLinkIcon?.constantState?.newDrawable()?.mutate()?.also { it.setTint(style.cardDomainColor) }
    }

    private var titleLayout: StaticLayout? = null
    private var titleLayoutKey: Pair<String, Int>? = null

    /** What the card says now: the title (the address without its scheme until there is one) and the site (the host). */
    internal fun cardTexts(): Pair<String, String> {
        val url = (block as? NoteBlock.LinkCard)?.url ?: return "" to ""
        val c = card?.content
        return (c?.title?.takeIf { it.isNotBlank() } ?: linkWithoutScheme(url)) to (c?.siteName?.takeIf { it.isNotBlank() } ?: linkHost(url))
    }

    private fun drawCard(c: Canvas, x: Float, top: Int) {
        val box = cardBox() ?: return
        val right = x + box.width
        val h = box.height.toFloat()
        rect.set(x, top.toFloat(), right, top + h)
        c.save()
        c.clipRect(rect) // a safeguard: nothing of the card is drawn outside of its height
        drawCardInside(c, x, top, right, h)
        c.restore()
    }

    private fun drawCardInside(c: Canvas, x: Float, top: Int, right: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = style.cardBackground
        c.drawRoundRect(rect, style.cardCornerPx, style.cardCornerPx, paint)
        val pad = style.cardPaddingPx
        val thumb = minOf(style.cardThumbPx, h - 2 * pad).coerceAtLeast(1f)
        val tl = x + pad
        val tt = top + (h - thumb) / 2f
        thumbRect.set(tl, tt, tl + thumb, tt + thumb)
        val bmp = (card?.content?.thumbnail as? BitmapDrawable)?.bitmap
        if (bmp != null && bmp.width > 0 && bmp.height > 0) { // centre crop
            val scale = maxOf(thumb / bmp.width, thumb / bmp.height)
            val sw = (thumb / scale).toInt().coerceIn(1, bmp.width)
            val sh = (thumb / scale).toInt().coerceIn(1, bmp.height)
            srcRect.set((bmp.width - sw) / 2, (bmp.height - sh) / 2, (bmp.width + sw) / 2, (bmp.height + sh) / 2)
            c.save()
            thumbPath.reset()
            thumbPath.addRoundRect(thumbRect, style.cardThumbCornerPx, style.cardThumbCornerPx, Path.Direction.CW)
            c.clipPath(thumbPath)
            c.drawBitmap(bmp, srcRect, thumbRect, bitmapPaint)
            c.restore()
        } else {
            paint.color = style.cardPlaceholderBackground
            c.drawRoundRect(thumbRect, style.cardThumbCornerPx, style.cardThumbCornerPx, paint)
            icon?.let {
                val s = style.cardIconPx.toInt()
                val l = (thumbRect.centerX() - s / 2f).toInt()
                val t = (thumbRect.centerY() - s / 2f).toInt()
                it.setBounds(l, t, l + s, t + s)
                it.draw(c)
            }
        }
        val tx = tl + thumb + style.cardGapPx
        val maxW = (right - pad - tx).toInt().coerceAtLeast(1)
        val (title, domain) = cardTexts()
        val layout = titleLayout?.takeIf { titleLayoutKey == title to maxW } ?: StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, maxW)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build().also { titleLayout = it; titleLayoutKey = title to maxW }
        val fm = domainPaint.fontMetrics
        val gap = pad / 2
        val domainH = fm.descent - fm.ascent
        val y0 = top + (h - (layout.height + gap + domainH)) / 2f
        c.save()
        c.translate(tx, y0)
        layout.draw(c)
        c.restore()
        c.drawText(TextUtils.ellipsize(domain, domainPaint, maxW.toFloat(), TextUtils.TruncateAt.END).toString(), tx, y0 + layout.height + gap - fm.ascent, domainPaint)
    }

    private fun drawImage(c: Canvas, box: Size, x: Float, top: Int, p: Paint) {
        val st = image ?: return
        val d = st.drawable
        if (d != null && !st.failed) {
            d.setBounds(x.toInt(), top, x.toInt() + box.width, top + box.height)
            rect.set(x, top.toFloat(), x + box.width, (top + box.height).toFloat())
            c.save()
            thumbPath.reset()
            thumbPath.addRoundRect(rect, style.imageCornerPx, style.imageCornerPx, Path.Direction.CW)
            c.clipPath(thumbPath)
            d.draw(c)
            c.restore()
            return
        }
        paint.style = Paint.Style.FILL
        paint.color = style.imageFillColor
        rect.set(x, top.toFloat(), x + box.width, (top + box.height).toFloat())
        c.drawRoundRect(rect, style.placeholderCornerPx, style.placeholderCornerPx, paint)
        drawCaption(c, label ?: return, x, x + box.width, top + box.height / 2f, p)
    }

    private fun drawCaption(c: Canvas, text: String, left: Float, right: Float, cy: Float, p: Paint) {
        paint.style = Paint.Style.FILL
        paint.color = style.placeholderTextColor
        paint.textSize = p.textSize
        paint.typeface = p.typeface
        paint.textAlign = Paint.Align.CENTER
        c.drawText(text, (left + right) / 2, cy - (paint.ascent() + paint.descent()) / 2, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    /** The same object with the colors of [style]; an image keeps its state (and its load in flight). */
    fun restyled(style: EditorStyle) = ObjectSpan(block, style, image, card).also { it.widthPx = widthPx; it.tableHeightPx = tableHeightPx }

    /**
     * The span of a block that replaces this one on the same character (a resized or rotated image): until its own decode comes, it shows the picture
     * of the old one, scaled by the new `w` percent over the one that picture was baked at (a rotation shows it as it was).
     */
    internal fun replacedBy(block: NoteBlock, style: EditorStyle): ObjectSpan = ObjectSpan(block, style, null, null).also {
        it.tableHeightPx = tableHeightPx // an edited table keeps its height until its overlay measures the new grid
        val from = image ?: return@also
        val to = it.image ?: return@also
        to.drawable = from.drawable
        to.bakedPercent = from.bakedPercent
        to.failed = from.failed
        to.planned = null
    }
}
