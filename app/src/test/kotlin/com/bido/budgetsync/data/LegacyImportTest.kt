package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class LegacyImportTest {
    private val cached = """
        {"income":7000,"log":[
          {"date":"2026-10-01","amount":1200,"description":"Claude subscription","row":5,"category":"Claude subscription"},
          {"date":"2026-10-02","amount":72,"description":"Internet","row":6,"category":"Other"},
          {"date":null,"amount":10,"description":"no date","row":7,"category":"Other"}],
         "incomeLog":[{"date":"2026-10-01","amount":5000,"row":4,"source":"Salary"}],
         "extras":[{"actual":0,"planned":300,"category":"Gym","percent":0,"status":"OK"}],
         "tracker":[{"actual":0,"planned":1200,"category":"Claude subscription","percent":0,"status":"OK"},
                    {"actual":0,"planned":0,"category":"Other","percent":0,"status":"OK"}],
         "closings":[{"month":"2026-09","splurged":3625,"reset":true,"invested":0}],
         "categories":[],"total":{}}
    """.trimIndent()

    @Test fun readsEntriesIncomePlansExtrasAndDecisions() {
        val l = LegacyImport.parse(cached)
        assertEquals(listOf("Claude subscription", "Other", "Income"), l.entries.map { it.category })   // the undated row is skipped
        assertEquals("Salary", l.entries.last().description)
        assertEquals(listOf("Claude subscription", "Other"), l.plans.map { it.name })
        assertEquals(listOf("Gym"), l.extraCategories.map { it.name })
        assertEquals(true, l.closings.single().reset)
    }

    @Test fun addsWhatIsMissingAndSkipsWhatThePhoneAlreadyHas() {
        val l = LegacyImport.parse(cached)
        val mine = Expense(id = "p1", date = "2026-10-02", category = "other", description = "Internet ", amount = 72.0)
        val add = LegacyImport.merge(listOf(mine), l)
        assertEquals(2, add.entries.size)                                     // Claude and Salary; Internet is the phone's own
        assertEquals(listOf(PlanOverride("Claude subscription", 1200.0), PlanOverride("Gym", 300.0)), add.plans)
        assertEquals(listOf(CustomCategory("Gym", 300.0)), add.categories)
        assertEquals(1, add.closings.size)
        // two identical rows on one day are both kept when the phone has only one of them
        val twice = l.copy(entries = l.entries + l.entries[1].copy(order = 99))
        assertEquals(1, LegacyImport.merge(listOf(mine), twice).entries.count { it.description == "Internet" })
    }

    @Test fun importedEntriesSortAfterEarlierDaysAndKeepWorkbookOrder() {
        val add = LegacyImport.merge(emptyList(), LegacyImport.parse(cached))
        val day = LocalDate.of(2026, 10, 1).toEpochDay() * 86_400_000L
        assertEquals(listOf("xlsx-0", "xlsx-1", "xlsx-2"), add.entries.map { it.id })
        assertEquals(day + 0, add.entries[0].createdAt)
    }
}
