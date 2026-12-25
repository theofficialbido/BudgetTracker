package app.budgetsync.data

import android.database.sqlite.SQLiteDatabase
import app.budgetsync.TestDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The part of an import that runs before the current data is touched: unpacking, checking and updating the backup's database. */
@RunWith(RobolectricTestRunner::class)
class BackupStageTest {
    @get:Rule val folder = TemporaryFolder()

    private val staged: File get() = TestDb.context.getDatabasePath("budgetsync.db.import").also { it.parentFile!!.mkdirs() }

    /** The tables of version 9, with the accounts in the order an edited old database has them. */
    private fun versionNine(): File = folder.newFile("nine.db").also { file ->
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            listOf(
                "CREATE TABLE expenses (id TEXT NOT NULL, date TEXT NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL, amount REAL NOT NULL, " +
                    "createdAt INTEGER NOT NULL, account TEXT, toAccount TEXT, place TEXT NOT NULL DEFAULT '', source TEXT NOT NULL DEFAULT 'MANUAL', PRIMARY KEY(id))",
                "CREATE TABLE pending_sms (`key` TEXT NOT NULL, sender TEXT NOT NULL, amount REAL NOT NULL, merchant TEXT NOT NULL, receivedAt INTEGER NOT NULL, " +
                    "status TEXT NOT NULL, bodyHash INTEGER NOT NULL DEFAULT 0, incoming INTEGER NOT NULL DEFAULT 0, ipn INTEGER NOT NULL DEFAULT 0, " +
                    "sent INTEGER NOT NULL DEFAULT 0, kind TEXT NOT NULL DEFAULT '', account TEXT, toAccount TEXT, matchedExpenseId TEXT, PRIMARY KEY(`key`))",
                "CREATE TABLE custom_categories (name TEXT NOT NULL, planned REAL NOT NULL, emoji TEXT NOT NULL DEFAULT '', replaces TEXT NOT NULL DEFAULT '', PRIMARY KEY(name))",
                "CREATE TABLE month_closings (month TEXT NOT NULL, reset INTEGER NOT NULL, invested REAL NOT NULL, splurged REAL NOT NULL, PRIMARY KEY(month))",
                "CREATE TABLE plans (name TEXT NOT NULL, planned REAL NOT NULL, PRIMARY KEY(name))",
                "CREATE TABLE accounts (name TEXT NOT NULL, openingBalance REAL NOT NULL, openingDay TEXT NOT NULL, PRIMARY KEY(name))",
                "INSERT INTO expenses (id, date, category, description, amount, createdAt) VALUES ('e', '2026-01-02', 'Other', '', 12.35, 1)",
                "INSERT INTO accounts VALUES ('Cash', 5.0, '2026-01-01'), ('QNB', 7.5, '2026-01-01')",
            ).forEach { db.execSQL(it) }
            AppDatabase.MIGRATION_7_8.migrate(Statements(db))
            db.version = 9
        }
    }

    /** Lets a migration run on a plain database. */
    private class Statements(private val db: SQLiteDatabase) :
        androidx.sqlite.db.SupportSQLiteDatabase by java.lang.reflect.Proxy.newProxyInstance(
            Statements::class.java.classLoader, arrayOf(androidx.sqlite.db.SupportSQLiteDatabase::class.java), { _, m, _ -> error(m.name) },
        ) as androidx.sqlite.db.SupportSQLiteDatabase {
        override fun execSQL(sql: String) = db.execSQL(sql)
    }

    @Test fun anOldDatabaseIsBroughtUpToDateBeforeItIsTakenOver() {
        BackupImport.stage(TestDb.context, versionNine(), staged, fromLegacyBuild = true)
        SQLiteDatabase.openDatabase(staged.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(AppDatabase.VERSION, db.version)
            db.rawQuery("SELECT amount FROM expenses", null).use { assertTrue(it.moveToFirst()); assertEquals(12.35, it.getDouble(0), 0.0) }
            db.rawQuery("SELECT name, hub FROM accounts ORDER BY position", null).use {
                it.moveToFirst(); assertEquals("QNB" to 1, it.getString(0) to it.getInt(1))
                it.moveToNext(); assertEquals("Cash" to 0, it.getString(0) to it.getInt(1))
            }
        }
        assertFalse("nothing is left beside the file that is moved into place", File(staged.path + "-wal").exists())
    }

    @Test fun aDatabaseWithOtherTablesIsRefused() {
        // says it is current and has an expenses table, which used to be enough: the app then failed at every start
        val file = folder.newFile("other.db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.execSQL("CREATE TABLE expenses (id TEXT)"); it.version = AppDatabase.VERSION }
        val e = assertThrows(BackupException::class.java) { BackupImport.stage(TestDb.context, file, staged, fromLegacyBuild = false) }
        assertTrue(e.message!!.contains("Nothing was changed"))
    }

    @Test fun aFileThatIsNoDatabaseIsRefused() {
        val file = folder.newFile("text.db").also { it.writeText("not a database ".repeat(500)) }
        assertThrows(BackupException::class.java) { BackupImport.stage(TestDb.context, file, staged, fromLegacyBuild = false) }
    }

    @Test fun anEntryThatUnpacksTooLargeIsRefused() {
        val zip = folder.newFile("bomb.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("manifest.json"))
            repeat(33) { out.write(ByteArray(64 * 1024)) }
            out.closeEntry()
        }
        assertTrue(zip.length() < 10_000)
        val e = assertThrows(BackupException::class.java) { BackupImport.unpack(zip.inputStream(), folder.newFolder("out")) }
        assertTrue(e.message!!.contains("too large"))
    }
}
