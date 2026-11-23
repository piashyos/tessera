package app.tessera.core.ui.tessera

import android.graphics.Paint
import androidx.annotation.StringRes
import app.tessera.R

/** A tab of the emoji picker: its [label] and the emoji it holds (raw, before the device-font filter). */
class EmojiCategory(@param:StringRes val label: Int, val emojis: List<String>)

/**
 * The emoji picker's own set: 8 categories, nothing newer than Emoji 12 (Android 11 fonts draw it all),
 * no skin tones — one grapheme per entry, each passing [isAcceptableEmoji]. A lone code point that is
 * text-style by default carries U+FE0F (as keyboards write it), so it draws in colour like the rest.
 */
val EmojiCatalog: List<EmojiCategory> = listOf(
  cat(
    R.string.emoji_category_smileys,
    "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😍 🥰 😘 😗 😙 😚 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😲 😳 🥺 😨 😰 😢 😭 😱 😖 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖",
  ),
  cat(
    R.string.emoji_category_people,
    "👋 🤚 🖐️ ✋ 🖖 👌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 💪 🦾 👀 👁️ 👅 👄 🧠 🦷 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 👮 🕵️ 💂 👷 🤴 👸 🧙 🧚 🧛 🧜 🧝 🎅 🤶 🏃 💃 🕺 👪",
  ),
  cat(
    R.string.emoji_category_nature,
    "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🕷️ 🦂 🐢 🐍 🦎 🐙 🦑 🦐 🦀 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐘 🦒 🦓 🐪 🐑 🐐 🐕 🐈 🐇 🐿️ 🌵 🎄 🌲 🌳 🌴 🌱 🌿 🍀 🍁 🍂 🍃 🌷 🌹 🌺 🌸 🌼 🌻 🌞 🌝 🌙 ⭐ 🌟 ✨ ⚡ 🔥 🌈 ☀️ ⛅ ☁️ ❄️ 💧 🌊",
  ),
  cat(
    R.string.emoji_category_food,
    "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🍆 🥔 🥕 🌽 🌶️ 🥒 🥦 🍄 🥜 🍞 🥐 🥖 🥨 🧀 🥚 🍳 🥞 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍤 🍙 🍚 🍦 🍩 🍪 🎂 🍰 🧁 🍫 🍬 🍭 🍯 🥛 ☕ 🍵 🍶 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🧃 🥤",
  ),
  cat(
    R.string.emoji_category_activities,
    "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥅 🏒 🏑 🏏 ⛳ 🏹 🎣 🥊 🥋 ⛸️ 🎿 🛷 🏆 🥇 🥈 🥉 🏅 🎖️ 🎫 🎟️ 🎪 🎭 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🎲 🎯 🎳 🎮 🎰 🧩 🏋️ 🚴 🧘 🏊 ⛹️ 🤸 🏄",
  ),
  cat(
    R.string.emoji_category_travel,
    "🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚚 🚜 🏍️ 🚲 🛴 🚂 🚆 🚇 🚊 🚀 ✈️ 🛫 🛬 🚁 🛶 ⛵ 🚤 🚢 ⚓ ⛽ 🚦 🗺️ 🗿 🗽 🗼 🏰 🏯 🏟️ 🎡 🎢 🎠 ⛲ ⛱️ 🏖️ 🏝️ 🏜️ 🌋 ⛰️ 🏔️ 🗻 🏕️ ⛺ 🏠 🏡 🏢 🏥 🏦 🏨 🏪 🏫 🏭 ⛪ 🕌 🌃 🌆 🌇 🌉 🌍 🌎 🌏",
  ),
  cat(
    R.string.emoji_category_objects,
    "⌚ 📱 💻 ⌨️ 🖥️ 🖨️ 🖱️ 💾 💿 📷 📹 🎥 📞 ☎️ 📺 📻 ⏰ ⏳ 🔋 🔌 💡 🔦 🕯️ 💰 💳 💎 ⚖️ 🔧 🔨 ⚒️ 🛠️ ⛏️ 🔩 ⚙️ 🔫 💣 🔪 🛡️ 🔮 💊 💉 🧬 🔬 🔭 🧹 🧺 🧻 🚿 🛁 🔑 🗝️ 🚪 🛋️ 🛏️ 🎁 🎈 🎀 🎉 ✉️ 📧 📦 📜 📃 📄 📊 📈 📉 📋 📌 📍 📎 ✂️ 🗃️ 🗄️ 🗑️ 🔒 🔓 📝 ✏️ 🖊️ 🖌️ 🔍 📚 📖 🔖",
  ),
  cat(
    R.string.emoji_category_symbols,
    "❤️ 🧡 💛 💚 💙 💜 🖤 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 ☮️ ✝️ ☯️ ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ ⛎ 🆗 🆒 🆕 🆓 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🟤 🔶 🔷 ⭕ ❌ ❎ ✅ ✔️ ❗ ❓ ❕ ❔ ‼️ ⁉️ 💯 🔔 🔕 📣 💬 💭 ♻️ ⚜️ 🔱 ➕ ➖ ➗ ✖️ ♾️ ➡️ ⬅️ ⬆️ ⬇️ ↗️ ↘️ ↙️ ↖️ 🔄 ▶️ ⏸️ ⏹️ 🔀 🔁",
  ),
)

private fun cat(@StringRes label: Int, raw: String) = EmojiCategory(label, raw.split(" "))

/** Same emoji, ignoring U+FE0F: `✈` stored by an older version is the catalog's `✈️`. */
fun emojiMatches(a: String, b: String): Boolean = a.replace("\uFE0F", "") == b.replace("\uFE0F", "")

/** What the device font draws; a glyph-less emoji would show as a tofu box. */
private val DeviceFontPaint by lazy { Paint() }

/** [EmojiCatalog] cut to what [hasGlyph] accepts (the device font by default), empty categories dropped. */
fun availableEmojiCategories(hasGlyph: (String) -> Boolean = DeviceFontPaint::hasGlyph): List<EmojiCategory> =
  EmojiCatalog.map { c -> EmojiCategory(c.label, c.emojis.filter(hasGlyph)) }.filter { it.emojis.isNotEmpty() }

/** The device-font cut, computed once per process on first use (~600 `hasGlyph` calls: not for a popup that is closed). */
val deviceEmojiCategories: List<EmojiCategory> by lazy { availableEmojiCategories() }
