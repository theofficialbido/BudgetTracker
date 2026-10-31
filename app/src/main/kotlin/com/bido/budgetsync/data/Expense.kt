package com.bido.budgetsync.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/** An expense or income entry ("Income" is just a category). */
@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val date: String,          // yyyy-MM-dd
    val category: String,
    val description: String,
    val amount: Double,
    val createdAt: Long = System.currentTimeMillis(),
)

/** What you chose when a month ended: [reset] true means "invest or treat myself and start the next month at 0". */
@Entity(tableName = "month_closings")
data class MonthClosing(
    @PrimaryKey val month: String,     // yyyy-MM
    val reset: Boolean,
    val invested: Double,
    val splurged: Double,
)

/** A monthly plan set in the app for one category. */
@Entity(tableName = "plans")
data class PlanOverride(
    @PrimaryKey val name: String,
    val planned: Double,
)

/** A category the user added on the phone. */
@Entity(tableName = "custom_categories")
data class CustomCategory(
    @PrimaryKey val name: String,
    val planned: Double = 0.0,
    val emoji: String = "",    // empty: the standard category icon
)
