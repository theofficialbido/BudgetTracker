package com.bido.budgetsync.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT 100")
    fun recent(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses ORDER BY createdAt DESC")
    fun all(): Flow<List<Expense>>

    /** Every entry once (the widget and alerts have no flow to watch). */
    @Query("SELECT * FROM expenses")
    suspend fun allNow(): List<Expense>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(expense: Expense)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(expenses: List<Expense>)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun get(id: String): Expense?

    @Query("UPDATE expenses SET date = :date, category = :category, description = :description, amount = :amount WHERE id = :id")
    suspend fun edit(id: String, date: String, category: String, description: String, amount: Double): Int

    @Query("UPDATE expenses SET category = :to WHERE category = :from COLLATE NOCASE")
    suspend fun renameCategory(from: String, to: String)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: String): Int
}

@Dao
interface CustomCategoryDao {
    @Query("SELECT * FROM custom_categories ORDER BY name COLLATE NOCASE")
    fun all(): Flow<List<CustomCategory>>

    @Query("SELECT * FROM custom_categories")
    suspend fun allNow(): List<CustomCategory>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CustomCategory): Long

    @Query("SELECT * FROM custom_categories WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun find(name: String): CustomCategory?

    @Query("DELETE FROM custom_categories WHERE name = :name COLLATE NOCASE")
    suspend fun delete(name: String)
}

@Dao
interface MonthClosingDao {
    @Query("SELECT * FROM month_closings")
    fun all(): Flow<List<MonthClosing>>

    @Query("SELECT * FROM month_closings")
    suspend fun allNow(): List<MonthClosing>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(closing: MonthClosing)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(closing: MonthClosing)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plans")
    fun all(): Flow<List<PlanOverride>>

    @Query("SELECT * FROM plans")
    suspend fun allNow(): List<PlanOverride>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plan: PlanOverride)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(plan: PlanOverride)

    @Query("UPDATE OR REPLACE plans SET name = :to WHERE name = :from COLLATE NOCASE")
    suspend fun rename(from: String, to: String)
}

@Dao
abstract class PendingSmsDao {
    @Query("SELECT * FROM pending_sms WHERE status = 'PENDING' ORDER BY receivedAt DESC")
    abstract fun pending(): Flow<List<PendingSms>>

    @Query(
        "SELECT COUNT(*) FROM pending_sms WHERE sender = :sender AND bodyHash = :hash " +
            "AND ABS(receivedAt - :at) < ${PendingSms.SAME_MESSAGE_WINDOW_MS}"
    )
    abstract suspend fun countSame(sender: String, hash: Int, at: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(sms: PendingSms): Long

    /** Check and insert in one transaction so the receiver and an inbox scan running together cannot both add the message. */
    @Transaction
    open suspend fun insertIfNew(sms: PendingSms): Boolean {
        if (countSame(sms.sender, sms.bodyHash, sms.receivedAt) > 0) return false
        return insert(sms) != -1L
    }

    @Query("UPDATE pending_sms SET status = :status WHERE `key` = :key")
    abstract suspend fun setStatus(key: String, status: String)

    /** The item already made from this message, when it was seen before. */
    @Query(
        "SELECT * FROM pending_sms WHERE sender = :sender AND bodyHash = :hash " +
            "AND ABS(receivedAt - :at) < ${PendingSms.SAME_MESSAGE_WINDOW_MS} LIMIT 1"
    )
    abstract suspend fun findSame(sender: String, hash: Int, at: Long): PendingSms?
}

@Dao
abstract class MessageLogDao {
    @Query(
        "SELECT COUNT(*) FROM message_log WHERE source = :source AND sender = :sender AND bodyHash = :hash " +
            "AND ABS(receivedAt - :at) < ${PendingSms.SAME_MESSAGE_WINDOW_MS}"
    )
    abstract suspend fun countSame(source: String, sender: String, hash: Int, at: Long): Int

    @Insert
    abstract suspend fun insert(message: LoggedMessage): Long

    /** Logs a message once, however many times it is seen (broadcast, inbox scan, notification repost). */
    @Transaction
    open suspend fun insertIfNew(message: LoggedMessage): Boolean {
        if (countSame(message.source, message.sender, message.bodyHash, message.receivedAt) > 0) return false
        insert(message)
        return true
    }

    @Query(
        "UPDATE message_log SET outcome = :outcome, finalAmount = :amount, finalDescription = :description, " +
            "finalCategory = :category WHERE pendingKey = :pendingKey"
    )
    abstract suspend fun setOutcome(pendingKey: String, outcome: String, amount: Double?, description: String, category: String)

    @Query("SELECT * FROM message_log ORDER BY receivedAt")
    abstract suspend fun all(): List<LoggedMessage>

    @Query("SELECT COUNT(*) FROM message_log")
    abstract fun count(): Flow<Int>

