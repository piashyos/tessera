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
import com.composables.icons.lucide.Activity
import com.composables.icons.lucide.Apple
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.Baby
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Bike
import com.composables.icons.lucide.Bird
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.Brain
import com.composables.icons.lucide.Briefcase
import com.composables.icons.lucide.Building2
import com.composables.icons.lucide.Cake
import com.composables.icons.lucide.Calendar
import com.composables.icons.lucide.Camera
import com.composables.icons.lucide.Car
import com.composables.icons.lucide.Cat
import com.composables.icons.lucide.ClipboardList
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.Code
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.CreditCard
import com.composables.icons.lucide.Dog
import com.composables.icons.lucide.Dumbbell
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Film
import com.composables.icons.lucide.Fish
import com.composables.icons.lucide.Flag
import com.composables.icons.lucide.Flame
import com.composables.icons.lucide.Flower2
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.Gamepad2
import com.composables.icons.lucide.Gem
import com.composables.icons.lucide.Gift
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.GraduationCap
import com.composables.icons.lucide.Guitar
import com.composables.icons.lucide.Headphones
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.Key
import com.composables.icons.lucide.Laptop
import com.composables.icons.lucide.Leaf
import com.composables.icons.lucide.Lightbulb
import com.composables.icons.lucide.ListChecks
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mail
import com.composables.icons.lucide.Map
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Mountain
import com.composables.icons.lucide.Music
import com.composables.icons.lucide.Notebook
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.PawPrint
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.PiggyBank
import com.composables.icons.lucide.Pill
import com.composables.icons.lucide.Pizza
import com.composables.icons.lucide.Plane
import com.composables.icons.lucide.Puzzle
import com.composables.icons.lucide.Receipt
import com.composables.icons.lucide.Rocket
import com.composables.icons.lucide.Ship
import com.composables.icons.lucide.Shirt
import com.composables.icons.lucide.ShoppingBag
import com.composables.icons.lucide.ShoppingCart
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Smile
import com.composables.icons.lucide.Snowflake
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Sprout
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Stethoscope
import com.composables.icons.lucide.Sun
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.Target
import com.composables.icons.lucide.Tent
import com.composables.icons.lucide.TrainFront
import com.composables.icons.lucide.TreePine
import com.composables.icons.lucide.Trophy
import com.composables.icons.lucide.Tv
import com.composables.icons.lucide.Umbrella
import com.composables.icons.lucide.Users
import com.composables.icons.lucide.Utensils
import com.composables.icons.lucide.Wallet
import com.composables.icons.lucide.Wine
import com.composables.icons.lucide.Wrench
import com.composables.icons.lucide.Zap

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
  lucide("folder", Lucide.Folder, R.string.icon_folder),
  lucide("house", Lucide.House, R.string.icon_house),
  lucide("briefcase", Lucide.Briefcase, R.string.icon_briefcase),
  lucide("book-open", Lucide.BookOpen, R.string.icon_book_open),
  lucide("lightbulb", Lucide.Lightbulb, R.string.icon_lightbulb),
  lucide("star", Lucide.Star, R.string.icon_star),
  lucide("heart", Lucide.Heart, R.string.icon_heart),
  lucide("shopping-cart", Lucide.ShoppingCart, R.string.icon_shopping_cart),
  lucide("plane", Lucide.Plane, R.string.icon_plane),
  lucide("car", Lucide.Car, R.string.icon_car),
  lucide("dumbbell", Lucide.Dumbbell, R.string.icon_dumbbell),
  lucide("utensils", Lucide.Utensils, R.string.icon_utensils),
  lucide("coffee", Lucide.Coffee, R.string.icon_coffee),
  lucide("music", Lucide.Music, R.string.icon_music),
  lucide("camera", Lucide.Camera, R.string.icon_camera),
  lucide("gamepad-2", Lucide.Gamepad2, R.string.icon_gamepad_2),
  lucide("graduation-cap", Lucide.GraduationCap, R.string.icon_graduation_cap),
  lucide("code", Lucide.Code, R.string.icon_code),
  lucide("palette", Lucide.Palette, R.string.icon_palette),
  lucide("wallet", Lucide.Wallet, R.string.icon_wallet),
  lucide("calendar", Lucide.Calendar, R.string.icon_calendar),
  lucide("clock", Lucide.Clock, R.string.icon_clock),
  lucide("flag", Lucide.Flag, R.string.icon_flag),
  lucide("bookmark", Lucide.Bookmark, R.string.icon_bookmark),
  lucide("tag", Lucide.Tag, R.string.icon_tag),
  lucide("users", Lucide.Users, R.string.icon_users),
  lucide("baby", Lucide.Baby, R.string.icon_baby),
  lucide("paw-print", Lucide.PawPrint, R.string.icon_paw_print),
  lucide("leaf", Lucide.Leaf, R.string.icon_leaf),
  lucide("gift", Lucide.Gift, R.string.icon_gift),
  lucide("inbox", Lucide.Inbox, R.string.icon_inbox),
  lucide("archive", Lucide.Archive, R.string.icon_archive),
  lucide("file-text", Lucide.FileText, R.string.icon_file_text),
  lucide("notebook", Lucide.Notebook, R.string.icon_notebook),
  lucide("pencil", Lucide.Pencil, R.string.icon_pencil),
  lucide("clipboard-list", Lucide.ClipboardList, R.string.icon_clipboard_list),
  lucide("list-checks", Lucide.ListChecks, R.string.icon_list_checks),
  lucide("target", Lucide.Target, R.string.icon_target),
  lucide("trophy", Lucide.Trophy, R.string.icon_trophy),
  lucide("rocket", Lucide.Rocket, R.string.icon_rocket),
  lucide("zap", Lucide.Zap, R.string.icon_zap),
  lucide("flame", Lucide.Flame, R.string.icon_flame),
  lucide("sun", Lucide.Sun, R.string.icon_sun),
  lucide("moon", Lucide.Moon, R.string.icon_moon),
  lucide("cloud", Lucide.Cloud, R.string.icon_cloud),
  lucide("umbrella", Lucide.Umbrella, R.string.icon_umbrella),
  lucide("snowflake", Lucide.Snowflake, R.string.icon_snowflake),
  lucide("mountain", Lucide.Mountain, R.string.icon_mountain),
  lucide("tree-pine", Lucide.TreePine, R.string.icon_tree_pine),
  lucide("flower-2", Lucide.Flower2, R.string.icon_flower_2),
  lucide("apple", Lucide.Apple, R.string.icon_apple),
  lucide("pizza", Lucide.Pizza, R.string.icon_pizza),
  lucide("cake", Lucide.Cake, R.string.icon_cake),
  lucide("wine", Lucide.Wine, R.string.icon_wine),
  lucide("shopping-bag", Lucide.ShoppingBag, R.string.icon_shopping_bag),
  lucide("credit-card", Lucide.CreditCard, R.string.icon_credit_card),
  lucide("piggy-bank", Lucide.PiggyBank, R.string.icon_piggy_bank),
  lucide("receipt", Lucide.Receipt, R.string.icon_receipt),
  lucide("building-2", Lucide.Building2, R.string.icon_building_2),
  lucide("stethoscope", Lucide.Stethoscope, R.string.icon_stethoscope),
  lucide("pill", Lucide.Pill, R.string.icon_pill),
  lucide("activity", Lucide.Activity, R.string.icon_activity),
  lucide("bike", Lucide.Bike, R.string.icon_bike),
  lucide("tent", Lucide.Tent, R.string.icon_tent),
  lucide("map", Lucide.Map, R.string.icon_map),
  lucide("map-pin", Lucide.MapPin, R.string.icon_map_pin),
  lucide("globe", Lucide.Globe, R.string.icon_globe),
  lucide("train-front", Lucide.TrainFront, R.string.icon_train_front),
  lucide("ship", Lucide.Ship, R.string.icon_ship),
  lucide("headphones", Lucide.Headphones, R.string.icon_headphones),
  lucide("film", Lucide.Film, R.string.icon_film),
  lucide("tv", Lucide.Tv, R.string.icon_tv),
  lucide("laptop", Lucide.Laptop, R.string.icon_laptop),
  lucide("smartphone", Lucide.Smartphone, R.string.icon_smartphone),
  lucide("wrench", Lucide.Wrench, R.string.icon_wrench),
  lucide("lock", Lucide.Lock, R.string.icon_lock),
  lucide("key", Lucide.Key, R.string.icon_key),
  lucide("bell", Lucide.Bell, R.string.icon_bell),
  lucide("mail", Lucide.Mail, R.string.icon_mail),
  lucide("message-circle", Lucide.MessageCircle, R.string.icon_message_circle),
  lucide("phone", Lucide.Phone, R.string.icon_phone),
  lucide("smile", Lucide.Smile, R.string.icon_smile),
  lucide("cat", Lucide.Cat, R.string.icon_cat),
  lucide("dog", Lucide.Dog, R.string.icon_dog),
  lucide("fish", Lucide.Fish, R.string.icon_fish),
  lucide("bird", Lucide.Bird, R.string.icon_bird),
  lucide("sprout", Lucide.Sprout, R.string.icon_sprout),
  lucide("brain", Lucide.Brain, R.string.icon_brain),
  lucide("puzzle", Lucide.Puzzle, R.string.icon_puzzle),
  lucide("guitar", Lucide.Guitar, R.string.icon_guitar),
  lucide("mic", Lucide.Mic, R.string.icon_mic),
  lucide("shirt", Lucide.Shirt, R.string.icon_shirt),
  lucide("gem", Lucide.Gem, R.string.icon_gem),
  lucide("sparkles", Lucide.Sparkles, R.string.icon_sparkles),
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
