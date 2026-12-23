package app.budgetsync.data

import android.content.Context
import androidx.room.withTransaction
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Invented data for trying the app (and for screenshots): three accounts, about two months of entries with made-up
 * merchants, a monthly income, a transfer, category budgets and a few items waiting in To review.
 *
 * Everything it adds is recognisable: entries have ids starting [ID_PREFIX] and waiting items keys starting [KEY_PREFIX], so
 * [clear] removes exactly those, the budgets it set and the accounts it made. It is only offered while the app holds nothing
 * of the user's own ([canLoad]), so it never mixes silently with real data.
 */
object SampleData {
    const val ID_PREFIX = "sample-"
    const val KEY_PREFIX = "sample|"
    const val SAVINGS = "Savings"

    /** The accounts' opening balances, from the first day of last month. */
    private const val MAIN_OPENING = 18_500.0
    private const val SAVINGS_OPENING = 62_000.0
    private const val CASH_OPENING = 2_500.0

    /** Monthly budgets for the built-in categories. */
    val PLANS: Map<String, Double> = linkedMapOf(
        "Groceries" to 4000.0, "Dining out" to 1100.0, "Transport" to 1200.0, "Bills" to 3000.0, "Shopping" to 2000.0,
        "Health" to 800.0, "Entertainment" to 900.0, "Subscriptions" to 500.0, "Other" to 600.0,
    )

    /** The id for an entry confirmed from the waiting item [pendingKey]: one made from a sample item is sample data too. */
    fun entryId(pendingKey: String): String = (if (isSample(pendingKey)) ID_PREFIX else "") + UUID.randomUUID()

    fun isSample(pendingKey: String): Boolean = pendingKey.startsWith(KEY_PREFIX)

    /**
     * Whether [a] still has the balance the sample data gave it. [openingDay] is the day it was loaded with (empty when not
     * known): with it an account is recognised under a new name too.
     */
    fun hasSampleOpening(a: AccountSetting, openingDay: String): Boolean = when {
        a.name.equals(MAIN, true) && a.openingBalance == MAIN_OPENING -> true
        a.name.equals(SAVINGS, true) && a.openingBalance == SAVINGS_OPENING -> true
        a.name.equals(CASH, true) && a.openingBalance == CASH_OPENING -> true
        else -> openingDay.isNotEmpty() && a.openingDay == openingDay && a.openingBalance in setOf(MAIN_OPENING, SAVINGS_OPENING, CASH_OPENING)
    }

    data class Built(
        val accounts: List<AccountSetting>,
        val expenses: List<Expense>,
        val plans: List<PlanOverride>,
        val pending: List<PendingSms>,
    )

    private data class Row(val category: String, val place: String, val amount: Double, val account: String, val day: Int)

    private const val MAIN = Accounts.MAIN
    private const val CASH = Accounts.CASH

    // Last month: the day of the month each entry falls on.
    private val LAST_MONTH = listOf(
        Row("Bills", "Delta Power", 640.0, MAIN, 3),
        Row("Bills", "Skyline Internet", 450.0, MAIN, 4),
        Row("Subscriptions", "StreamBox", 180.0, MAIN, 8),
        Row("Subscriptions", "Cloudnotes", 90.0, MAIN, 8),
        Row("Groceries", "Green Basket Market", 820.0, MAIN, 6),
        Row("Groceries", "Fresh Corner", 540.0, CASH, 13),
        Row("Groceries", "Green Basket Market", 960.0, MAIN, 20),
        Row("Groceries", "Daily Bakery", 180.0, CASH, 25),
        Row("Dining out", "Olive & Thyme", 420.0, MAIN, 9),
        Row("Dining out", "Brew Lab Coffee", 95.0, CASH, 15),
        Row("Dining out", "Noodle House", 310.0, MAIN, 22),
        Row("Transport", "CityRide", 120.0, MAIN, 7),
        Row("Transport", "Metro top-up", 200.0, CASH, 14),
        Row("Transport", "Quick Fuel", 650.0, MAIN, 21),
        Row("Shopping", "Urban Threads", 780.0, MAIN, 11),
        Row("Health", "Wellness Pharmacy", 240.0, MAIN, 17),
        Row("Entertainment", "Starlight Cinema", 260.0, MAIN, 18),
    )

    // This month: how many days before today each entry falls (never before the 1st).
    private val THIS_MONTH = listOf(
        Row("Bills", "Delta Power", 610.0, MAIN, 0),
        Row("Bills", "Skyline Internet", 450.0, MAIN, 1),
        Row("Subscriptions", "StreamBox", 180.0, MAIN, 2),
        Row("Subscriptions", "Cloudnotes", 90.0, MAIN, 2),
        Row("Groceries", "Green Basket Market", 890.0, MAIN, 3),
        Row("Groceries", "Fresh Corner", 410.0, CASH, 5),
        Row("Groceries", "Green Basket Market", 1020.0, MAIN, 8),
        Row("Dining out", "Olive & Thyme", 480.0, MAIN, 4),
        Row("Dining out", "Brew Lab Coffee", 85.0, CASH, 6),
        Row("Dining out", "Noodle House", 360.0, MAIN, 9),
        Row("Transport", "CityRide", 140.0, MAIN, 1),
        Row("Transport", "Quick Fuel", 600.0, MAIN, 7),
        Row("Shopping", "Urban Threads", 1240.0, MAIN, 10),
        Row("Health", "Wellness Pharmacy", 310.0, MAIN, 12),
        Row("Entertainment", "Starlight Cinema", 280.0, MAIN, 11),
    )

