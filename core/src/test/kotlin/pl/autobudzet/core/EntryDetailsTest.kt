package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryDetailsTest {
    private fun refuel(id: Long, day: String, km: Int, gr: Long, ml: Long, full: Boolean = true, missed: Boolean = false) =
        Refuel(id, 1, LocalDate.parse("2026-$day"), km, gr, 6080, ml, FuelType.BENZYNA, null, full, missed)

    private val first = refuel(1, "11-29", 83681, 26156, 42600)
    private val second = refuel(2, "12-21", 84320, 26813, 44100)

    @Test
    fun `tankowanie do pełna ma odległość, spalanie, cenę kilometra i część baku`() {
        assertEquals(RefuelDetails(639, 6901, 42, 74), second.details(listOf(second, first), 60_000))
        assertEquals("pierwsze nie ma z czym się porównać", RefuelDetails(null, null, null, 71), first.details(listOf(second, first), 60_000))
        assertEquals("bez pojemności baku nie ma procentu", null, second.details(listOf(first, second), null).tankPercent)
    }

    @Test
    fun `dolanie nie do pełna ma samą odległość, a jego koszt wchodzi do następnego pełnego`() {
        val part = refuel(3, "12-10", 84000, 12160, 20000, full = false)
        val full = second.copy(amountGr = 14653, volumeMl = 24100)
        val entries = listOf(first, part, full)
        assertEquals(RefuelDetails(319, null, null, 33), part.details(entries, 60_000))
        assertEquals("odległość od dolania, a koszt i spalanie z całego odcinka", RefuelDetails(320, 6901, 42, 40), full.details(entries, 60_000))
    }

    @Test
    fun `pominięte tankowanie i cofnięty licznik nie dają odległości`() {
        val missed = second.copy(missedPrevious = true)
        assertEquals(null to null, missed.details(listOf(first, missed), null).run { km to grPerKm })
        val reset = second.copy(odometerKm = 100)
        assertEquals(null to null, reset.details(listOf(first, reset), null).run { km to grPerKm })
    }

    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10)))

    @Test
    fun `rata mówi, z czego się składa i ile zostało po niej`() {
        val rates = loan.due(LocalDate.of(2026, 12, 23), emptyList(), creating = true).entries.mapIndexed { i, it -> it.copy(id = i + 1L, odometerKm = if (i == 8) 82000 else if (i == 11) 84105 else null) }
        val paid = loan.copy(added = 12)
        assertEquals("przebieg liczy się od raty z września", InstallmentDetails(86390, 38110, 5004650, 2105, LocalDate.of(2026, 9, 10)), rates[11].installmentDetails(rates.reversed(), paid))
        assertEquals("ostatni znany przebieg jest sprzed kilku rat, a wcześniejszego nie ma", null, rates[8].installmentDetails(rates, paid).km)
        assertEquals("bez rat w aplikacji zostaje sam podział", InstallmentDetails(86390, 38110, null, 2105, LocalDate.of(2026, 9, 10)), rates[11].installmentDetails(rates, null))
        assertEquals("rata tuż przed tą nie potrzebuje daty", 600 to null, rates[11].installmentDetails(rates.map { if (it.id == 11L) it.copy(odometerKm = 83505) else it }, paid).run { km to kmSince })
        val plain = Expense(20, 1, LocalDate.of(2026, 5, 1), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "5 z 60")))
        assertEquals("bez podziału", InstallmentDetails(null, null, null, null), plain.installmentDetails(listOf(plain), loan.copy(credit = null)))
    }

    @Test
    fun `pozycje wydatku układają się pod kategoriami`() {
        val expense = Expense(1, 1, LocalDate.of(2026, 12, 3), 83790, listOf(
            ExpenseItem(BuiltInCategories.SERVICE, 21430, "Olej silnikowy"), ExpenseItem(BuiltInCategories.CAR_WASH, 3500, "z woskiem"),
            ExpenseItem(BuiltInCategories.SERVICE, 6000), ExpenseItem(BuiltInCategories.POLICY, 89000, "OC, AC; PZU"),
        ))
        assertEquals(
            listOf(
                ItemGroup("Serwis i naprawy", listOf(ItemLine("Olej silnikowy", null, 21430), ItemLine("Serwis i naprawy", null, 6000))),
                ItemGroup("Eksploatacja i czystość", listOf(ItemLine("Myjnia", "z woskiem", 3500))),
                ItemGroup("Ubezpieczenie i formalności", listOf(ItemLine("Ubezpieczenie OC, AC", "PZU", 89000))),
            ),
            expense.groups(BuiltInCategories.all),
        )
    }

    @Test
    fun `data w podglądzie ma pełną nazwę miesiąca`() {
        assertEquals("21 grudnia 2026", Dates.long(LocalDate.of(2026, 12, 21)))
        assertEquals("1 lutego 2027", Dates.long(LocalDate.of(2027, 2, 1)))
    }
}
