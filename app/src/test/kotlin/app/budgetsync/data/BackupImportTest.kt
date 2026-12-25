package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupImportTest {
    private fun manifest(format: String = "budgetsync-backup", formatVersion: Int = 1, dbVersion: Int = 10) =
        """{"format":"$format","formatVersion":$formatVersion,"package":"com.bido.budgetsync","appVersionName":"1.24",""" +
            """"appVersionCode":123,"dbVersion":$dbVersion,"createdAt":1760000000000,"entries":42}"""

    @Test fun validManifestIsRead() {
        val m = BackupImport.parseManifest(manifest())
        assertEquals("1.24", m.appVersionName)
        assertEquals(123L, m.appVersionCode)
        assertEquals(10, m.dbVersion)
        assertEquals(1760000000000L, m.createdAt)
        assertEquals(42, m.entries)
    }

    @Test fun oldestAndCurrentDatabaseVersionsAreAccepted() {
        assertEquals(1, BackupImport.parseManifest(manifest(dbVersion = 1)).dbVersion)
        assertEquals(AppDatabase.VERSION, BackupImport.parseManifest(manifest(dbVersion = AppDatabase.VERSION)).dbVersion)
    }

    @Test fun wrongFormatIsRejected() {
        assertThrows(BackupException::class.java) { BackupImport.parseManifest(manifest(format = "something-else")) }
        assertThrows(BackupException::class.java) { BackupImport.parseManifest("not json") }
        assertThrows(BackupException::class.java) { BackupImport.parseManifest("{}") }
    }

    @Test fun newerDatabaseVersionIsRejectedWithAClearMessage() {
        val e = assertThrows(BackupException::class.java) { BackupImport.parseManifest(manifest(dbVersion = AppDatabase.VERSION + 1)) }
        assertTrue(e.message!!.contains("newer version"))
        assertTrue(e.message!!.contains("update BudgetSync"))
    }

    @Test fun invalidDatabaseVersionsAndFormatVersionsAreRejected() {
        assertThrows(BackupException::class.java) { BackupImport.parseManifest(manifest(dbVersion = 0)) }
        assertThrows(BackupException::class.java) { BackupImport.parseManifest(manifest(formatVersion = 0)) }
        val e = assertThrows(BackupException::class.java) { BackupImport.parseManifest(manifest(formatVersion = 2)) }
        assertTrue(e.message!!.contains("newer version"))
    }

    @Test fun prefsOfEveryTypeAreDecoded() {
        val json = """{
            "themePreset":{"t":"s","v":"emerald"},
            "smsEnabled":{"t":"b","v":true},
            "reminderHour":{"t":"i","v":20},
            "lastScanMs":{"t":"l","v":1760000000123},
            "someFloat":{"t":"f","v":1.5},
            "senders":{"t":"ss","v":["QNB","Telda"]}
        }"""
        val p = BackupImport.decodePrefs(json)
        assertEquals("emerald", p["themePreset"])
        assertEquals(true, p["smsEnabled"])
        assertEquals(20, p["reminderHour"])
        assertEquals(1760000000123L, p["lastScanMs"])
        assertEquals(1.5f, p["someFloat"])
        assertEquals(setOf("QNB", "Telda"), p["senders"])
        assertTrue(p["reminderHour"] is Int)
        assertTrue(p["lastScanMs"] is Long)
        assertTrue(p["someFloat"] is Float)
    }

    @Test fun unknownTypesAreSkippedAndDamagedValuesRejected() {
        assertFalse(BackupImport.decodePrefs("""{"x":{"t":"zz","v":1}}""").containsKey("x"))
        assertThrows(BackupException::class.java) { BackupImport.decodePrefs("""{"x":{"t":"i","v":"abc"}}""") }
        assertThrows(BackupException::class.java) { BackupImport.decodePrefs("nope") }
    }

    @Test fun aSettingOfTheWrongTypeIsRejected() {
        // Prefs would fail on these every time the app opens
        listOf(
            """{"smsEnabled":{"t":"s","v":"true"}}""", """{"reminderHour":{"t":"l","v":20}}""", """{"senders":{"t":"s","v":"Bank"}}""",
            """{"lastScanMs":{"t":"i","v":5}}""", """{"dayTotals":{"t":"s","v":"on"}}""", """{"accountIcon.Cash":{"t":"i","v":5}}""", """{"accountPhotoVersion.Cash":{"t":"s","v":"5"}}""",
        ).forEach { assertThrows(it, BackupException::class.java) { BackupImport.decodePrefs(it) } }
        assertEquals(5L, BackupImport.decodePrefs("""{"balanceCheckedAt.Cash":{"t":"l","v":5}}""")["balanceCheckedAt.Cash"])
    }

    @Test fun pairingCodeAndStateKeysAreNeverImported() {
        val json = """{
            "token":{"t":"s","v":"secret"},
            "sampleLoaded":{"t":"b","v":true},
            "updateAuto":{"t":"b","v":false},
            "updateSkipped":{"t":"s","v":"1.9"},
            "cachedState":{"t":"s","v":"{}"},
            "lastSyncOkMs":{"t":"l","v":5},
            "lastSyncTryMs":{"t":"l","v":6},
            "host":{"t":"s","v":"192.168.1.5"}
        }"""
        assertEquals(setOf("host"), BackupImport.decodePrefs(json).keys)
        assertFalse(BackupImport.isImportableKey("token"))
        assertFalse(BackupImport.isImportableKey(Prefs.TOKEN_SEALED))
        assertFalse(BackupImport.isImportableKey("updateFound"))
        assertFalse(BackupImport.isImportableKey("askedNotifications"))
        assertTrue(BackupImport.isImportableKey("accountColor.QNB"))
    }

    @Test fun acceptedEntriesAreClassified() {
        assertEquals(BackupImport.Slot(BackupImport.Kind.MANIFEST), BackupImport.classifyEntry("manifest.json"))
        assertEquals(BackupImport.Slot(BackupImport.Kind.DATABASE), BackupImport.classifyEntry("budgetsync.db"))
        assertEquals(BackupImport.Slot(BackupImport.Kind.PREFS), BackupImport.classifyEntry("prefs.json"))
        assertEquals(BackupImport.Slot(BackupImport.Kind.PHOTO, "QNB.png"), BackupImport.classifyEntry("account_looks/QNB.png"))
    }

    @Test fun otherEntriesAreIgnored() {
        assertNull(BackupImport.classifyEntry("account_looks/"))
        assertNull(BackupImport.classifyEntry("account_looks/sub/x.png"))
        assertNull(BackupImport.classifyEntry("budgetsync.db-wal"))
        assertNull(BackupImport.classifyEntry("notes.txt"))
    }

    @Test fun zipSlipNamesAreRejected() {
        listOf(
            "../evil.db", "account_looks/../../evil.png", "account_looks/..", "/etc/passwd", "\\windows\\x",
            "account_looks\\x.png", "a/b\\c", "manifest..json",
        ).forEach { name ->
            assertThrows(name, BackupException::class.java) { BackupImport.classifyEntry(name) }
        }
    }

    @Test fun legacyBuildIsRecognisedByItsPackage() {
        assertTrue(BackupImport.parseManifest(manifest()).fromLegacyBuild)
        assertFalse(BackupImport.parseManifest(manifest().replace("com.bido.budgetsync", "app.budgetsync")).fromLegacyBuild)
    }

    @Test fun legacyAccountsAreRewrittenInTheirOldOrder() {
        val sql = BackupImport.legacyAccountOrderSql()
        assertEquals(4, sql.size)
        assertTrue(sql[2].contains("WHEN 'qnb' THEN 0 WHEN 'hsbc' THEN 1 WHEN 'telda' THEN 2 WHEN 'cash' THEN 3 ELSE 4"))
    }
}
