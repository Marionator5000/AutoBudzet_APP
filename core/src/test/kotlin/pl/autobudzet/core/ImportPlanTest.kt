package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportPlanTest {
    private val categories = listOf(Category(2, "Parking", true), Category(3, "Myjnia", true))
    private val wash = CsvRow(expense(0, "11-17", 2200), "Myjnia")
    private val fuel = CsvRow(refuel(0, "11-08", 83056), null)

    private fun plan(rows: List<CsvRow>, vararg existing: Entry) = planImport(rows, existing.toList(), categories)

    @Test
    fun `pomija wpis o tym samym rodzaju, dacie, kwocie, przebiegu i kategorii`() {
        val plan = plan(listOf(fuel, wash.copy(categoryName = "MYJNIA")), refuel(7, "11-08", 83056), expense(8, "11-17", 2200, category = 3, description = "inny opis"))
        assertEquals(ImportPlan(emptyList(), listOf(fuel, wash.copy(categoryName = "MYJNIA")), emptyList()), plan)
    }

    @Test
    fun `dwa jednakowe wiersze w pliku to dwa wpisy, dopóki aplikacja ich nie ma`() {
        val rows = listOf(wash, wash)
        fun known(id: Long) = expense(id, "11-17", 2200, category = 3)
        assertEquals(2 to 0, plan(rows).run { add.size to skipped.size })
        assertEquals(ImportPlan(listOf(wash), listOf(wash), emptyList()), plan(rows, known(1)))
        assertEquals(0 to 2, plan(rows, known(1), known(2)).run { add.size to skipped.size })
    }

    @Test
    fun `ta sama kwota i dzień, ale inny przebieg lub kategoria, to wpis do sprawdzenia`() {
        val withKm = CsvRow(expense(0, "11-17", 2200, km = 83100), "Myjnia")
        assertEquals(ImportPlan(listOf(withKm), emptyList(), listOf(withKm)), plan(listOf(withKm), expense(8, "11-17", 2200, category = 3)))
        assertEquals(ImportPlan(listOf(wash), emptyList(), listOf(wash)), plan(listOf(wash), expense(8, "11-17", 2200, category = 2)))
    }

    @Test
    fun `inny dzień, kwota albo rodzaj to zwykły nowy wpis`() {
        val service = CsvRow(service(0, "11-17", 83100, "Olej" to 2200L), null)
        val rows = listOf(wash, service)
        assertEquals(ImportPlan(rows, emptyList(), emptyList()), plan(rows, expense(8, "11-18", 2200, category = 3), expense(9, "11-17", 2201, category = 3)))
    }
}
