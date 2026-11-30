package com.bido.budgetsync.data

/** The user's own order for the category cards, kept as a list of names. Income and Transfer are never part of it. */
object CategoryOrder {
    fun encode(order: List<String>): String = order.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    fun decode(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun excluded(name: String) = name.equals(Calc.INCOME, true) || name.equals(Calc.TRANSFER, true)

    /**
     * [names] arranged by the saved [order] (names matched ignoring case). Names not in [order] (new categories) go
     * to the end in their given order; names in [order] that no longer exist drop out; Income and Transfer are removed.
     */
    fun ordered(names: List<String>, order: List<String>): List<String> {
        val pool = names.map { it.trim() }.filter { it.isNotEmpty() && !excluded(it) }.distinctBy { it.lowercase() }
        val byKey = pool.associateBy { it.lowercase() }
        val first = order.mapNotNull { byKey[it.trim().lowercase()] }.distinctBy { it.lowercase() }
        val used = first.map { it.lowercase() }.toSet()
        return first + pool.filter { it.lowercase() !in used }
    }

    /** [order] with [old] called [new] instead, keeping its place. */
    fun rename(order: List<String>, old: String, new: String): List<String> =
        order.map { if (it.equals(old, ignoreCase = true)) new else it }.distinctBy { it.lowercase() }

    /** [list] with the item at [from] moved to [to] (clamped). */
    fun move(list: List<String>, from: Int, to: Int): List<String> {
        if (from !in list.indices) return list
        val target = to.coerceIn(0, list.lastIndex)
        if (target == from) return list
        val m = list.toMutableList()
        m.add(target, m.removeAt(from))
        return m
    }
}

/** Which of the phone's palette slots a category is drawn in (ui/Theme.kt picks the colour at this index). */
object CategoryColors {
    const val SLOTS = 8
    fun index(category: String): Int = Math.floorMod(category.trim().lowercase().hashCode(), SLOTS)
}