    /** Keeps the newest [keep] messages. */
    @Query("DELETE FROM message_log WHERE id NOT IN (SELECT id FROM message_log ORDER BY id DESC LIMIT :keep)")
    abstract suspend fun trim(keep: Int)

    @Query("DELETE FROM message_log")
    abstract suspend fun clear()
}

@Database(
    entities = [Expense::class, PendingSms::class, CustomCategory::class, MonthClosing::class, PlanOverride::class, LoggedMessage::class],
    version = 8,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao
    abstract fun pendingSmsDao(): PendingSmsDao
    abstract fun customCategoryDao(): CustomCategoryDao
    abstract fun monthClosingDao(): MonthClosingDao
    abstract fun planDao(): PlanDao
    abstract fun messageLogDao(): MessageLogDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** Adds the training log of messages read; nothing existing changes. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `message_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `source` TEXT NOT NULL, " +
                        "`sender` TEXT NOT NULL, `receivedAt` INTEGER NOT NULL, `bodyHash` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                        "`channel` TEXT NOT NULL, `reason` TEXT NOT NULL, `amount` REAL, `merchant` TEXT NOT NULL, " +
                        "`incoming` INTEGER NOT NULL, `ipn` INTEGER NOT NULL, `pendingKey` TEXT NOT NULL, `outcome` TEXT NOT NULL, " +
                        "`finalAmount` REAL, `finalDescription` TEXT NOT NULL, `finalCategory` TEXT NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_log_pendingKey` ON `message_log` (`pendingKey`)")
            }
        }

        /** Lets a bank message be incoming money (an IPN transfer, salary); messages already waiting stay spending. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending_sms ADD COLUMN incoming INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pending_sms ADD COLUMN ipn INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Lets a built-in category be renamed; every category keeps its current name. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_categories ADD COLUMN replaces TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Lets a category have an emoji; categories already saved keep their standard icon. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_categories ADD COLUMN emoji TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Drops the columns that tracked what was sent to the laptop. Every row is kept. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE expenses_new (id TEXT NOT NULL, date TEXT NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL, " +
                        "amount REAL NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id))"
                )
                db.execSQL("INSERT INTO expenses_new SELECT id, date, category, description, amount, createdAt FROM expenses")
                db.execSQL("DROP TABLE expenses")
                db.execSQL("ALTER TABLE expenses_new RENAME TO expenses")

                db.execSQL("CREATE TABLE month_closings_new (month TEXT NOT NULL, reset INTEGER NOT NULL, invested REAL NOT NULL, splurged REAL NOT NULL, PRIMARY KEY(month))")
                db.execSQL("INSERT INTO month_closings_new SELECT month, reset, invested, splurged FROM month_closings")
                db.execSQL("DROP TABLE month_closings")
                db.execSQL("ALTER TABLE month_closings_new RENAME TO month_closings")

                db.execSQL("CREATE TABLE plans_new (name TEXT NOT NULL, planned REAL NOT NULL, PRIMARY KEY(name))")
                db.execSQL("INSERT INTO plans_new SELECT name, planned FROM plans")
                db.execSQL("DROP TABLE plans")
                db.execSQL("ALTER TABLE plans_new RENAME TO plans")

                db.execSQL("CREATE TABLE custom_categories_new (name TEXT NOT NULL, planned REAL NOT NULL, PRIMARY KEY(name))")
                db.execSQL("INSERT INTO custom_categories_new SELECT name, planned FROM custom_categories")
                db.execSQL("DROP TABLE custom_categories")
                db.execSQL("ALTER TABLE custom_categories_new RENAME TO custom_categories")
            }
        }

        /** Adds the month-end decisions and in-app plans; existing data is untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS month_closings (month TEXT NOT NULL, reset INTEGER NOT NULL, " +
                        "invested REAL NOT NULL, splurged REAL NOT NULL, synced INTEGER NOT NULL, PRIMARY KEY(month))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS plans (name TEXT NOT NULL, planned REAL NOT NULL, synced INTEGER NOT NULL, PRIMARY KEY(name))"
                )
            }
        }

        /** Keeps queued entries: adds the new columns/table and removes duplicate pending SMS rows already saved. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN inCache INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE expenses SET inCache = synced")
                db.execSQL("ALTER TABLE pending_sms ADD COLUMN bodyHash INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS custom_categories (name TEXT NOT NULL, planned REAL NOT NULL, " +
                        "synced INTEGER NOT NULL, PRIMARY KEY(name))"
                )
                db.execSQL(
                    "DELETE FROM pending_sms WHERE EXISTS (SELECT 1 FROM pending_sms p2 WHERE p2.sender = pending_sms.sender " +
                        "AND p2.amount = pending_sms.amount AND p2.merchant = pending_sms.merchant " +
                        "AND ABS(p2.receivedAt - pending_sms.receivedAt) < ${PendingSms.SAME_MESSAGE_WINDOW_MS} " +
                        "AND p2.rowid < pending_sms.rowid)"
                )
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "budgetsync.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build().also { instance = it }
        }
    }
}
