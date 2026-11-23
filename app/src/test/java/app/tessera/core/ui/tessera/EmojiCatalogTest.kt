package app.tessera.core.ui.tessera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric: isAcceptableEmoji uses android.icu BreakIterator.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmojiCatalogTest {
  private val all = EmojiCatalog.flatMap { it.emojis }

  @Test fun hasEightCategoriesOfAtLeast20() {
    assertEquals(8, EmojiCatalog.size)
    EmojiCatalog.forEach { assertTrue("${it.label}: ${it.emojis.size}", it.emojis.size >= 20) }
  }

  @Test fun everyEmojiIsAcceptable() {
    val bad = all.filterNot(::isAcceptableEmoji)
    assertTrue("not acceptable: $bad", bad.isEmpty())
  }

  @Test fun noDuplicatesAcrossCategories() {
    assertEquals("duplicates: " + all.groupBy { it }.filter { it.value.size > 1 }.keys.toString(), all.size, all.toSet().size)
  }

  @Test fun aLoneTextStyleCodePointCarriesVariationSelector16() {
    val bad = all.filter { e ->
      val cp = e.codePointAt(0)
      Character.charCount(cp) == e.length && !android.icu.lang.UCharacter.hasBinaryProperty(cp, android.icu.lang.UProperty.EMOJI_PRESENTATION)
    }
    assertTrue("text-style without U+FE0F: $bad", bad.isEmpty())
  }

  @Test fun matchingIgnoresVariationSelector16() {
    assertTrue(emojiMatches("\u2708", "\u2708\uFE0F"))
    assertTrue(emojiMatches("\u2708\uFE0F", "\u2708"))
    assertTrue(!emojiMatches("\u2708", "\uD83D\uDE97"))
  }

  @Test fun theFilterDropsWhatTheFontLacksAndEmptyCategories() {
    val keep = EmojiCatalog.first().emojis.take(3).toSet()
    val cut = availableEmojiCategories { it in keep }
    assertEquals(1, cut.size)
    assertEquals(keep, cut.single().emojis.toSet())
  }
}
