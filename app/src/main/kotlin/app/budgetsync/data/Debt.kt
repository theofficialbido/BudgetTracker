package app.budgetsync.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.round

/**
 * One change in what a person owes you or you owe them. [amount] above 0 means they owe you that much more (you lent it,
 * paid their share of a bill, or paid back what you owed); below 0 means you owe them that much more (you borrowed it, they
 * paid your share, or they paid you back). [kind] says which of these it was ([Debts.LENT] and the rest).
 *
 * [entryId] is the entry that goes with it: the transfer that moved the money out of or into one of your accounts, or your
 * share of a bill someone else paid (an expense from no account). Null when no money moved through your accounts. Deleting
 * either one deletes both.
 */
@Entity(tableName = "debts", indices = [Index("entryId")])
data class Debt(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val person: String,
    val amount: Double,
    val date: String,          // yyyy-MM-dd
    val note: String,
    val kind: String,
    val entryId: String?,
    val createdAt: Long = System.currentTimeMillis(),
)

/** What one person and you owe each other, all their [Debt] rows added up: above 0 they owe you, below 0 you owe them. */
data class PersonBalance(val person: String, val net: Double, val rows: List<Debt>) {
    val owesYou get() = net >= Debts.CENT
    val youOwe get() = net <= -Debts.CENT
    val settled get() = !owesYou && !youOwe
}

/** The rules for debts and for splitting a bill with friends. Pure, so it is tested on the JVM. */
object Debts {
    const val LENT = "LENT"
    const val BORROWED = "BORROWED"
    /** Their share of a bill you paid. */
    const val THEIR_SHARE = "THEIR_SHARE"
    /** Your share of a bill they paid. */
    const val MY_SHARE = "MY_SHARE"
    const val PAID_BACK_TO_ME = "PAID_BACK_TO_ME"
    const val I_PAID_BACK = "I_PAID_BACK"

    /** Amounts closer to 0 than this count as settled. */
    const val CENT = 0.005

    /** Longest name allowed for a person. */
    const val MAX_NAME = 40

    /** Each person's balance, people who owe you first (most first), then people you owe (most first), then settled ones. */
    fun balances(debts: List<Debt>): List<PersonBalance> =
        debts.groupBy { it.person.trim().lowercase(Locale.ROOT) }.values.map { rows ->
            val sorted = rows.sortedWith(compareByDescending<Debt> { it.date }.thenByDescending { it.createdAt })
            // the newest spelling of the name is the one shown
            PersonBalance(sorted.first().person.trim(), cents(rows.sumOf { it.amount }), sorted)
        }.sortedWith(
            compareBy<PersonBalance> { if (it.owesYou) 0 else if (it.youOwe) 1 else 2 }
                .thenByDescending { abs(it.net) }
                .thenBy { it.person.lowercase(Locale.ROOT) },
        )

    /** Everything people owe you, and everything you owe, both as positive numbers. */
    fun totals(debts: List<Debt>): Pair<Double, Double> {
        val people = balances(debts)
        return cents(people.filter { it.owesYou }.sumOf { it.net }) to cents(-people.filter { it.youOwe }.sumOf { it.net })
    }

    /** The names already used, newest first, for quick picks. */
    fun knownPeople(debts: List<Debt>): List<String> =
        debts.sortedByDescending { it.createdAt }.map { it.person.trim() }.distinctBy { it.lowercase(Locale.ROOT) }

    /**
     * [total] split equally between [people] people (you included), to the piaster. The first share (yours) takes what is
     * left over, so the shares always add up to [total].
     */
    fun equalShares(total: Double, people: Int): List<Double> {
        if (people <= 0) return emptyList()
        val each = Math.floorDiv(Math.round(total * 100), people.toLong()) / 100.0
        val rest = cents(total - each * (people - 1))
        return listOf(rest) + List(people - 1) { each }
    }

    /** How a bill is split: your share, each friend's, and why it cannot be saved (null when it can). */
    data class Split(val myShare: Double, val shares: List<Pair<String, Double>>, val error: String?)

    /**
     * [total] split between you and [friends]. A friend with an amount in [fixed] pays exactly that; you and everyone else
     * share what is left equally ([equalShares], so you take any leftover piaster).
     */
    fun split(total: Double, friends: List<String>, fixed: Map<String, Double>): Split {
        val names = friends.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }
        val set = names.associateWith { n -> fixed.entries.firstOrNull { it.key.equals(n, ignoreCase = true) }?.value }
        val fixedSum = cents(set.values.filterNotNull().sum())
        val free = names.filter { set[it] == null }
        val rest = cents(total - fixedSum)
        val equal = equalShares(rest.coerceAtLeast(0.0), free.size + 1)
        val shares = names.map { n -> n to (set[n] ?: equal[free.indexOf(n) + 1]) }
        val error = when {
            total <= 0 -> "Enter the total"
            names.isEmpty() -> "Add who you split it with"
            rest < -CENT -> "The friends' shares add up to more than the total"
            else -> null
        }
        return Split(equal.firstOrNull() ?: 0.0, shares, error)
    }

    /** Why [raw] cannot be a person's name, or null if it can. */
    fun nameError(raw: String): String? {
        val name = raw.trim()
        return when {
            name.isEmpty() -> "Enter a name"
            name.length > MAX_NAME -> "Use at most $MAX_NAME characters"
            else -> null
        }
    }

    /** Another person in [people] whose name [to] is, whatever the case: renaming [from] to it would add the two together. */
    fun mergesWith(from: String, to: String, people: List<String>): String? {
        fun key(s: String) = s.trim().lowercase(Locale.ROOT)
        return people.firstOrNull { key(it) == key(to) && key(it) != key(from) }
    }

    /**
     * [text] with [from]'s new name [to], when it is one the app wrote for a debt's transfer ("Lent to Sam", "Sam's share ·
     * Dinner"). Anything the user typed is left alone.
     */
    fun renamedDescription(text: String, from: String, to: String): String = when {
        text == "Lent to $from" -> "Lent to $to"
        text == "Borrowed from $from" -> "Borrowed from $to"
        text == "$from paid back" -> "$to paid back"
        text == "Paid back $from" -> "Paid back $to"
        text.startsWith("$from's share · ") -> "$to's share · " + text.removePrefix("$from's share · ")
        else -> text
    }

    /** What a row was, for the list on a person's page: "You lent", "Their share of Dinner" and so on. */
    fun label(d: Debt): String {
        val note = d.note.trim()
        val base = when (d.kind) {
            LENT -> "You lent"
            BORROWED -> "You borrowed"
            THEIR_SHARE -> "Their share"
            MY_SHARE -> "Your share, they paid"
            PAID_BACK_TO_ME -> "Paid you back"
            I_PAID_BACK -> "You paid back"
            else -> if (d.amount >= 0) "They owe you" else "You owe them"
        }
        return if (note.isEmpty()) base else "$base · $note"
    }

    fun cents(v: Double): Double = round(v * 100) / 100
}
