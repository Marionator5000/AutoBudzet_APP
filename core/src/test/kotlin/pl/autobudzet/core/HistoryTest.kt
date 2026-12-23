package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class HistoryTest {
    private val categories = BuiltInCategories.all

    private fun title(entry: Entry) = History.build(listOf(entry), categories).single().rows.single().title

    @Test
    fun `miesiące i wiersze od najnowszych, suma miesiąca to suma wierszy`() {
        val months = History.build(
            listOf(
                refuel(1, "11-29", 83681, amount = 26156), refuel(2, "12-21", 84320, 44.1, amount = 26813),
                service(3, "12-03", 83790, "Olej" to 26900, "Filtr" to 4030), expense(4, "12-14"),
            ),
            categories,
        )
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), months.map { it.month })
        assertEquals(listOf(61243L, 26156L), months.map { it.totalGr })
        assertEquals(listOf(2L, 4L, 3L), months[0].rows.map { it.entry.id })
    }

    @Test
    fun `spalanie jest przy tankowaniu, które zamyka odcinek`() {
        val rows = History.build(listOf(refuel(1, "11-29", 83681), refuel(2, "12-21", 84320, 44.1)), categories).flatMap { it.rows }
        assertEquals(6901L, rows[0].mlPer100Km)
        assertNull(rows[1].mlPer100Km)
    }

    @Test
    fun `tytuły wpisów`() {
        assertEquals("Tankowanie", title(refuel(1, "12-21", 1)))
        assertEquals("Parking", title(expense(1, "12-21", category = BuiltInCategories.PARKING, description = "Lotnisko")))
        assertEquals("bez podkategorii więcej mówi opis", "Lotnisko", title(expense(1, "12-21", category = BuiltInCategories.ROADS, description = "Lotnisko")))
        assertEquals("Opony i koła", title(expense(1, "12-21", category = BuiltInCategories.TYRES)))
        assertEquals("Wydatek", title(expense(1, "12-21", category = 99)))
        assertEquals("Olej", title(service(1, "12-21", 1, "Olej" to 1L)))
        assertEquals("Olej i filtr", title(service(1, "12-21", 1, "Olej" to 1L, "Filtr" to 1L)))
        assertEquals("Olej, filtr i robocizna", title(service(1, "12-21", 1, "Olej" to 1L, "Filtr" to 1L, "Robocizna" to 1L)))
        assertEquals("Olej, filtr i 2 inne", title(service(1, "12-21", 1, "Olej" to 1L, "Filtr" to 1L, "A" to 1L, "B" to 1L)))
        assertEquals("Olej, filtr i 5 innych", title(service(1, "12-21", 1, *Array(7) { listOf("Olej", "Filtr").getOrElse(it) { "Inne" } to 1L })))
        assertEquals("Płyn DOT i VIN", title(service(1, "12-21", 1, "Płyn DOT" to 1L, "VIN" to 1L)))
    }

    @Test
    fun `brak wpisów to pusta historia`() = assertEquals(emptyList<HistoryMonth>(), History.build(emptyList(), categories))
}
