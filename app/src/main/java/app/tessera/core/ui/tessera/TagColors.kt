package app.tessera.core.ui.tessera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.accentRoles
import app.tessera.core.ui.theme.hashAccentRoles

/** Container + on-container colors for a tag chip. */
@Immutable
data class TagChipColors(val container: Color, val content: Color, val accent: Color = content)

/** UI model of a tag's chosen appearance; `null` fields fall back to the hash colour / "#". */
@Immutable
data class TagStyle(val color: AccentColor?, val icon: EntityIcon?)

/** Tag name -> chosen appearance. Provided once at the navigation root; empty means "all default". */
val LocalTagAppearances = compositionLocalOf<Map<String, TagStyle>> { emptyMap() }

/** `container`/`content` of this accent for the current theme. */
@Composable
fun AccentColor.chipColors(): TagChipColors {
    val roles = accentRoles(this)
    return remember(roles) { TagChipColors(roles.container, roles.content, roles.accent) }
}

/** Soft note-card fill of this accent for the current theme. */
@Composable
fun AccentColor.cardTint(): Color = accentRoles(this).cardTint

/** The tag's chosen icon, or `null` (then "#" is drawn as before). */
@Composable
fun rememberTagIcon(tag: String): EntityIcon? = LocalTagAppearances.current[tag]?.icon

/**
 * A stable per-tag color so every tag reads in its OWN hue everywhere it appears — the filter row,
 * the note-card chips, and the editor chips. Derived deterministically from the tag name (its
 * `hashCode`), so the same tag always maps to the same color across the app and across launches
 * (`String.hashCode` is a fixed algorithm). Saturation/lightness are tuned per theme so the chip
 * stays a soft tint with readable text in both light and dark. A colour the user picked
 * ([LocalTagAppearances]) wins over the hash.
 */
@Composable
fun rememberTagChipColors(tag: String): TagChipColors {
    val color = LocalTagAppearances.current[tag]?.color
    if (color != null) return color.chipColors()
    val hue = (((tag.hashCode() % 360) + 360) % 360).toFloat()
    val roles = hashAccentRoles(hue)
    return remember(roles) { TagChipColors(roles.container, roles.content, roles.accent) }
}
