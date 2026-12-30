package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
    fun `w jednym dniu decydują godziny, a gdy którejś brakuje, przebieg`() {
        val refuel = refuel(1, "12-21", 84320).copy(time = LocalTime.of(9, 0))
        val wash = expense(2, "12-21").copy(time = LocalTime.of(18, 0))
        fun ids(vararg entries: Entry) = History.build(entries.toList(), categories).single().rows.map { it.entry.id }
        assertEquals(listOf(2L, 1L), ids(refuel, wash))
        assertEquals(listOf(1L, 2L), ids(refuel, wash.copy(time = null)))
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
    fun `miesiąc i rok mają kilometry i poprzedni okres do porównania`() {
        val entries = listOf(
            refuel(1, "11-05", 80000, amount = 20000), refuel(2, "11-29", 80500, amount = 30000), refuel(3, "12-21", 81200, amount = 40000),
            refuel(4, "12-22", 81300, amount = 10000), expense(5, "09-01", amount = 7000),
        ).map { if (it is Refuel && it.id == 4L) it.copy(date = LocalDate.of(2027, 1, 4)) else it }
        val months = History.build(entries, categories)
        assertEquals(listOf(100, 700, 500, null), months.map { it.km })
        assertEquals("przerwa w październiku to brak porównania", listOf(40000L, 50000L, null, null), months.map { it.previousGr })
        assertEquals(listOf(HistoryYear(2027, 10000, 100, 97000), HistoryYear(2026, 97000, 1200, null)), History.years(entries, BuiltInCategories.all))
    }

    @Test fun `rok mówi, ile z niego poszło na zakup auta, tak samo jak statystyki`() {
        fun expense(id: Long, day: LocalDate, vararg items: ExpenseItem) = Expense(id, 1, day, null, items.toList())
        val entries = listOf(
            expense(1, LocalDate.of(2026, 3, 1), ExpenseItem(BuiltInCategories.CAR_WASH, 3000)),
            expense(2, LocalDate.of(2026, 3, 10), ExpenseItem(BuiltInCategories.INSTALLMENT, 90000), ExpenseItem(BuiltInCategories.INTEREST, 20000)),
            expense(3, LocalDate.of(2025, 12, 10), ExpenseItem(BuiltInCategories.OWN_PAYMENT, 2_500_000)),
        )
        val years = History.years(entries, BuiltInCategories.all)
        assertEquals(listOf(110000L, 2_500_000L), years.map { it.purchaseGr })
        val stats = Statistics.build(entries, BuiltInCategories.all, Period.year(2026), LocalDate.of(2026, 12, 30))
        assertEquals(3000L to 110000L, stats.totalGr to stats.purchaseGr)
        assertEquals(years.first().totalGr, stats.totalGr + stats.purchaseGr)
    }

    @Test
    fun `porównanie z poprzednim okresem`() {
        assertEquals("54% mniej niż w październiku", compared(52240, 113760, Dates.monthIn(YearMonth.of(2026, 10))))
        assertEquals("150% więcej niż we wrześniu", compared(25000, 10000, Dates.monthIn(YearMonth.of(2026, 9))))
        assertEquals("tyle samo co w 2025 roku", compared(10000, 10000, "w 2025 roku"))
        assertEquals("prawie tyle samo co w maju", compared(10020, 10000, "w maju"))
        assertEquals("coś jednak wydano", "99% mniej niż w maju", compared(30000, 8000000, "w maju"))
        assertEquals("100% mniej niż w maju", compared(0, 10000, "w maju"))
        assertEquals("ponad 10 razy więcej niż w maju", compared(2500000, 10000, Dates.monthIn(YearMonth.of(2026, 5))))
        assertNull(compared(100, null, "w maju"))
        assertNull(compared(100, 0, "w maju"))
    }

    @Test
    fun `brak wpisów to pusta historia`() = assertEquals(emptyList<HistoryMonth>(), History.build(emptyList(), categories))

    @Test
    fun `rata pokazuje obecną liczbę rat, także obok innej pozycji`() {
        val loan = Loan(1, 110000, YearMonth.of(2026, 9), day = 10, count = 72, added = 2)
        fun rata(id: Long, month: Int, vararg more: ExpenseItem) = Expense(id, 1, LocalDate.of(2026, month, 10), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "$id z 60"), *more))
        val own = Expense(3, 1, LocalDate.of(2026, 11, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 5000, "3 z 5")))
        val entries = listOf(rata(1, 9), rata(2, 10, ExpenseItem(BuiltInCategories.CAR_WASH, 3500)), own)
        fun titles(loan: Loan?) = History.build(entries, categories, loan).flatMap { it.rows }.map { it.title }
        assertEquals("bez planu tak, jak zapisano", listOf("Rata 3 z 5", "Rata 2 z 60 i myjnia", "Rata 1 z 60"), titles(null))
        assertEquals(listOf("Rata 3 z 5", "Rata 2 z 72 i myjnia", "Rata 1 z 72"), titles(loan.copy(count = 72)))
    }
}
