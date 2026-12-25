package app.budgetsync.data

import androidx.room.withTransaction

/**
 * What the buttons in To review do to the stored data. Each one is a single transaction that first claims the card
 * ([PendingSmsDao.claim]), so a double tap, or a swipe plus a tap, does it once and the first tap's Undo stays right.
 */
object ReviewActions {
    /** Saves the entry of every card still waiting and returns those saved. */
    suspend fun confirm(db: AppDatabase, items: List<Pair<ReviewConfirm, Expense>>): List<Pair<ReviewConfirm, Expense>> = db.withTransaction {
        items.filter { (c, e) ->
            val claimed = db.pendingSmsDao().claim(c.p.key) == 1
            if (claimed) db.expenseDao().insert(e)
            claimed
        }
    }

    /**
     * A reversal card's "Delete expense". Returns the deleted expense (null if it was gone already) and its debts, for Undo;
     * or null when the card was handled before.
     */
    suspend fun takeBack(db: AppDatabase, p: PendingSms): Pair<Expense?, List<Debt>>? = db.withTransaction {
        val id = p.matchedExpenseId ?: return@withTransaction null
        if (db.pendingSmsDao().claim(p.key) != 1) return@withTransaction null
        val before = db.expenseDao().get(id) to db.debtDao().allNow().filter { it.entryId == id }
        db.expenseDao().delete(id)
        db.debtDao().deleteForEntry(id)
        before
    }

    sealed interface Pairing {
        /** [before] is the saved half as it was, for Undo; the money left [from]. */
        data class Done(val before: Expense, val from: String) : Pairing
        /** The saved half was deleted or is no longer on another account: the card stays, so its money is not lost. */
        data object NoMatch : Pairing
        data object AlreadyHandled : Pairing
    }

    /**
     * "Yes, it's a transfer": the half already saved becomes the transfer and the card is done. The money left the account
     * the outgoing half is on, which need not be the main account any more.
     */
    suspend fun pair(db: AppDatabase, p: PendingSms): Pairing = db.withTransaction {
        val to = p.toAccount
        val saved = p.matchedExpenseId?.let { db.expenseDao().get(it) }
        val from = (if (p.incoming) saved?.account else p.account) ?: Accounts.HUB
        if (saved == null || to == null || from.equals(to, ignoreCase = true)) return@withTransaction Pairing.NoMatch
        if (db.pendingSmsDao().claim(p.key) != 1) return@withTransaction Pairing.AlreadyHandled
        db.expenseDao().makeTransfer(saved.id, from, to)
        Pairing.Done(saved, from)
    }

    /** Dismisses the cards still waiting and returns their keys. One already confirmed keeps its entry and its status. */
    suspend fun dismiss(db: AppDatabase, keys: List<String>): List<String> =
        db.withTransaction { keys.filter { db.pendingSmsDao().dismiss(it) == 1 } }
}