    fun build(today: LocalDate, nowMs: Long = System.currentTimeMillis()): Built {
        val thisFirst = today.withDayOfMonth(1)
        val lastFirst = thisFirst.minusMonths(1)
        val out = ArrayList<Expense>()
        fun add(date: LocalDate, category: String, description: String, amount: Double, account: String, toAccount: String? = null, place: String = "") {
            val n = out.size
            out += Expense(
                id = "$ID_PREFIX${n + 1}", date = date.toString(), category = category, description = description, amount = amount,
                createdAt = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + n * 1000L,
                account = account, toAccount = toAccount, place = place,
            )
        }
        add(lastFirst, Calc.INCOME, "Monthly salary", 25_000.0, MAIN, place = "Northwind Studio")
        add(lastFirst.plusDays(4), Calc.TRANSFER, "To savings", 3_000.0, MAIN, SAVINGS)
        LAST_MONTH.forEach { r ->
            add(lastFirst.withDayOfMonth(minOf(r.day, lastFirst.lengthOfMonth())), r.category, r.place, r.amount, r.account, place = r.place)
        }
        add(thisFirst, Calc.INCOME, "Monthly salary", 25_000.0, MAIN, place = "Northwind Studio")
        THIS_MONTH.forEach { r ->
            add(maxOf(thisFirst, today.minusDays(r.day.toLong())), r.category, r.place, r.amount, r.account, place = r.place)
        }

        val accounts = listOf(
            AccountSetting(MAIN, MAIN_OPENING, lastFirst.toString(), position = 0, hub = true),
            AccountSetting(SAVINGS, SAVINGS_OPENING, lastFirst.toString(), position = 1),
            AccountSetting(CASH, CASH_OPENING, lastFirst.toString(), position = 2),
        )

        val hour = 3_600_000L
        fun waiting(i: Int, merchant: String, amount: Double, incoming: Boolean = false) = PendingSms(
            key = "$KEY_PREFIX${nowMs - i * hour}|$i", sender = "SampleBank", amount = amount, merchant = merchant,
            receivedAt = nowMs - i * hour, bodyHash = 1000 + i, incoming = incoming, account = MAIN, cardRef = "4821",
        )
        val pending = listOf(
            waiting(1, "Green Basket Market", 735.0),
            waiting(3, "CityRide", 95.0),
            waiting(5, "Olive & Thyme", 560.0),
            waiting(8, "Freelance payment", 1_800.0, incoming = true),
        )
        return Built(accounts, out, PLANS.map { PlanOverride(it.key, it.value) }, pending)
    }

    /** Sample data may only be loaded into an empty app: no entries, waiting items, debts or budgets, and only the starting accounts untouched. */
    suspend fun canLoad(db: AppDatabase): Boolean {
        val starting = setOf(Accounts.MAIN.lowercase(), Accounts.CASH.lowercase())
        return db.expenseDao().allNow().isEmpty() && db.pendingSmsDao().pendingNow().isEmpty() && db.planDao().allNow().isEmpty() &&
            db.customCategoryDao().allNow().isEmpty() && db.debtDao().allNow().isEmpty() &&
            db.accountDao().allNow().all { it.name.lowercase() in starting && it.openingBalance == 0.0 }
    }

    /** Loads the sample data; returns false (changing nothing) when the app already holds data of its own. */
    suspend fun load(context: Context): Boolean {
        val db = AppDatabase.get(context)
        val built = build(LocalDate.now())
        val done = db.withTransaction {
            if (!canLoad(db)) return@withTransaction false
            built.accounts.forEach { db.accountDao().upsert(it) }
            built.plans.forEach { db.planDao().upsert(it) }
            db.expenseDao().insertAll(built.expenses)
            built.pending.forEach { db.pendingSmsDao().insert(it) }
            true
        }
        if (done) Prefs(context).run {
            sampleLoaded = true
            sampleOpeningDay = built.accounts.first().openingDay
        }
        return done
    }

    /**
     * Removes the sample entries (also those confirmed from its waiting items), waiting items and budgets. Savings goes too,
     * unless entries of the user's own use it; the accounts that stay, renamed or not, go back to a 0 balance (only if still
     * at the sample's balance).
     */
    suspend fun clear(context: Context) {
        val db = AppDatabase.get(context)
        val prefs = Prefs(context)
        db.withTransaction {
            db.expenseDao().deleteSample()
            db.pendingSmsDao().deleteSample()
            PLANS.keys.forEach { db.planDao().delete(it) }
            val today = LocalDate.now().toString()
            if (db.expenseDao().countForAccount(SAVINGS) == 0) {
                db.accountDao().delete(SAVINGS)
                prefs.renameAccount(SAVINGS, null)
            }
            db.accountDao().allNow().filter { hasSampleOpening(it, prefs.sampleOpeningDay) }
                .forEach { db.accountDao().setOpening(it.name, 0.0, today) }
            db.accountDao().setPosition(CASH, 1)
        }
        prefs.sampleLoaded = false
        prefs.sampleOpeningDay = ""
    }
}
