package app.tessera.ui.editor.engine

import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * Everything the spans paint with: ARGB colors and px sizes, built from `MaterialTheme`, the tokens and the mockup by `NoteBody`
 * (Chunk 5); the engine never reads a theme itself and tests pass any values. Colors are painted as they are, so a translucent
 * fill (the quote fill is `primary` at 8% on the Aztec path) comes with its alpha already in. The real values of the geometry
 * fields (bar, gaps, paddings, radii) are filled by Chunk 5 from the mockup (`editor-content-*.png`) and `TesseraSpacing`.
 */
data class EditorStyle(
    // text
    val textColor: Int,
    /** `onSurfaceVariant`: text of a checked list item. */
    val mutedTextColor: Int,
    val bodyTextSizePx: Float,
    val titleTextSizePx: Float,
    val headingTextSizePx: Float,
    val subheadingTextSizePx: Float,
    /** Playfair Display for Title and Heading; `null` falls back to the platform serif. */
    val serifTypeface: Typeface? = null,
    // list markers
    val accentColor: Int,
    val checkboxTickColor: Int,
    val bulletRadiusPx: Float,
    val checkboxSizePx: Float,
    val checkboxCornerPx: Float,
    val checkboxStrokePx: Float,
    /** Space the marker takes before the text of a level-0 item. */
    val listMarkerAreaPx: Float,
    /** Extra indent per list level. */
    val listLevelStepPx: Float,
    // quote
    val quoteBarColor: Int,
    val quoteTextColor: Int,
    val quoteFillColor: Int,
    val quoteBarWidthPx: Float,
    /** Gap between the bar and the text; the text starts after bar + gap. */
    val quoteGapPx: Float,
    // mono
    val monoBackgroundColor: Int,
    val monoTextColor: Int,
    val monoCornerPx: Float,
    /** Text inset from the left edge of the block. */
    val monoPaddingHorizontalPx: Float,
    /** Space above the first and below the last line of a series. */
    val monoPaddingVerticalPx: Float,
    // vertical spacing of the blocks (px; the mockup CSS, spec D-spacing): the margins collapse between blocks, so only the larger counts
    val titleSpaceTopPx: Float = 0f,
    val titleSpaceBottomPx: Float = 0f,
    /** Heading and Subheading. */
    val headingSpaceTopPx: Float = 0f,
    val headingSpaceBottomPx: Float = 0f,
    /** Outside the edges of a list, quote or mono series, and above / below an object. */
    val blockEdgePx: Float = 0f,
    /** Above and below every list item (`li { padding: 3px 0 }`). */
    val listItemPaddingPx: Float = 0f,
    /** Inside the quote bar, above the first and below the last line of a series. */
    val quotePaddingVerticalPx: Float = 0f,
    // inline code
    val codeBackgroundColor: Int,
    // objects
    val dividerColor: Int,
    val dividerThicknessPx: Float,
    val placeholderBorderColor: Int,
    val placeholderTextColor: Int,
    val placeholderCornerPx: Float,
    val placeholderPaddingPx: Float,
    /** Captions of the stage-1 placeholders ("Изображение" / "Таблица"), resolved by the host (D14). */
    val imageLabel: String,
    val tableLabel: String,
    /** An image that is loading or cannot be read: the tile (`surfaceContainerHigh`) and its caption, the height it takes when its size is not known (160dp). */
    val imageFillColor: Int,
    val imageUnavailableLabel: String,
    val imagePlaceholderHeightPx: Float,
    val imageCornerPx: Float = placeholderCornerPx,
    // links (link spec §4.1) and the link card (§4.5); the defaults keep a style that does not care (tests) valid
    /** Text of a link, `primary`. */
    val linkColor: Int = accentColor,
    /** The card: `surfaceContainerHigh`; its tile without a picture: `surfaceContainerHighest`. */
    val cardBackground: Int = imageFillColor,
    val cardPlaceholderBackground: Int = imageFillColor,
    val cardTitleColor: Int = textColor,
    val cardDomainColor: Int = mutedTextColor,
    /** Inter SemiBold / Inter Regular; `null` is the platform font. */
    val cardTitleTypeface: Typeface? = null,
    val cardDomainTypeface: Typeface? = null,
    val cardTitleSizePx: Float = bodyTextSizePx,
    val cardDomainSizePx: Float = bodyTextSizePx * 0.85f,
    /** The tile's icon (`ic_link`); the card paints it with [cardDomainColor]. */
    val cardLinkIcon: Drawable? = null,
    // geometry of the card (spec §4.5, dp of the mockup-less design): the height is the same in every state
    val cardHeightPx: Float = 80f,
    val cardCornerPx: Float = 16f,
    val cardPaddingPx: Float = 8f,
    val cardThumbPx: Float = 64f,
    val cardThumbCornerPx: Float = 12f,
    val cardGapPx: Float = 12f,
    val cardIconPx: Float = 24f,
    val classicScale: ClassicTypeScale? = null,
    val checkboxOutlineColor: Int? = null,
    val highlightColors: List<Int> = listOf(accentColor, quoteBarColor, quoteFillColor, monoBackgroundColor, codeBackgroundColor),
)

data class ClassicTypeScale(
    val titleLineHeightPx: Float,
    val headingLineHeightPx: Float,
    val subheadingLineHeightPx: Float,
    val bodyLineHeightPx: Float,
    val titleWeight: Int,
    val headingWeight: Int,
    val subheadingWeight: Int,
    val lineExtraPx: Float,
) {
    fun lineHeightPx(kind: app.tessera.core.text.notedoc.ParagraphKind): Float = when (kind) {
        app.tessera.core.text.notedoc.ParagraphKind.Title -> titleLineHeightPx
        app.tessera.core.text.notedoc.ParagraphKind.Heading -> headingLineHeightPx
        app.tessera.core.text.notedoc.ParagraphKind.Subheading -> subheadingLineHeightPx
        else -> bodyLineHeightPx
    }

    fun weight(kind: app.tessera.core.text.notedoc.ParagraphKind): Int = when (kind) {
        app.tessera.core.text.notedoc.ParagraphKind.Title -> titleWeight
        app.tessera.core.text.notedoc.ParagraphKind.Heading -> headingWeight
        else -> subheadingWeight
    }
}
