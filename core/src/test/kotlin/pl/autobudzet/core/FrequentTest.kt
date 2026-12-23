package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrequentTest {
    private val today = day("12-23")

    @Test
    fun `kategorie według liczby użyć, przy remisie nowsza pierwsza`() {
        val entries = listOf(
            expense(1, "12-01", category = 5), expense(2, "12-02", category = 5), expense(3, "11-01", category = 3), expense(4, "12-10", category = 7),
            refuel(5, "12-20", 1000),
        )
        assertEquals(listOf(5L, 7L, 3L), Frequent.categories(entries, today, limit = 4))
        assertEquals(listOf(5L, 7L), Frequent.categories(entries, today, limit = 2))
    }

    @Test
    fun `wydatki starsze niż rok się nie liczą`() {
        val old = (1L..5L).map { expense(it, "12-01", category = 4).copy(date = today.minusYears(1).minusDays(it)) }
        assertEquals(listOf(6L), Frequent.categories(old + expense(9, "12-01", category = 6), today, limit = 4))
    }

    @Test
    fun `bez historii proponuje parking i myjnię`() = assertEquals(listOf(2L, 3L), Frequent.categories(emptyList(), today, limit = 4))

    @Test
    fun `pozycje serwisu - najpierw używane, potem gotowa lista, bez powtórzeń`() {
        val items = Frequent.serviceItems(
            listOf(service(1, "10-01", 1, "Wymiana żarówki" to 1L, "Robocizna" to 1L), service(2, "12-01", 2, "robocizna" to 1L, "filtr oleju" to 1L)),
        )
        assertEquals(listOf("robocizna", "filtr oleju", "Wymiana żarówki", "Olej"), items.take(4))
        assertEquals(items.size, items.map { it.lowercase() }.toSet().size)
        assertTrue("Klocki hamulcowe" in items)
    }

    @Test
    fun `opisy tylko z tej kategorii, od najczęstszych`() {
        val entries = listOf(
            expense(1, "12-01", category = 2, description = "Lotnisko"), expense(2, "12-02", category = 2, description = "Centrum"),
            expense(3, "12-03", category = 2, description = "Lotnisko"), expense(4, "12-04", category = 3, description = "Program 2"), expense(5, "12-05", category = 2),
        )
        assertEquals(listOf("Lotnisko", "Centrum"), Frequent.descriptions(entries, 2))
    }
}
