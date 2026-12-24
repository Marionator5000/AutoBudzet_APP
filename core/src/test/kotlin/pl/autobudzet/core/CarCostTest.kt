package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Liczby z makiety: kupione za 85 000 zł na raty, sprzedane po roku za 72 000 zł. */
class CarCostTest {
    private val sold = LocalDate.of(2026, 12, 20)
    private val former = Former(sold, saleGr = 7200000, km = 84500)
    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 62100, bought = Bought(8500000, LocalDate.of(2025, 12, 3)), former = former)
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))
    private val installments = plan.due(sold, emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
    private val loan = plan.copy(added = 12)
    private fun paid(id: Long, date: String, gr: Long, category: Long) = Expense(id, 1, LocalDate.parse(date), null, listOf(ExpenseItem(category, gr)))
    private val own = paid(50, "2025-12-03", 2500000, BuiltInCategories.OWN_PAYMENT)
    private val running = listOf(
        Refuel(60, 1, LocalDate.of(2026, 5, 1), 70000, 974400, 6000, 1624000, FuelType.BENZYNA, null, full = true, missedPrevious = false),
        paid(61, "2026-06-01", 318000, BuiltInCategories.SERVICE), paid(62, "2026-02-01", 245000, BuiltInCategories.POLICY), paid(63, "2026-03-01", 112000, BuiltInCategories.PARKING),
    )
    private val payoff = loan.payOff(5016967, sold, installments, sold).entry.copy(id = 70)
    private fun cost(entries: List<Entry> = running + own + installments + payoff, car: Car = this.car, loan: Loan? = this.loan) = carCost(car, entries, BuiltInCategories.all, loan)!!
    private fun CarCost.parts() = listOf(lossGr, feesGr, interestGr, runningGr)
    private fun CarCost.fromSpending() = spentGr + missingGr + futureGr + soldDebtGr - (saleGr ?: 0)

    @Test
    fun `sprzedane auto jak na makiecie`() {
        val cost = cost()
        assertEquals(3460367L, cost.costGr)
        assertEquals(listOf(1300000L, 0L, 510967L, 1649400L), cost.parts())
        assertEquals(10660367L to cost.costGr, cost.spentGr to cost.fromSpending())
        assertEquals(22400 to 154L, cost.km to cost.perKmGr)
        assertEquals("na miesiąc", 2757L, cost.perMonthGr!! / 100)
        assertEquals(listOf(974400L, 318000L, 245000L, 112000L), cost.running.map { it.amountGr })
        assertEquals("auto w użyciu nie ma podsumowania", null, carCost(car.copy(former = null), running, BuiltInCategories.all, loan))
    }

    @Test
    fun `raty, które zostały, dolicza albo uznaje za przejęte`() {
        val without = running + own + installments
        val repaying = cost(without, car.copy(former = former.copy(repaying = true)))
        assertEquals("cały kredyt i wszystkie odsetki z umowy", listOf(1300000L, 0L, 1470000L, 1649400L), repaying.parts())
        assertEquals(5004650L + 971350 to 0L, repaying.futureGr to repaying.takenOverGr)
        assertEquals(repaying.costGr, repaying.fromSpending())
        val gone = cost(without)
        assertEquals("cena obejmuje przejęty dług, a przyszłych odsetek już nie ma", listOf(1300000L, 0L, 498650L, 1649400L), gone.parts())
        assertEquals(5004650L to gone.costGr, gone.soldDebtGr to gone.fromSpending())
        val written = cost(without, car.copy(former = Former(sold)))
        assertEquals("bez sprzedaży koszt to dokładnie to, co wydano", without.sumOf { it.amountGr }, written.costGr)
        assertEquals(8500000L - 5004650, written.lossGr)
        val given = cost(car = car.copy(former = Former(sold)))
        assertEquals("oddane bez pieniędzy i bez długu", 8500000L to 10660367L, given.lossGr to given.costGr)
    }

    @Test
    fun `opłaty, brakujące wpłaty i zaokrąglenia banku`() {
        val fee = cost(running + own + installments + payoff + paid(80, "2025-12-03", 150000, 2004))
        assertEquals("prowizja", 150000L to 3460367L + 150000, fee.feesGr to fee.costGr)
        val tax = cost(running + installments + payoff + paid(80, "2025-12-05", 170000, BuiltInCategories.PCC))
        assertEquals("PCC nie chowa się w brakującej wpłacie", listOf(170000L, 2500000L, 3460367L + 170000), listOf(tax.feesGr, tax.missingGr, tax.costGr))
        assertEquals(tax.costGr, tax.fromSpending())
        val missing = cost(running + installments + payoff)
        assertEquals("bez wpłaty własnej w historii koszt jest ten sam", 2500000L to 3460367L, missing.missingGr to missing.costGr)
        assertEquals(missing.costGr, missing.fromSpending())
        val cheaper = loan.payOff(5000000, sold, installments, sold).entry.copy(id = 70)
        val rounded = cost(running + own + installments + cheaper)
        assertEquals("bank policzył 46,50 zł mniej, więc tańszy był kredyt", listOf(1300000L, 498650L - 4650, 0L), listOf(rounded.lossGr, rounded.interestGr, rounded.missingGr))
        val same = cost(running + own + installments + cheaper, car.copy(former = former.copy(saleGr = 8500000)))
        assertEquals("sprzedane za tyle, za ile kupiono", 0L, same.lossGr)
        val lowest = loan.payOff(4905000, sold, installments, sold).entry.copy(id = 70)
        assertEquals("najniższa kwota, jaką przyjmuje formularz", 0L, cost(running + own + installments + lowest).missingGr)
        assertEquals(rounded.costGr, rounded.fromSpending())
        val whole = installments.map { it.copy(items = listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, it.amountGr))) }
        val undivided = cost(running + own + whole, car.copy(former = former.copy(repaying = true)), loan.copy(credit = null))
        assertEquals("bez kwoty kredytu odsetki są w opłatach", true to 1470000L, undivided.undivided to undivided.feesGr)
        assertEquals(undivided.costGr, undivided.fromSpending())
        val all = plan.copy(credit = null).due(LocalDate.of(2031, 1, 1), emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
        val ended = cost(running + own + all, loan = null)
        assertEquals("raty zakończone, ale nadal bez podziału", true to 1470000L, ended.undivided to ended.feesGr)
        assertEquals("podzielone", false, cost(loan = null).undivided)
    }

    @Test
    fun `bez ceny zakupu zostają odsetki i jazda, a bez przebiegu nie ma kosztu kilometra`() {
        val unknown = cost(car = car.copy(bought = null))
        assertEquals(listOf(0L, 0L, 510967L, 1649400L), unknown.parts())
        val still = cost(listOf(paid(1, "2026-12-10", 1000, BuiltInCategories.PARKING)), car.copy(bought = null, former = Former(sold)), null)
        assertEquals(listOf(null, null, null), still.run { listOf(km, perKmGr, perMonthGr) })
        assertEquals("ostatni znany przebieg, gdy nie podano nowego", 70000 - 62100, cost(car = car.copy(former = former.copy(km = null))).km)
        assertEquals("nowy licznik", 70000 - 62100 + 0, cost(car = car.copy(former = former.copy(km = 300))).km)
        assertEquals("puste auto", 0L to sold, cost(emptyList(), car.copy(bought = null), null).run { costGr to from })
        assertEquals("sprzedane drożej", -500000L, cost(car = car.copy(former = former.copy(saleGr = 9000000))).lossGr)
    }

    @Test
    fun `części zawsze dają koszt, który wynika z wydatków`() {
        val random = Random(21)
        repeat(500) { i ->
            val entries = (running + own + installments + payoff).filter { random.nextInt(4) > 0 }
            val some = car.copy(
                bought = Bought(random.nextLong(1_000_000, 12_000_000), LocalDate.of(2025, 12, 3)),
                former = Former(sold, random.nextBoolean(), random.nextLong(100_000, 12_000_000).takeIf { random.nextInt(5) > 0 }),
            )
            val cost = cost(entries, some, listOf(loan, loan.copy(credit = null), null).random(random))
            assertEquals("powtórzenie $i", cost.fromSpending(), cost.costGr)
        }
    }
}
