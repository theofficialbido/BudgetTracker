package app.budgetsync.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.budgetsync.TestDb
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Updates a version 1 database (its tables written out from what the first migration expects) through every migration. Room
 * checks the result against the current entities when it opens, so a migration that forgets a column or default fails here.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val name = "migration-test.db"

    @After fun clean() { TestDb.context.deleteDatabase(name) }

    private fun versionOne() {
        val file = TestDb.context.getDatabasePath(name).also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE expenses (id TEXT NOT NULL, date TEXT NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL, " +
                    "amount REAL NOT NULL, synced INTEGER NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id))"
            )
            db.execSQL(
                "CREATE TABLE pending_sms (`key` TEXT NOT NULL, sender TEXT NOT NULL, amount REAL NOT NULL, merchant TEXT NOT NULL, " +
                    "receivedAt INTEGER NOT NULL, status TEXT NOT NULL, PRIMARY KEY(`key`))"
            )
            db.execSQL("INSERT INTO expenses VALUES ('a', '2026-01-02', 'Groceries', 'Market', 120.35, 1, 5)")
            db.execSQL("INSERT INTO expenses VALUES ('xlsx-1', '2026-01-03', 'Other', '', 10.0, 0, 6)")
            db.execSQL("INSERT INTO pending_sms VALUES ('k1', 'SampleBank', 50.0, 'Shop', 1000, 'PENDING')")
            db.execSQL("INSERT INTO pending_sms VALUES ('k2', 'SampleBank', 50.0, 'Shop', 2000, 'PENDING')")   // seen twice
            db.version = 1
        }
    }

    @Test fun everyMigrationKeepsTheDataAndEndsAtTheCurrentTables() = runBlocking {
        versionOne()
        val db = Room.databaseBuilder(TestDb.context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            val rows = db.expenseDao().allNow().sortedBy { it.id }
            assertEquals(listOf("a", "xlsx-1"), rows.map { it.id })
            assertEquals(120.35, rows[0].amount, 0.0)
            assertEquals(Expense.SOURCE_MANUAL, rows[0].source)
            assertNull(rows[0].account)
            assertEquals(Expense.SOURCE_LEGACY, rows[1].source)
            assertEquals(listOf("k1"), db.pendingSmsDao().pendingNow().map { it.key })
            val accounts = db.accountDao().allNow()
            assertEquals(listOf(Accounts.MAIN, Accounts.CASH), accounts.map { it.name })
            assertEquals(listOf(true, false), accounts.map { it.hub })
            assertTrue(db.debtDao().allNow().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun thereIsOneMigrationForEveryVersion() {
        assertEquals((1 until AppDatabase.VERSION).map { it to it + 1 }, AppDatabase.MIGRATIONS.map { it.startVersion to it.endVersion })
    }
}
