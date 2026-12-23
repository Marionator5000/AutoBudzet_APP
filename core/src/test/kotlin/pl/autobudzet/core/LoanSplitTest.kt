package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanSplitTest {
    private val from = LocalDate.of(2026, 1, 10)
    private val plain = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60)
    private val loan = plain.copy(credit = Credit(6000000, from, rateNano(6000000, 124500, 60)!!))
    private val whole = loan.due(LocalDate.of(2031, 1, 1), emptyList())

    private fun Expense.parts() = items.map { it.categoryId to it.amountGr }
    private fun split(credit: Long, interest: Long) = listOf(BuiltInCategories.INSTALLMENT to credit, BuiltInCategories.INTEREST to interest)

    @Test
    fun `raty dzielą się na kredyt i odsetki, a razem spłacają dokładnie cały kredyt`() {
        assertEquals("8,98% rocznie", 898, loan.credit!!.yearlyBasisPoints)
        assertEquals(60, whole.entries.size)
        assertEquals(split(87037, 37463), whole.entries[12].parts())
        assertEquals("13 z 60", whole.entries[12].items[0].description)
        assertEquals(setOf(124500L), whole.entries.map { it.amountGr }.toSet())
        assertEquals(Repaid(6000000, 1470000, 0), loan.repaid(whole.entries))
        assertEquals("po dwunastu", Repaid(995350, 498650, 5004650), loan.repaid(whole.entries.take(12)))
        assertTrue("odsetki maleją", whole.entries.map { it.items.getOrNull(1)?.amountGr ?: 0 }.zipWithNext().all { (a, b) -> b < a })
    }

    @Test
    fun `bez kwoty kredytu rata zostaje jedną pozycją`() {
        assertEquals(listOf(listOf(BuiltInCategories.INSTALLMENT to 124500L)), plain.due(from, emptyList()).entries.map { it.parts() })
        assertEquals(null, plain.repaid(whole.entries))
        assertEquals(emptyList<Expense>(), plain.divide(whole.entries))
    }

    @Test
    fun `za małe raty nie spłacą kredytu, a równe są bez odsetek`() {
        assertEquals(null, rateNano(6000000, 99999, 60))
        assertEquals(0L, rateNano(6000000, 100000, 60))
        val free = plain.copy(amountGr = 100000, credit = Credit(6000000, from, 0))
        assertEquals(listOf(listOf(BuiltInCategories.INSTALLMENT to 100000L)), free.due(from, emptyList()).entries.map { it.parts() })
        assertEquals(Repaid(6000000, 0, 0), free.repaid(free.due(LocalDate.of(2031, 1, 1), emptyList()).entries))
    }

    @Test
    fun `nadpłata zmniejsza następne odsetki, a po spłacie całości raty się kończą`() {
        val twelve = whole.entries.take(12)
        fun overpaid(gr: Long) = twelve + expense(99, "12-20", gr, category = BuiltInCategories.INSTALLMENT, description = "nadpłata")
        fun next(gr: Long) = loan.copy(added = 12).due(LocalDate.of(2027, 2, 10), overpaid(gr)).entries.map { it.parts() }
        assertEquals("odsetki od 40 046,50 zł", split(94523, 29977), next(1000000).first())
        assertEquals("ostatnia rata jest mniejsza, a następnej nie ma", listOf(split(4650, 35)), next(5000000))
        assertEquals("nadpłata większa niż dług", emptyList<Any>(), next(9000000))
        assertEquals(0L, loan.repaid(overpaid(9000000))!!.leftGr)
    }

    @Test
    fun `podział poprawiony według banku zmienia następne raty`() {
        val fixed = whole.entries.take(12).map { it.copy(items = listOf(it.items[0].copy(amountGr = 90000), it.items[1].copy(amountGr = 34500))) }
        assertEquals(6000000L - 12 * 90000, loan.repaid(fixed)!!.leftGr)
        assertEquals("odsetki od tego, co zostało", split(87671, 36829), loan.copy(added = 12).due(LocalDate.of(2027, 1, 10), fixed).entries.single().parts())
    }

    @Test
    fun `dawne raty po podziale mają te same kwoty, daty, przebiegi i godziny`() {
        val old = plain.due(LocalDate.of(2026, 6, 10), emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L, odometerKm = 80000 + i, time = LocalTime.NOON, place = "Bank") }
        val byHand = old[2].copy(items = listOf(old[2].items[0].copy(description = null), ExpenseItem(2004, 5000)))
        val overpayment = expense(50, "04-20", 300000, category = BuiltInCategories.INSTALLMENT)
        val history = old.take(2) + byHand + old.drop(3) + overpayment
        val divided = loan.divide(history)
        assertEquals("nadpłata zostaje cała", listOf(1L, 2L, 3L, 4L, 5L, 6L), divided.map { it.id })
        assertEquals(history.dropLast(1).map { it.copy(items = emptyList()) to it.amountGr }, divided.map { it.copy(items = emptyList()) to it.amountGr })
        assertEquals(listOf(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST, 2004L), divided[2].items.map { it.categoryId })
        assertEquals("policzone tak samo przed podziałem i po nim", loan.repaid(history), loan.repaid(divided + overpayment))
        assertEquals("drugi raz nie ma czego dzielić", emptyList<Expense>(), loan.divide(divided + overpayment))
    }

    @Test
    fun `zmiana raty liczy oprocentowanie od tego, co zostało`() {
        val twelve = whole.entries.take(12)
        val now = loan.copy(added = 12)
        assertEquals("bez zmian to samo", 898, now.withNewRate(twelve)!!.credit!!.yearlyBasisPoints)
        assertEquals(1147, now.copy(amountGr = 130500).withNewRate(twelve)!!.credit!!.yearlyBasisPoints)
        assertEquals("48 rat po 1000 zł nie spłaci 50 046,50 zł", null, now.copy(amountGr = 100000).withNewRate(twelve))
        assertEquals(plain, plain.withNewRate(twelve))
    }

    @Test
    fun `podzielona rata ma w historii numer, a w zakupie liczy się raz i w całości`() {
        val entry = whole.entries[12]
        val names = BuiltInCategories.all.associateBy { it.id }
        assertEquals("Rata 13 z 60", History.title(entry, names))
        assertEquals("13 z 60", entry.items[0].description)
        assertEquals("Rata i odsetki", History.title(entry.copy(items = entry.items.map { it.copy(description = null) }), names))
        val bought = purchase(whole.entries.take(2) + expense(9, "01-03", 2500000, category = BuiltInCategories.OWN_PAYMENT), BuiltInCategories.all)
        assertEquals(Triple(2, 249000L, 1), Triple(bought.installments, bought.installmentsGr, bought.payments.size))
        assertEquals("ta sama rata nie dochodzi drugi raz", 0, loan.copy(added = 12).due(LocalDate.of(2027, 1, 10), listOf(entry)).entries.size)
    }

    @Test
    fun `wpłaty liczą się od pierwszej raty, także gdy termin później przesunięto`() {
        val moved = plain.copy(firstMonth = YearMonth.of(2026, 3), added = 2)
        assertEquals(from, moved.creditStart(whole.entries.take(2)))
        assertEquals(LocalDate.of(2026, 3, 10), moved.creditStart(emptyList()))
        val earlier = expense(1, "01-02", 700000, category = BuiltInCategories.INSTALLMENT)
        assertEquals("wpłata sprzed kredytu", 6000000L, loan.repaid(listOf(earlier))!!.leftGr)
    }
}
