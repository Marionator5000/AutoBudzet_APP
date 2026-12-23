package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatisticsTest {
    private val categories = listOf(Category(1, "OC/AC", true), Category(2, "Parking", true), Category(3, "Myjnia", true))
    private val today = LocalDate.of(2026, 12, 23)
    private val november = Period.month(YearMonth.of(2026, 11))

    /** Te same wpisy co w makietach. */
    private val entries = listOf(
        refuel(1, "10-22", 82489, 40.0, 24760).copy(priceMilli = 6190), expense(2, "10-27", 89000, category = 1),
        refuel(3, "11-08", 83056, 40.2, 24884).copy(priceMilli = 6190), expense(4, "11-17", 1200, category = 2),
        refuel(5, "11-29", 83681, 42.6, 26156).copy(priceMilli = 6140), service(6, "12-03", 83790, "Olej" to 26900L, "Filtr" to 4030L),
        expense(7, "12-14", 3500, category = 3), refuel(8, "12-21", 84320, 44.1, 26813).copy(priceMilli = 6080),
    )

    private fun stats(period: Period, entries: List<Entry> = this.entries) = Statistics.build(entries, categories, period, today)

    @Test
    fun `miesiąc z makiety`() {
        val stats = stats(november)
        assertEquals(52240L, stats.totalGr)
        assertEquals(1192, stats.km)
        assertEquals(44L, stats.grPerKm)
        // 82,8 l na 1192 km
        assertEquals(6946L, stats.mlPer100Km)
    }

    @Test
    fun `kilometry od ostatniego odczytu przed okresem do ostatniego w okresie`() {
        assertEquals(639, stats(Period.month(YearMonth.of(2026, 12))).km)
        assertEquals("bez wcześniejszego odczytu liczy od pierwszego w okresie", 1831, stats(Period.year(2026)).km)
    }

    @Test
    fun `nowy licznik w trakcie okresu nie gubi kilometrów`() {
        val swapped = listOf(refuel(1, "11-01", 1000), refuel(2, "11-10", 1200), service(3, "11-15", 50, "Licznik" to 1L), refuel(4, "11-20", 150))
        assertEquals(300, stats(november, swapped).km)
    }

    @Test
    fun `za mało odczytów to brak kilometrów, a nie zero`() {
        val single = stats(november, listOf(refuel(1, "11-10", 1000)))
        assertNull(single.km)
        assertNull(single.grPerKm)
        assertNull(single.mlPer100Km)
        assertEquals(25000L, single.totalGr)
        val empty = stats(november, emptyList())
        assertEquals(0L, empty.totalGr)
        assertNull(empty.km)
        assertEquals(emptyList<GroupCost>(), empty.groups)
        assertNull("ten sam przebieg dwa razy", stats(november, listOf(refuel(1, "11-10", 1000), expense(2, "11-12", km = 1000))).km)
    }

    @Test
    fun `każdy miesiąc okresu ma słupek, przyszłe są pominięte`() {
        val months = stats(Period.year(2026)).months
        assertEquals(12, months.size)
        assertEquals(MonthCost(YearMonth.of(2026, 1), 0), months.first())
        assertEquals(listOf(113760L, 52240L, 61243L), months.takeLast(3).map { it.amountGr })
        val soFar = entries.filter { it.date <= day("11-05") }
        val halfYear = Statistics.build(soFar, categories, Period.year(2026), today = day("11-05")).months
        assertEquals(YearMonth.of(2026, 11), halfYear.last().month)
    }

    @Test
    fun `wykresy mają punkt na tankowanie, od najstarszego`() {
        val stats = stats(Period.year(2026))
        assertEquals(listOf(7090L, 6816L, 6901L), stats.consumption.map { it.value })
        assertEquals(listOf(6190L, 6190L, 6140L, 6080L), stats.prices.map { it.value })
        assertEquals(LocalDate.of(2026, 10, 22), stats.prices.first().date)
        assertEquals("tylko odcinki zakończone w okresie", 2, stats(november).consumption.size)
    }

    @Test
    fun `podział na grupy sumuje się do całości`() {
        val stats = stats(Period.year(2026))
        assertEquals(
            listOf(GroupCost("Paliwo", 102613), GroupCost("OC/AC", 89000), GroupCost("Serwis", 30930), GroupCost("Myjnia", 3500), GroupCost("Parking", 1200)),
            stats.groups,
        )
        assertEquals(stats.totalGr, stats.groups.sumOf { it.amountGr })
    }

    @Test
    fun `granice okresu należą do okresu`() {
        val edge = listOf(expense(1, "11-01", 100), expense(2, "11-30", 10), expense(3, "10-31", 1), expense(4, "12-01", 1))
        assertEquals(110L, stats(november, edge).totalGr)
    }
}
