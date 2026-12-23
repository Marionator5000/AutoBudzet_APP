package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LoansTest {
    private val loan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60)

    private fun dates(due: DueInstallments) = due.entries.map { it.date.toString() }
    private fun rata(id: Long, date: String, amount: Long = 124500) = expense(id, date, amount, category = BuiltInCategories.INSTALLMENT)

    @Test
    fun `rata z końca miesiąca wpada ostatniego dnia, a potem wraca do swojego`() {
        val end = loan.copy(day = 31)
        assertEquals(listOf("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30"), (1..4).map { end.dateOf(it).toString() })
        assertEquals("rok przestępny", LocalDate.of(2028, 2, 29), end.dateOf(26))
        assertEquals(LocalDate.of(2030, 12, 10), loan.lastDate)
    }

    @Test
    fun `zaległe raty dochodzą wszystkie naraz, z właściwymi datami i numerami`() {
        val due = loan.due(LocalDate.of(2026, 3, 10), emptyList())
        assertEquals(3, due.added)
        assertEquals(listOf("2026-01-10", "2026-02-10", "2026-03-10"), dates(due))
        assertEquals(Expense(0, 1, LocalDate.of(2026, 3, 10), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "3 z 60"))), due.entries.last())
        assertEquals("dzień przed ratą jeszcze nic", 2, loan.due(LocalDate.of(2026, 3, 9), emptyList()).added)
    }

    @Test
    fun `dodana rata nie dochodzi drugi raz, także po usunięciu wpisu`() {
        val later = loan.copy(added = 3)
        assertEquals(DueInstallments(emptyList(), 3), later.due(LocalDate.of(2026, 4, 9), emptyList()))
        assertEquals(listOf("4 z 60"), later.due(LocalDate.of(2026, 4, 10), emptyList()).entries.map { it.items.single().description })
    }

    @Test
    fun `po ostatniej racie koniec`() {
        val short = loan.copy(count = 3)
        assertEquals(3, short.due(LocalDate.of(2030, 1, 1), emptyList()).added)
        assertEquals(emptyList<Expense>(), short.copy(added = 3).due(LocalDate.of(2030, 1, 1), emptyList()).entries)
        assertEquals(null, short.copy(added = 3).nextDate)
        assertEquals(LocalDate.of(2026, 3, 10), short.copy(added = 2).nextDate)
        assertEquals(0L, short.copy(added = 3).leftGr)
    }

    @Test
    fun `rata wpisana wcześniej ręcznie liczy się, ale nie powtarza`() {
        val today = LocalDate.of(2026, 3, 20)
        val byHand = listOf(rata(5, "01-12"), rata(6, "02-10", amount = 130000), rata(7, "03-02", amount = 50000), expense(8, "03-10", 124500))
        val due = loan.due(today, byHand)
        assertEquals("ta sama kwota w tym miesiącu albo ta sama data; nadpłata i inna kategoria nie", listOf("2026-03-10"), dates(due))
        assertEquals(3, due.added)
    }

    @Test
    fun `historia pokazuje numer raty, a zwykły opis zostaje opisem`() {
        val names = BuiltInCategories.all.associateBy { it.id }
        assertEquals("Rata 3 z 60", History.title(loan.due(LocalDate.of(2026, 3, 10), emptyList()).entries.last(), names))
        assertEquals("Rata", History.title(rata(1, "03-10"), names))
        assertEquals("Rata", History.title(expense(1, "03-10", category = BuiltInCategories.INSTALLMENT, description = "nadpłata"), names))
        assertEquals(null, ExpenseItem(BuiltInCategories.PARKING, 100, "3 z 60").installment())
    }

    @Test
    fun `zakup auta - suma ze wszystkiego, a wpłaty bez rat`() {
        val own = expense(1, "01-03", 2500000, category = 2002)
        val mixed = Expense(2, 1, day("01-04"), null, listOf(ExpenseItem(2004, 50000), ExpenseItem(BuiltInCategories.OC_AC, 90000)))
        val result = purchase(listOf(own, mixed, rata(3, "01-10"), rata(4, "02-10"), expense(5, "02-11", category = 7001), refuel(6, "02-12", 100)), BuiltInCategories.all)
        assertEquals(2500000L + 50000 + 2 * 124500, result.paidGr)
        assertEquals("od najnowszych, tylko część należąca do zakupu", listOf(Payment(mixed, "Prowizja", 50000), Payment(own, "Wpłata własna", 2500000)), result.payments)
        assertEquals(2 to 249000L, result.installments to result.installmentsGr)
    }
}
