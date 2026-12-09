package app.tessera.core.ui.tessera

import android.icu.text.BreakIterator
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import app.tessera.R
import app.tessera.core.ui.tessera.icons.TesseraIcons

/** Icon of a tag or folder. Stored as a string: `lucide:<key>`, `emoji:<text>` or null (none). */
@Immutable
sealed interface EntityIcon {
  data class Vector(val key: String, val image: ImageVector) : EntityIcon
  data class Emoji(val text: String) : EntityIcon
}

private const val LucidePrefix = "lucide:"
private const val EmojiPrefix = "emoji:"

private class LucideEntry(val icon: EntityIcon.Vector, @param:StringRes val label: Int)

private fun lucide(key: String, image: ImageVector, @StringRes label: Int) = LucideEntry(EntityIcon.Vector(key, image), label)

/** Display order: the first 30 are stored by older versions — never reorder or rename them, append new ones. */
private val LucideEntries: List<LucideEntry> = listOf(
  lucide("folder", TesseraIcons.Folder, R.string.icon_folder),
  lucide("house", TesseraIcons.House, R.string.icon_house),
  lucide("briefcase", TesseraIcons.Briefcase, R.string.icon_briefcase),
  lucide("book-open", TesseraIcons.BookOpen, R.string.icon_book_open),
  lucide("lightbulb", TesseraIcons.Lightbulb, R.string.icon_lightbulb),
  lucide("star", TesseraIcons.Star, R.string.icon_star),
  lucide("heart", TesseraIcons.Heart, R.string.icon_heart),
  lucide("shopping-cart", TesseraIcons.ShoppingCart, R.string.icon_shopping_cart),
  lucide("plane", TesseraIcons.Plane, R.string.icon_plane),
  lucide("car", TesseraIcons.Car, R.string.icon_car),
  lucide("dumbbell", TesseraIcons.Dumbbell, R.string.icon_dumbbell),
  lucide("utensils", TesseraIcons.Utensils, R.string.icon_utensils),
  lucide("coffee", TesseraIcons.Coffee, R.string.icon_coffee),
  lucide("music", TesseraIcons.Music, R.string.icon_music),
  lucide("camera", TesseraIcons.Camera, R.string.icon_camera),
  lucide("gamepad-2", TesseraIcons.Gamepad2, R.string.icon_gamepad_2),
  lucide("graduation-cap", TesseraIcons.GraduationCap, R.string.icon_graduation_cap),
  lucide("code", TesseraIcons.Code, R.string.icon_code),
  lucide("palette", TesseraIcons.Palette, R.string.icon_palette),
  lucide("wallet", TesseraIcons.Wallet, R.string.icon_wallet),
  lucide("calendar", TesseraIcons.Calendar, R.string.icon_calendar),
  lucide("clock", TesseraIcons.Clock, R.string.icon_clock),
  lucide("flag", TesseraIcons.Flag, R.string.icon_flag),
  lucide("bookmark", TesseraIcons.Bookmark, R.string.icon_bookmark),
  lucide("tag", TesseraIcons.Tag, R.string.icon_tag),
  lucide("users", TesseraIcons.Users, R.string.icon_users),
  lucide("baby", TesseraIcons.Baby, R.string.icon_baby),
  lucide("paw-print", TesseraIcons.PawPrint, R.string.icon_paw_print),
  lucide("leaf", TesseraIcons.Leaf, R.string.icon_leaf),
  lucide("gift", TesseraIcons.Gift, R.string.icon_gift),
  lucide("inbox", TesseraIcons.Inbox, R.string.icon_inbox),
  lucide("archive", TesseraIcons.Archive, R.string.icon_archive),
  lucide("file-text", TesseraIcons.FileText, R.string.icon_file_text),
  lucide("notebook", TesseraIcons.Notebook, R.string.icon_notebook),
  lucide("pencil", TesseraIcons.Pencil, R.string.icon_pencil),
  lucide("clipboard-list", TesseraIcons.ClipboardList, R.string.icon_clipboard_list),
  lucide("list-checks", TesseraIcons.ListChecks, R.string.icon_list_checks),
  lucide("target", TesseraIcons.Target, R.string.icon_target),
  lucide("trophy", TesseraIcons.Trophy, R.string.icon_trophy),
  lucide("rocket", TesseraIcons.Rocket, R.string.icon_rocket),
  lucide("zap", TesseraIcons.Zap, R.string.icon_zap),
  lucide("flame", TesseraIcons.Flame, R.string.icon_flame),
  lucide("sun", TesseraIcons.Sun, R.string.icon_sun),
  lucide("moon", TesseraIcons.Moon, R.string.icon_moon),
  lucide("cloud", TesseraIcons.Cloud, R.string.icon_cloud),
  lucide("umbrella", TesseraIcons.Umbrella, R.string.icon_umbrella),
  lucide("snowflake", TesseraIcons.Snowflake, R.string.icon_snowflake),
  lucide("mountain", TesseraIcons.Mountain, R.string.icon_mountain),
  lucide("tree-pine", TesseraIcons.TreePine, R.string.icon_tree_pine),
  lucide("flower-2", TesseraIcons.Flower2, R.string.icon_flower_2),
  lucide("apple", TesseraIcons.Apple, R.string.icon_apple),
  lucide("pizza", TesseraIcons.Pizza, R.string.icon_pizza),
  lucide("cake", TesseraIcons.Cake, R.string.icon_cake),
  lucide("wine", TesseraIcons.Wine, R.string.icon_wine),
  lucide("shopping-bag", TesseraIcons.ShoppingBag, R.string.icon_shopping_bag),
  lucide("credit-card", TesseraIcons.CreditCard, R.string.icon_credit_card),
  lucide("piggy-bank", TesseraIcons.PiggyBank, R.string.icon_piggy_bank),
  lucide("receipt", TesseraIcons.Receipt, R.string.icon_receipt),
  lucide("building-2", TesseraIcons.Building2, R.string.icon_building_2),
  lucide("stethoscope", TesseraIcons.Stethoscope, R.string.icon_stethoscope),
  lucide("pill", TesseraIcons.Pill, R.string.icon_pill),
  lucide("activity", TesseraIcons.Activity, R.string.icon_activity),
  lucide("bike", TesseraIcons.Bike, R.string.icon_bike),
  lucide("tent", TesseraIcons.Tent, R.string.icon_tent),
  lucide("map", TesseraIcons.Map, R.string.icon_map),
  lucide("map-pin", TesseraIcons.MapPin, R.string.icon_map_pin),
  lucide("globe", TesseraIcons.Globe, R.string.icon_globe),
  lucide("train-front", TesseraIcons.TrainFront, R.string.icon_train_front),
  lucide("ship", TesseraIcons.Ship, R.string.icon_ship),
  lucide("headphones", TesseraIcons.Headphones, R.string.icon_headphones),
  lucide("film", TesseraIcons.Film, R.string.icon_film),
  lucide("tv", TesseraIcons.Tv, R.string.icon_tv),
  lucide("laptop", TesseraIcons.Laptop, R.string.icon_laptop),
  lucide("smartphone", TesseraIcons.Smartphone, R.string.icon_smartphone),
  lucide("wrench", TesseraIcons.Wrench, R.string.icon_wrench),
  lucide("lock", TesseraIcons.Lock, R.string.icon_lock),
  lucide("key", TesseraIcons.Key, R.string.icon_key),
  lucide("bell", TesseraIcons.Bell, R.string.icon_bell),
  lucide("mail", TesseraIcons.Mail, R.string.icon_mail),
  lucide("message-circle", TesseraIcons.MessageCircle, R.string.icon_message_circle),
  lucide("phone", TesseraIcons.Phone, R.string.icon_phone),
  lucide("smile", TesseraIcons.Smile, R.string.icon_smile),
  lucide("cat", TesseraIcons.Cat, R.string.icon_cat),
  lucide("dog", TesseraIcons.Dog, R.string.icon_dog),
  lucide("fish", TesseraIcons.Fish, R.string.icon_fish),
  lucide("bird", TesseraIcons.Bird, R.string.icon_bird),
  lucide("sprout", TesseraIcons.Sprout, R.string.icon_sprout),
  lucide("brain", TesseraIcons.Brain, R.string.icon_brain),
  lucide("puzzle", TesseraIcons.Puzzle, R.string.icon_puzzle),
  lucide("guitar", TesseraIcons.Guitar, R.string.icon_guitar),
  lucide("mic", TesseraIcons.Mic, R.string.icon_mic),
  lucide("shirt", TesseraIcons.Shirt, R.string.icon_shirt),
  lucide("gem", TesseraIcons.Gem, R.string.icon_gem),
  lucide("sparkles", TesseraIcons.Sparkles, R.string.icon_sparkles),
)

