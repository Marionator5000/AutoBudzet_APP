package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankBalanceTest {
    private val first = LocalDate.of(2026, 1, 10)
    private fun plan(amount: Long, credit: Long = 6000000, count: Int = 60, added: Int = 0) =
        Loan(1, amount, YearMonth.of(2026, 1), day = 10, count = count, added = added, credit = Credit(credit, first))

    private fun List<Entry>.with(changed: List<Expense>): List<Expense> = changed.associateBy { it.id }.let { by -> map { by[it.id] ?: it } }.filterIsInstance<Expense>()

    /** Raty o podanych kwotach, podzielone przez aplikację. */
    private fun Loan.history(amounts: List<Long>): List<Expense> {
        val raw = amounts.mapIndexed { i, gr -> Expense(i + 1L, 1, dateOf(i + 1), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, "${i + 1} z $count"))) }
        return raw.with(copy(added = amounts.size).due(dateOf(amounts.size), raw, divide = Divide.ALL).divided)
    }

    private fun Expense.typed(interest: Long) = copy(items = listOf(items[0].copy(amountGr = installmentGr - interest), items[1].copy(amountGr = interest)))
    private val Expense.interest get() = items[1].amountGr

    @Test
    fun `kwota z banku zmienia tylko podział rat, a przyszłe spłacają ją do końca`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val left = loan.repaid(history)!!.leftGr
        val (after, divided, before, now) = loan.confirm(12, left + 7340, history)!!
        assertEquals(left to left + 7340, before.leftGr to now.leftGr)
        assertEquals("o tyle więcej odsetek", 7340L, now.interestGr - before.interestGr)
        val changed = history.with(divided)
        assertEquals("kwoty rat te same", history.map { it.amountGr }, changed.map { it.amountGr })
        assertTrue("im większe odsetki, tym większa zmiana", (changed[0].interest - history[0].interest) > (changed[11].interest - history[11].interest))
        assertEquals("kredyt kończy się o czasie", 48 to 0L, after.forecast(changed)!!.run { installments to unpaidGr })
        assertEquals("ostatni wiersz harmonogramu", 0L, after.schedule(changed).last().leftGr)
        assertEquals(listOf(BankBalance(12, left + 7340, 12 * 124500L)), after.activeBalances(changed))
        assertEquals("codzienne sprawdzenie niczego nie rusza", emptyList<Expense>(), after.due(LocalDate.of(2026, 12, 26), changed).divided)
    }

    @Test
    fun `bank, który liczy dni i długi pierwszy okres`() {
        val yearly = 0.0445
        val amount = installmentGr(6000000, (yearly / 12 * 1e9).roundToLong(), 48)
        val loan = plan(amount, count = 48, added = 12)
        var left = 6000000L
        var day = first.minusDays(44)
        repeat(12) { i -> val next = loan.dateOf(i + 1); left -= amount - (left * yearly * ChronoUnit.DAYS.between(day, next) / 365).roundToLong(); day = next }
        val history = loan.history(List(12) { amount })
        assertTrue("sama aplikacja się myli", abs(loan.repaid(history)!!.leftGr - left) > 5000)
        val (after, divided) = loan.confirm(12, left, history)!!
        var changed = history.with(divided)
        assertEquals(left, after.repaid(changed)!!.leftGr)
        repeat(6) { i -> val next = loan.dateOf(13 + i); left -= amount - (left * yearly * ChronoUnit.DAYS.between(day, next) / 365).roundToLong(); day = next }
        val due = after.due(day, changed)
        changed = changed + due.entries.mapIndexed { i, entry -> entry.copy(id = 100L + i) }
        assertTrue("pół roku później różnica nie większa niż kilka złotych", abs(after.copy(added = due.added).repaid(changed)!!.leftGr - left) < 600)
    }

    @Test
    fun `druga kwota z banku zostawia pierwszą, a poprawiona wcześniejsza nie psuje późniejszej`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        fun left(n: Int, entries: List<Expense>) = loan.leftAfter(n, entries)!!
        val one = loan.confirm(6, left(6, history) + 3000, history)!!
        val middle = history.with(one.divided)
        val two = one.loan.confirm(12, left(12, middle) + 2500, middle)!!
        val both = middle.with(two.divided)
        assertEquals("do szóstej bez zmian", middle.take(6), both.take(6))
        assertEquals(listOf(6, 12), two.loan.credit!!.bank.map { it.number })
        val again = two.loan.confirm(6, left(6, history) + 1000, both)!!
        val last = both.with(again.divided)
        assertEquals(left(6, history) + 1000 to left(12, both), left(6, last) to left(12, last))
        assertEquals("nie do pogodzenia z późniejszą, więc zostaje ostatnio wpisana", listOf(6), two.loan.confirm(6, left(12, both) + 6 * 124500 + 100, both)!!.loan.credit!!.bank.map { it.number })
        assertNull("więcej, niż wynosi cały kredyt", loan.confirm(12, 7000000, history))
        assertNull("mniej, niż dałyby same raty", loan.confirm(12, 6000000 - 12 * 124500 - 1, history))
        assertNull("takiej raty nie ma", loan.confirm(13, 5000000, history))
    }

    @Test
    fun `odsetki wpisane ręcznie zostają, a wyrównują je późniejsze raty`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val (confirmed, divided) = loan.confirm(12, loan.repaid(history)!!.leftGr + 5000, history)!!
        val changed = history.with(divided)
        var entries = changed
        var now = confirmed
        // Tak jak przepisywanie z harmonogramu, rata po racie
        for (i in 0..10) {
            entries = entries.map { if (it.id == i + 1L) it.typed(changed[i].interest + 100 - 7L * i) else it }
            now.retyped(i + 1L, entries)?.let { (l, others) -> now = l; entries = entries.with(others) }
            (0..i).forEach { assertEquals("rata ${it + 1} po wpisaniu ${i + 1}", changed[it].interest + 100 - 7L * it, entries[it].interest) }
            assertEquals(confirmed.credit!!.bank.single().leftGr, now.repaid(entries)!!.leftGr)
        }
        val typed = changed.map { if (it.id == 12L) it.typed(1) else it }
        assertEquals("przy ostatniej wyrównują wcześniejsze", 1L, typed.with(confirmed.retyped(12, typed)!!.second)[11].interest)
        val single = loan.confirm(1, loan.leftAfter(1, history)!! + 1000, history)!!
        val other = history.with(single.divided).map { if (it.id == 1L) it.typed(5) else it }
        assertEquals("nie ma czym wyrównać, więc kwota z banku znika, a wpisane odsetki zostają", emptyList<BankBalance>() to emptyList<Expense>(), single.loan.retyped(1, other)!!.let { (l, others) -> l.credit!!.bank to others })
    }

    @Test
    fun `usunięta rata albo dopisana nadpłata wyłącza kwotę z banku, a cofnięcie ją przywraca`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val (confirmed, divided) = loan.confirm(12, loan.repaid(history)!!.leftGr + 5000, history)!!
        val changed = history.with(divided)
        val without = changed.filter { it.id != 5L }
        assertEquals(emptyList<BankBalance>(), confirmed.activeBalances(without))
        assertEquals(emptyList<Expense>(), confirmed.due(LocalDate.of(2026, 12, 26), without).divided)
        assertEquals("po cofnięciu wszystko jak było", emptyList<Expense>() to 1, confirmed.due(LocalDate.of(2026, 12, 26), changed).divided to confirmed.activeBalances(changed).size)
        val extra = Expense(50, 1, LocalDate.of(2026, 8, 1), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 500000, OVERPAYMENT)))
        assertEquals("nadpłata zmniejsza dług także mimo kwoty z banku", confirmed.repaid(changed)!!.leftGr - 500000, confirmed.repaid(changed + extra)!!.leftGr)
        assertEquals(emptyList<BankBalance>(), confirmed.activeBalances(changed + extra))
    }

    @Test
    fun `poprawiona kwota raty zostawia kwotę z banku`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val left = loan.repaid(history)!!.leftGr + 5000
        val (confirmed, divided) = loan.confirm(12, left, history)!!
        val changed = history.with(divided)
        for (lasting in listOf(false, true)) {
            val change = confirmed.changeInstallment(changed[7].let { it.copy(items = listOf(it.items[0].copy(amountGr = 125000 - it.interest), it.items[1])) }, lasting, typedInterest = false, changed)!!
            val after = changed.with(change.others + change.entry)
            assertEquals("na stałe: $lasting", left, change.loan.repaid(after)!!.leftGr)
            assertEquals(listOf(12), change.loan.activeBalances(after).map { it.number })
        }
    }

    @Test
    fun `po nadpłacie, która skróciła kredyt, zostaje oprocentowanie, a zmienia się liczba rat`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val result = loan.overpay(1000000, LocalDate.of(2026, 6, 20), history, LocalDate.of(2026, 12, 26))
        val now = result.loan.copy(added = 12)
        val entries = (history + result.entry.copy(id = 99)).let { all -> all.with(now.due(LocalDate.of(2026, 12, 26), all, divide = Divide.ALL, after = result.entry.date).divided) }
        val rate = now.yearlyBasisPoints(entries)
        val (confirmed, divided) = now.confirm(12, now.repaid(entries)!!.leftGr + 9000, entries)!!
        val after = entries.with(divided)
        assertEquals(rate, confirmed.yearlyBasisPoints(after))
        assertEquals(0L, confirmed.forecast(after)!!.unpaidGr)
    }

    @Test
    fun `kwota podana po nadpłacie nie odejmuje jej drugi raz`() {
        val loan = plan(124500, added = 12)
        val extra = Expense(50, 1, LocalDate.of(2026, 12, 20), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 500000, OVERPAYMENT)))
        val history = loan.history(List(12) { 124500 }) + extra
        val points = loan.paidPoints(history)
        assertEquals(listOf(12 to false, 12 to true), points.takeLast(2).map { it.number to it.early })
        val now = points.last()
        assertEquals(loan.repaid(history)!!.leftGr to 500000L, now.leftGr to now.sinceGr)
        val (confirmed, divided) = loan.confirm(now.number, now.leftGr + 7000 + now.sinceGr, history)!!
        assertEquals("tyle, ile podał bank po nadpłacie", now.leftGr + 7000, confirmed.repaid(history.with(divided))!!.leftGr)
        assertEquals("bez żadnej raty nie ma czego porównać", emptyList<PaidPoint>(), loan.paidPoints(listOf(extra)))
    }

    @Test
    fun `wcześniejsza kwota nie zmienia odsetek wpisanych ręcznie później`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 }).map { if (it.id == 9L) it.typed(41000) else it }
        val (confirmed, divided) = loan.confirm(6, loan.leftAfter(6, history)!! + 3000, history)!!
        val after = history.with(divided)
        assertEquals(41000L, after[8].interest)
        assertNotEquals("inne późniejsze liczą się od kwoty z banku", history[7].interest, after[7].interest)
        assertEquals(loan.leftAfter(6, history)!! + 3000, confirmed.leftAfter(6, after))
    }

    @Test
    fun `kredyt z oprocentowaniem ze starszej wersji zachowuje kwotę z banku po poprawieniu raty`() {
        val loan = plan(124500, added = 12).let { it.copy(credit = it.credit!!.copy(rateNano = 7483000)) }
        val history = loan.history(List(12) { 124500 })
        val left = loan.repaid(history)!!.leftGr + 4000
        val (confirmed, divided) = loan.confirm(12, left, history)!!
        val changed = history.with(divided)
        val change = confirmed.changeInstallment(changed[7].let { it.copy(items = listOf(it.items[0].copy(amountGr = 124600 - it.interest), it.items[1])) }, false, typedInterest = false, changed)!!
        val after = changed.with(change.others + change.entry)
        assertEquals(left to listOf(12), change.loan.repaid(after)!!.leftGr to change.loan.activeBalances(after).map { it.number })
    }

    @Test
    fun `pierwsza rata przesunięta na wcześniejszy dzień nadal się liczy`() {
        val loan = plan(124500, added = 12)
        val history = loan.history(List(12) { 124500 })
        val moved = history.map { if (it.id == 1L) it.copy(date = LocalDate.of(2026, 1, 9)) else it }
        val now = loan.startingEarlier(moved)
        assertEquals(loan.repaid(history)!!.leftGr to 12, now.repaid(moved)!!.leftGr to now.paidPoints(moved).size)
        assertEquals("bez przesunięcia nic się nie zmienia", loan, loan.startingEarlier(history))
    }

    /** Losowe zmiany jedna po drugiej: suma zawsze się zgadza, a odsetki nigdy nie są ujemne ani większe niż rata. */
    @Test
    fun `losowe kwoty z banku i poprawki`() {
        repeat(3000) { seed ->
            val random = Random(seed)
            val count = random.nextInt(12, 97)
            val credit = random.nextLong(1_000_000, 15_000_000)
            val amount = installmentGr(credit, random.nextLong(1_000_000, 10_000_000), count)
            val added = random.nextInt(1, count)
            var loan = plan(amount, credit, count, added)
            var amounts = amount
            var entries = loan.history(List(added) { if (random.nextInt(10) == 0) amounts = amounts * random.nextLong(96, 104) / 100; amounts })
            loan = loan.copy(amountGr = amounts)
            val bank = mutableMapOf<Int, Long>()
            repeat(random.nextInt(1, 6)) {
                val number = random.nextInt(1, added + 1)
                if (random.nextInt(3) > 0) {
                    val left = loan.leftAfter(number, entries)!! + random.nextLong(-20000, 20000)
                    if (left <= 0) return@repeat
                    val confirmed = loan.confirm(number, left, entries) ?: return@repeat
                    entries = entries.with(confirmed.divided)
                    loan = confirmed.loan
                    bank.clear()
                    loan.credit!!.bank.forEach { bank[it.number] = it.leftGr }
                    assertEquals("ziarno $seed", left, bank[number])
                } else {
                    val entry = entries[number - 1]
                    val gr = (entry.installmentGr * random.nextLong(90, 110) / 100).coerceAtLeast(entry.interest)
                    val change = loan.changeInstallment(entry.copy(items = listOf(entry.items[0].copy(amountGr = gr - entry.interest), entry.items[1])), random.nextBoolean(), false, entries) ?: return@repeat
                    entries = entries.with(change.others + change.entry)
                    loan = change.loan
                }
                bank.forEach { (n, left) -> if (loan.activeBalances(entries).any { it.number == n }) assertEquals("ziarno $seed, rata $n", left, loan.leftAfter(n, entries)) }
                assertTrue("ziarno $seed", entries.all { it.interest in 0..it.installmentGr })
                assertEquals("ziarno $seed: drugi raz nic nowego", emptyList<Expense>(), loan.due(loan.dateOf(added), entries).divided)
                loan.schedule(entries)
            }
        }
    }

    /** Dawniej podział tych samych rat zależał od tego, którą poprawiono najpierw. */
    @Test
    fun `podział nie zależy od kolejności poprawiania rat`() {
        val wanted = listOf(126000L) + List(4) { 124500L } + List(7) { 123700L }
        val results = mutableMapOf<Long, MutableSet<List<Long>>>()
        repeat(400) { seed ->
            val random = Random(seed)
            var loan = plan(listOf(126000L, 124500L, 123700L).random(random), added = 12)
            var entries = loan.history(List(12) { loan.amountGr })
            var guard = 0
            while (entries.map { it.amountGr } != wanted && guard++ < 60) {
                val i = wanted.indices.filter { entries[it].amountGr != wanted[it] }.random(random)
                val old = entries[i]
                val change = loan.changeInstallment(old.copy(items = listOf(old.items[0].copy(amountGr = wanted[i] - old.interest), old.items[1])), random.nextBoolean(), false, entries)!!
                entries = entries.with(change.others + change.entry)
                loan = change.loan
            }
            if (entries.map { it.amountGr } == wanted) results.getOrPut(loan.amountGr) { mutableSetOf() } += entries.map { it.interest }
        }
        assertNotEquals(0, results.size)
        results.forEach { (amount, splits) -> assertEquals("przyszła rata $amount", 1, splits.size) }
    }
}
