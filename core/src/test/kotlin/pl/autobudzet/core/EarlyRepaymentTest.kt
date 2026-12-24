package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kwoty w asercjach pochodzą z osobnego modelu kredytu, a nie z tego kodu. */
class EarlyRepaymentTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val plan = Loan(1, 124500, YearMonth.of(2026, 1), day = 10, count = 60, credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!))
    private val history = plan.due(today, emptyList()).entries.mapIndexed { i, entry -> entry.copy(id = i + 1L) }
    private val loan = plan.copy(added = 12)
    /** Wszystkie odsetki z umowy: 60 × 1245 zł − 60 000 zł. */
    private val before = loan.allInterestGr(history).also { assertEquals(1470000L, it) }

    @Test
    fun `nadpłata skraca kredyt albo obniża ratę`() {
        val day = LocalDate.of(2026, 12, 20)
        val shorter = loan.overpay(1000000, day, history, today)
        assertEquals(Triple(4004650L, 37, LocalDate.of(2030, 1, 10)), Triple(shorter.leftGr, shorter.forecast.installments, shorter.lastDate))
        assertEquals("mniej odsetek", 377334L, before - shorter.interestGr)
        assertEquals(0 to 124500L, shorter.changed to shorter.loan.amountGr)
        val amount = loan.lowerAmountGr(history, shorter)!!
        assertEquals(99623L, amount)
        val lower = loan.overpay(1000000, day, history, today, amount)
        assertEquals(Triple(48, LocalDate.of(2030, 12, 10), 0L), Triple(lower.forecast.installments, lower.lastDate, lower.forecast.unpaidGr))
        assertEquals(194096L, before - lower.interestGr)
        assertEquals("Nadpłata kredytu", History.title(shorter.entry, BuiltInCategories.all.associateBy { it.id }))
    }

    @Test
    fun `nadpłata z przeszłości zmienia podział późniejszych rat, a wcześniejszych i kwot nie`() {
        val back = loan.overpay(1000000, LocalDate.of(2026, 6, 20), history, today)
        assertEquals(6 to 3958886L, back.changed to back.leftGr)
        val due = back.loan.due(today, history + back.entry, divide = Divide.ALL, after = back.entry.date).divided.sortedBy { it.date }
        assertEquals((7L..12L).toList(), due.map { it.id })
        assertEquals(listOf(90714L, 33786L) to listOf(94160L, 30340L), due.first().items.map { it.amountGr } to due.last().items.map { it.amountGr })
        assertEquals(setOf(124500L), due.map { it.amountGr }.toSet())
        assertEquals("odsetki zapłacone i przyszłe", 452886L + 579481, back.interestGr)
        assertEquals(98485L, loan.lowerAmountGr(history, back))
    }

    @Test
    fun `nadpłata sprzed pierwszej raty też spłaca kredyt`() {
        val early = plan.overpay(1000000, LocalDate.of(2026, 1, 3), emptyList(), LocalDate.of(2026, 1, 5))
        assertEquals(5000000L to LocalDate.of(2026, 1, 3), early.leftGr to early.loan.credit!!.from)
    }

    @Test
    fun `nadpłata równa racie, w dniu raty, ani jej nie zastępuje, ani nie udaje`() {
        val day = LocalDate.of(2027, 1, 10)
        val entry = loan.overpay(124500, day, history, LocalDate.of(2027, 1, 9)).entry.copy(id = 50)
        val due = loan.due(day, history + entry)
        assertEquals("rata i tak dochodzi", listOf("13 z 60"), due.entries.map { it.items[0].description })
        val rows = loan.copy(added = 13).schedule(history + entry + due.entries.single().copy(id = 51)).filter { it.date == day }
        assertEquals(setOf("13. rata", "Nadpłata"), rows.map { it.title }.toSet())
        val unlabelled = Loan(1, 124500, YearMonth.of(2026, 12), 20, 5).due(today, listOf(entry.copy(date = LocalDate.of(2026, 12, 20))), creating = true)
        assertEquals("także przy zakładaniu rat", 1, unlabelled.entries.size)
    }

    @Test
    fun `spłata całości kończy raty, a nadwyżka to odsetki`() {
        val day = LocalDate.of(2026, 12, 20)
        assertEquals("dziesięć dni po racie", 12317L, loan.accruedGr(history, day))
        val done = loan.payOff(5004650 + 12317, day, history, today)
        assertEquals(listOf(5004650L, 12317L), done.entry.items.map { it.amountGr })
        assertEquals(0L to 0, done.leftGr to done.forecast.installments)
        assertEquals("odsetki, których już nie będzie", 971350L - 12317, before - done.interestGr)
        val after = history + done.entry.copy(id = 60)
        assertEquals("następne raty nie dochodzą", emptyList<Expense>() to 12, done.loan.due(LocalDate.of(2027, 5, 1), after).run { entries to added })
        assertEquals("po usunięciu wpisu wracają", 5, done.loan.due(LocalDate.of(2027, 5, 11), history).entries.size)
        assertEquals("Spłata kredytu", History.title(done.entry, BuiltInCategories.all.associateBy { it.id }))
    }

    @Test
    fun `bank chce trochę mniej, niż wynika z historii`() {
        val done = loan.payOff(5000000, LocalDate.of(2026, 12, 20), history, today)
        assertEquals(listOf(5000000L, 0L), done.entry.items.map { it.amountGr })
        assertEquals("kwota kredytu zostaje, a dług znika", loan to 0L, done.loan to done.leftGr)
        val after = history + done.entry.copy(id = 60)
        assertEquals(5995350L to 0L, done.loan.repaid(after)!!.run { creditGr to leftGr })
        assertEquals(0L, done.loan.schedule(after).last().leftGr)
    }

    @Test
    fun `odsetki liczą się od ostatniej raty, a przed pierwszą od poprzedniego miesiąca`() {
        assertEquals("ten sam dzień", 0L, loan.accruedGr(history, LocalDate.of(2026, 12, 10)))
        assertEquals("dawno nie było raty", loan.accruedGr(history, LocalDate.of(2027, 1, 10)), loan.accruedGr(history, LocalDate.of(2027, 6, 1)))
        assertTrue(plan.accruedGr(emptyList(), LocalDate.of(2025, 12, 31)) in 1..45000)
        assertEquals(6, loan.installmentsAfter(LocalDate.of(2026, 6, 20), history))
    }

    @Test
    fun `harmonogram łączy historię z tym, co będzie, i kończy się na zerze`() {
        val rows = loan.schedule(history)
        assertEquals(60, rows.size)
        assertEquals(12, rows.count { it.paid })
        assertEquals(ScheduleRow(12, "12. rata", LocalDate.of(2026, 12, 10), 86390, 38110, 5004650, paid = true), rows[11])
        assertEquals(ScheduleRow(13, "13. rata", LocalDate.of(2027, 1, 10), 87037, 37463, 4917613, paid = false), rows[12])
        assertEquals(0L to LocalDate.of(2030, 12, 10), rows.last().leftGr to rows.last().date)
        assertEquals(6000000L to 1470000L, rows.sumOf { it.creditGr } to rows.sumOf { it.interestGr })
        val shorter = loan.overpay(1000000, LocalDate.of(2026, 12, 20), history, today)
        val after = loan.schedule(history + shorter.entry.copy(id = 99))
        assertEquals("z nadpłatą między ratami", listOf("12. rata", "Nadpłata", "13. rata"), after.map { it.title }.subList(11, 14))
        assertEquals(50, after.size)
        assertEquals("ostatnia jest mniejsza", 115799L to 867L, after.last().run { creditGr to interestGr })
        assertEquals("bez kwoty kredytu nie ma czego pokazać", emptyList<ScheduleRow>(), loan.copy(credit = null).schedule(history))
    }

    @Test
    fun `rata bez odsetek dzieli kredyt po równo`() {
        assertEquals(100000L, installmentGr(6000000, 0, 60))
        assertEquals("w górę, żeby starczyło", 33334L, installmentGr(100000, 0, 3))
        assertEquals(124500L, installmentGr(6000000, plan.credit!!.rateNano!!, 60))
    }

    @Test
    fun `spłata całości zamyka kredyt mimo późniejszych poprawek`() {
        val day = LocalDate.of(2026, 12, 20)
        val payoff = loan.payOff(5004650 + 12317, day, history, today).entry.copy(id = 60)
        val later = LocalDate.of(2027, 5, 11)
        fun added(loan: Loan, entries: List<Entry>) = loan.due(later, entries).let { it.entries.size to it.added }
        val lower = payoff.copy(items = listOf(payoff.items[0].copy(amountGr = 4999650), payoff.items[1]))
        assertEquals("bank policzył mniej", 0 to 12, added(loan, history + lower))
        val corrected = history.map { if (it.id == 5L) it.copy(items = listOf(it.items[0].copy(amountGr = it.items[0].amountGr - 1500), it.items[1].copy(amountGr = it.items[1].amountGr + 1500))) else it }
        assertEquals("inne odsetki w dawnej racie", 0 to 12, added(loan, corrected + payoff))
        assertEquals("inna kwota kredytu", 0 to 12, added(loan.copy(credit = loan.credit!!.copy(amountGr = 6050000)), history + payoff))
    }

    @Test
    fun `niższa rata po wcześniejszym skróceniu nie wydłuża kredytu`() {
        val first = loan.overpay(2000000, LocalDate.of(2026, 12, 12), history, today).entry.copy(id = 60)
        val entries = history + first
        assertEquals(27, loan.forecast(entries)!!.installments)
        val shorter = loan.overpay(200000, LocalDate.of(2026, 12, 20), entries, today)
        val amount = loan.lowerAmountGr(entries, shorter)!!
        val lower = loan.overpay(200000, LocalDate.of(2026, 12, 20), entries, today, amount)
        assertEquals(Triple(27, LocalDate.of(2029, 3, 10), 0L), Triple(lower.forecast.installments, lower.lastDate, lower.forecast.unpaidGr))
        assertEquals("plan ma już tyle rat, ile naprawdę będzie", 39, lower.loan.count)
        assertTrue("i mniej odsetek niż bez tej nadpłaty", lower.interestGr < loan.allInterestGr(entries))
    }

    @Test
    fun `raty wpisane ręcznie dostają numery, gdy rata maleje`() {
        val byHand = history.mapIndexed { i, entry -> if (i < 5) entry.copy(items = listOf(entry.items[0].copy(description = null), entry.items[1])) else entry }
        val lower = loan.overpay(3200000, LocalDate.of(2026, 2, 20), byHand, today, 38730)
        assertEquals((1..5).map { "$it z 60" }, lower.numbered.sortedBy { it.date }.map { it.items[0].description })
        assertEquals("kwoty zostają", setOf(124500L), lower.numbered.map { it.amountGr }.toSet())
        assertEquals("wszystkie po 20 lutego dzielą się od nowa", 10, lower.changed)
        val replaced = lower.numbered.associateBy { it.id }
        val rows = lower.loan.schedule(byHand.map { replaced[it.id] ?: it } + lower.entry.copy(id = 60)).filter { it.paid }
        assertEquals(12 to 1, rows.count { it.number != null } to rows.count { it.title == "Nadpłata" })
    }

    @Test
    fun `ręczny opis z wielkiej litery też jest nadpłatą`() {
        val entry = Expense(60, 1, LocalDate.of(2027, 1, 10), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500, "Nadpłata ")))
        assertEquals(true to "Nadpłata kredytu", entry.isEarly to entry.installment())
        assertEquals("nie zajmuje miejsca raty", 1, loan.due(LocalDate.of(2027, 1, 10), history + entry).entries.size)
        assertEquals("i nie jest ratą do usunięcia przed spłatą", 0, loan.installmentsAfter(LocalDate.of(2027, 1, 5), history + entry))
    }

    @Test
    fun `kredyt liczy się od nadpłaty sprzed pierwszej raty, ale nie od wpłat na poprzedni kredyt`() {
        fun early(date: String, what: String) = Expense(0, 1, LocalDate.parse(date), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 500000, what)))
        fun start(vararg entries: Expense) = plan.creditStart(entries.toList(), today, creating = true).toString()
        assertEquals("2026-01-03", start(early("2026-01-03", OVERPAYMENT)))
        assertEquals("poprzedni kredyt spłacony tuż przed nowym", "2026-01-10", start(early("2025-12-20", OVERPAYMENT), early("2025-12-28", PAYOFF)))
        assertEquals("2026-01-05", start(early("2025-12-20", OVERPAYMENT), early("2025-12-28", PAYOFF), early("2026-01-05", OVERPAYMENT)))
        assertEquals("dawna nadpłata", "2026-01-10", start(early("2025-11-20", OVERPAYMENT)))
    }

    @Test
    fun `zmiana nadpłaty w historii mówi, które raty podzielić od nowa`() {
        val back = loan.overpay(1000000, LocalDate.of(2026, 6, 20), history, today)
        val entry = back.entry.copy(id = 60)
        val divided = back.loan.divideAgain(null, entry, history + entry)!!.second.associateBy { it.id }
        val with = history.map { divided[it.id] ?: it }
        assertEquals(6, divided.size)
        assertEquals("sam przebieg niczego nie zmienia", null, loan.divideAgain(entry, entry.copy(odometerKm = 5), with + entry.copy(odometerKm = 5)))
        assertEquals("zwykły wpis też nie", null, loan.divideAgain(history[3], null, history - history[3]))
        val undone = loan.divideAgain(entry, null, with)!!.second.associateBy { it.id }
        assertEquals("po usunięciu wraca dawny podział", history, with.map { undone[it.id] ?: it })
        assertEquals("wpłata na poprzedni kredyt", null, loan.divideAgain(entry.copy(date = LocalDate.of(2025, 3, 1)), null, history))
    }
}