/** The icon set offered in the appearance popup, in display order. */
val LucideIconSet: List<EntityIcon.Vector> = LucideEntries.map { it.icon }

/** `contentDescription` of a Lucide cell; every icon of [LucideIconSet] has its own. */
@StringRes
fun lucideIconLabelRes(key: String): Int = LucideEntries.first { it.icon.key == key }.label

/** Unknown Lucide key (newer app version), bad emoji or malformed string give `null`. */
fun parseEntityIcon(raw: String?): EntityIcon? = when {
  raw == null -> null
  raw.startsWith(LucidePrefix) -> raw.removePrefix(LucidePrefix).let { key -> LucideIconSet.firstOrNull { it.key == key } }
  raw.startsWith(EmojiPrefix) -> raw.removePrefix(EmojiPrefix).takeIf(::isAcceptableEmoji)?.let(EntityIcon::Emoji)
  else -> null
}

/** The string stored in the data layer for [this]; inverse of [parseEntityIcon]. */
fun EntityIcon.toRaw(): String = when (this) {
  is EntityIcon.Vector -> LucidePrefix + key
  is EntityIcon.Emoji -> EmojiPrefix + text
}

/**
 * Exactly one grapheme whose first code point is neither whitespace nor a letter, and — when the
 * grapheme is a single code point — not a digit. Keycaps ("1️⃣"), ZWJ sequences and flags pass;
 * "é" (e + U+0301), "1", " " do not.
 */
