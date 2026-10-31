package com.bido.budgetsync.data

/** The emoji a category can wear: a short list to pick from, and a check on anything typed from the keyboard. */
object CategoryEmoji {
    val CHOICES = listOf(
        "🍔", "🍕", "☕", "🍎", "🛒", "🍽️", "🚗", "🚕",
        "⛽", "🚌", "✈️", "🏠", "💡", "💧", "📱", "🌐",
        "🧹", "🔧", "💊", "🏥", "🏋️", "💇", "🧴", "👕",
        "👟", "🎮", "🎬", "🎵", "📚", "🎓", "🎁", "🎉",
        "👶", "🐾", "❤️", "💰", "💳", "🏦", "📈", "🧾",
    )

    private const val VARIATION_SELECTOR = 0xFE0F
    private const val JOINER = 0x200D
    private val SKIN_TONES = 0x1F3FB..0x1F3FF
    private val TAGS = 0xE0020..0xE007F          // the letters inside the England, Scotland and Wales flags
    private val FLAG_LETTERS = 0x1F1E6..0x1F1FF

    private fun isEmoji(c: Int) = c in 0x1F000..0x1FAFF || c in 0x2300..0x23FF || c in 0x2600..0x27BF || c in 0x2B00..0x2BFF

    /** The last whole emoji in [text], or "" if there is none. The last wins, so typing a new one replaces the old one. */
    fun clean(text: String): String {
        var last = ""
        var i = 0
        while (i < text.length) {
            val first = text.codePointAt(i)
            val start = i
            i += Character.charCount(first)
            if (!isEmoji(first)) continue
            if (first in FLAG_LETTERS && i < text.length && text.codePointAt(i) in FLAG_LETTERS) i += 2
            while (i < text.length) {
                val next = text.codePointAt(i)
                val width = Character.charCount(next)
                when {
                    next == VARIATION_SELECTOR || next in SKIN_TONES || next in TAGS -> i += width
                    next == JOINER && i + width < text.length && isEmoji(text.codePointAt(i + width)) ->
                        i += width + Character.charCount(text.codePointAt(i + width))
                    else -> break
                }
            }
            last = text.substring(start, i)
        }
        return last
    }
}
