package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryOrderTest {
    private val names = listOf("Food", "Rent", "Fun", "Other")

    @Test fun noSavedOrderKeepsTheDefault() = assertEquals(names, Calc.ordered(names, emptyList()))

    @Test fun savedOrderWinsAndIgnoresCase() =
        assertEquals(listOf("Rent", "Other", "Food", "Fun"), Calc.ordered(names, listOf("rent", "OTHER", "Food", "Fun")))

    @Test fun newCategoriesGoToTheEndInDefaultOrder() =
        assertEquals(listOf("Rent", "Food", "Fun", "Other"), Calc.ordered(names, listOf("Rent", "Food")))

    @Test fun removedCategoriesDropOut() =
        assertEquals(listOf("Fun", "Food", "Rent", "Other"), Calc.ordered(names, listOf("Fun", "Gone", "Food")))

    @Test fun incomeAndTransferAreNeverIncluded() {
        val all = names + listOf("Income", "Transfer", "income")
        assertEquals(names, Calc.ordered(all, emptyList()))
        assertEquals(listOf("Rent", "Food", "Fun", "Other"), Calc.ordered(all, listOf("Income", "Rent", "Transfer", "Food")))
    }

    @Test fun renamedCategoryKeepsItsPlace() {
        val order = CategoryOrder.rename(listOf("Rent", "Food", "Fun"), "food", "Groceries")
        assertEquals(listOf("Rent", "Groceries", "Fun"), order)
        assertEquals(listOf("Rent", "Groceries", "Fun", "Other"), Calc.ordered(listOf("Groceries", "Rent", "Fun", "Other"), order))
    }

    @Test fun encodeDecodeRoundTrip() {
        val o = listOf("Food", "Going out", "Claude subscription")
        assertEquals(o, CategoryOrder.decode(CategoryOrder.encode(o)))
        assertEquals(emptyList<String>(), CategoryOrder.decode(""))
    }

    @Test fun moveClampsAndShifts() {
        assertEquals(listOf("b", "a", "c"), CategoryOrder.move(listOf("a", "b", "c"), 0, 1))
        assertEquals(listOf("c", "a", "b"), CategoryOrder.move(listOf("a", "b", "c"), 2, -5))
        assertEquals(listOf("a", "b", "c"), CategoryOrder.move(listOf("a", "b", "c"), 7, 0))
    }
}