fun isAcceptableEmoji(text: String): Boolean {
  if (text.isEmpty()) return false
  val it = BreakIterator.getCharacterInstance()
  it.setText(text)
  if (it.next() != text.length) return false // more (or less) than one grapheme
  val first = text.codePointAt(0)
  if (Character.isWhitespace(first) || Character.isSpaceChar(first) || Character.isLetter(first)) return false
  // Invisible or non-standalone first code points: they would render as blank space.
  // UNASSIGNED is deliberately allowed: emoji newer than the device's ICU must still pass.
  if (Character.getType(first).toByte() in InvisibleTypes) return false
  val single = Character.charCount(first) == text.length
  return !(single && Character.isDigit(first))
}

private val InvisibleTypes = setOf(
  Character.CONTROL, Character.FORMAT, Character.SURROGATE,
  Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.PRIVATE_USE,
)

@Composable
fun EntityIconView(icon: EntityIcon, tint: Color, size: Dp, modifier: Modifier = Modifier) {
  when (icon) {
    is EntityIcon.Vector -> Icon(icon.image, contentDescription = null, tint = tint, modifier = modifier.size(size))
    is EntityIcon.Emoji -> {
      // A fixed size x size box: font size and line height both equal `size`, so the glyph never
      // inflates the host (chip) beyond what a vector icon would. `color` only affects text-style
      // symbols (★, ✓); coloured emoji ignore it.
      val fs = with(LocalDensity.current) { size.toSp() }
      Text(icon.text, color = tint, fontSize = fs, lineHeight = fs, modifier = modifier.size(size).wrapContentSize(unbounded = true))
    }
  }
}
