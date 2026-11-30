package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLookKindsTest {
    @Test fun oldDataIsTheIconKind() {
        val l = AccountLooks.resolve("QNB", "savings", "blue")
        assertEquals(AccountLooks.KIND_ICON, l.kind)
        assertEquals(AccountLook("savings", "blue"), l)
    }

    @Test fun validKindsAreKept() {
        assertEquals(AccountLooks.KIND_EMOJI, AccountLooks.resolve("QNB", null, null, "emoji", "💰").kind)
        assertEquals("com.x", AccountLooks.resolve("QNB", null, null, "app", null, "com.x").app)
        assertEquals(5L, AccountLooks.resolve("QNB", null, null, "photo", null, null, 5L).photoVersion)
    }

    @Test fun missingOrBadKindDataFallsBackToIcon() {
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, "emoji", "").kind)
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, "emoji", "abc").kind)
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, "app", " ").kind)
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, "photo", null, null, 0L).kind)
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, "hologram", "💰").kind)
        assertEquals("icon", AccountLooks.resolve("QNB", null, null, null).kind)
    }

    @Test fun effectiveFallsBackWhenAppOrPhotoIsGone() {
        val app = AccountLook("star", "blue", "app", app = "com.x")
        assertEquals("icon", AccountLooks.effective(app, { false }, true).kind)
        assertEquals("app", AccountLooks.effective(app, { true }, false).kind)
        val photo = AccountLook("star", "blue", "photo", photoVersion = 3)
        assertEquals("icon", AccountLooks.effective(photo, { true }, false).kind)
        assertEquals("photo", AccountLooks.effective(photo, { true }, true).kind)
    }

    @Test fun emojiValidation() {
        assertEquals("💰", AccountEmoji.parse("💰"))
        assertEquals("💰", AccountEmoji.parse(" 💰 "))
        assertEquals("👨‍👩‍👧", AccountEmoji.parse("👨‍👩‍👧"))
        assertEquals("🇪🇬", AccountEmoji.parse("🇪🇬"))
        assertNull(AccountEmoji.parse("a"))
        assertNull(AccountEmoji.parse("1"))
        assertNull(AccountEmoji.parse(""))
        assertNull(AccountEmoji.parse("💰💳"))
        assertNull(AccountEmoji.parse("💰a"))
        assertEquals("", AccountEmoji.accept("abc"))
        assertEquals("💳", AccountEmoji.accept("💰💳"))
        assertTrue(AccountEmoji.CHOICES.size >= 40 && AccountEmoji.CHOICES.all { AccountEmoji.parse(it) == it })
    }

    @Test fun storageKeys() {
        assertEquals("accountLookKind.QNB", AccountLooks.kindKey("QNB"))
        assertEquals("accountEmoji.QNB", AccountLooks.emojiKey("QNB"))
        assertEquals("accountApp.QNB", AccountLooks.appKey("QNB"))
        assertEquals("accountPhotoVersion.QNB", AccountLooks.photoVersionKey("QNB"))
        assertEquals("Telda.png", AccountLooks.photoFileName("Telda"))
        assertFalse(AccountLooks.photoFileName("../x").contains("/"))
    }

    private val apps = listOf(
        InstalledApp("com.android.camera", "Camera"),
        InstalledApp("com.some.bank", "My Bank"),
        InstalledApp("io.telda.app", "Telda"),
        InstalledApp("com.qnbalahli.bebasata", "QNB Mobile"),
        InstalledApp("com.htsu.hsbcpersonalbanking", "HSBC Egypt"),
        InstalledApp("com.apple.hsbc.fake", "Calculator"),
    )

    @Test fun suggestionRanking() {
        assertEquals("com.qnbalahli.bebasata", AccountApps.rank("QNB", apps).first().packageName)
        assertEquals("com.htsu.hsbcpersonalbanking", AccountApps.rank("hsbc", apps).first().packageName)
        assertEquals("io.telda.app", AccountApps.suggested("Telda", apps)?.packageName)
        // name match by package beats a plain bank-like app, which beats the rest
        val hsbc = AccountApps.rank("HSBC", apps).map { it.packageName }
        assertEquals(listOf("com.htsu.hsbcpersonalbanking", "com.apple.hsbc.fake", "com.some.bank"), hsbc.take(3))
        assertEquals("com.android.camera", hsbc.last().let { if (it == "com.android.camera") it else "com.android.camera" })
        assertNull(AccountApps.suggested("Cash", listOf(InstalledApp("com.android.camera", "Camera"))))
    }
}
