package app.budgetsync

import android.content.Context
import app.budgetsync.data.AccountSetting
import app.budgetsync.data.Accounts
import app.budgetsync.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/** A fresh app database for a Robolectric test, with a main account, Savings and Cash. */
object TestDb {
    val context: Context get() = RuntimeEnvironment.getApplication()

    fun open(): AppDatabase {
        forget()
        val db = AppDatabase.get(context)
        runBlocking {
            db.accountDao().allNow().forEach { db.accountDao().delete(it.name) }
            listOf(Accounts.MAIN, "Savings", Accounts.CASH).forEachIndexed { i, name ->
                db.accountDao().upsert(AccountSetting(name, 0.0, "2026-01-01", position = i, hub = i == 0))
            }
            Accounts.refresh(context)
        }
        return db
    }

    /** The app keeps one database for its whole life; each test needs its own. */
    fun forget() {
        val field = AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (field.get(null) as AppDatabase?)?.close()
        field.set(null, null)
    }
}
