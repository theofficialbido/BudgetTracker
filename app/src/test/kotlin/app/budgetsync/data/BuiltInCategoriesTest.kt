package app.budgetsync.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class BuiltInCategoriesTest {
    @After fun standardAgain() = Calc.useBuiltIns(emptyList())

    @Test fun standardUnlessChosen() {
        assertEquals(Calc.STANDARD_CATEGORIES, Calc.DEFAULT_CATEGORIES)
        Calc.useBuiltIns(listOf(" ", ""))
        assertEquals(Calc.STANDARD_CATEGORIES, Calc.DEFAULT_CATEGORIES)
    }

    @Test fun legacyInstallKeepsItsOwnBuiltInsAndTheirPlans() {
        Calc.useBuiltIns(Calc.LEGACY_CATEGORIES)
        val custom = listOf(CustomCategory("Zeit", 1275.0, "🛢", ""))
        assertEquals(listOf("Claude subscription", "Breakfast", "Going out", "Other", "Zeit"), Calc.categoryNames(custom))
        val plans = mapOf("Breakfast" to 3200.0, "Going out" to 1200.0, "Claude subscription" to 1200.0, "Zeit" to 1275.0)
        val sum = Calc.summarize(emptyList(), custom, YearMonth.of(2026, 12), plans)
        assertEquals(6875.0, sum.categories.sumOf { it.planned }, 0.001)
    }

    @Test fun otherIsAlwaysKept() {
        Calc.useBuiltIns(listOf("Breakfast", "breakfast"))
        assertEquals(listOf("Breakfast", Calc.OTHER), Calc.DEFAULT_CATEGORIES)
    }
}
