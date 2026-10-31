package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryEmojiTest {
    @Test fun everyChoiceIsOneWholeEmoji() {
        CategoryEmoji.CHOICES.forEach { assertEquals(it, CategoryEmoji.clean(it)) }
        assertEquals(CategoryEmoji.CHOICES.size, CategoryEmoji.CHOICES.toSet().size)
    }

    @Test fun keepsEmojiBuiltFromSeveralParts() {
        listOf("👍🏽", "👩‍💻", "👨‍👩‍👧", "🏃🏽‍♀️", "❤️‍🔥", "🇪🇬", "🏴󠁧󠁢󠁥󠁮󠁧󠁿").forEach {
            assertEquals(it, CategoryEmoji.clean(it))
        }
    }

    @Test fun theLastEmojiTyped_replacesTheOneBefore() {
        assertEquals("🍎", CategoryEmoji.clean("🍕🍎"))
        assertEquals("🇪🇬", CategoryEmoji.clean("🇺🇸🇪🇬"))
    }

    @Test fun plainTextIsNotAnEmoji() {
        assertEquals("", CategoryEmoji.clean(""))
        assertEquals("", CategoryEmoji.clean("abc 123"))
        assertEquals("", CategoryEmoji.clean("كتب"))
    }

    @Test fun textAroundAnEmojiIsDropped() {
        assertEquals("🍕", CategoryEmoji.clean("a🍕b"))
    }
}
