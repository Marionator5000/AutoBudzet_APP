package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToLong

/** Opisy, po których widać, że wpłata nie jest zwykłą ratą. */
const val OVERPAYMENT = "nadpłata"
const val PAYOFF = "spłata całości"

/** Opis mógł zostać wpisany ręcznie, a klawiatura zaczyna od wielkiej litery. */
private fun Expense.says(what: String) = items.any { it.categoryId == BuiltInCategories.INSTALLMENT && it.description?.trim().equals(what, ignoreCase = true) }

val Expense.isPayOff: Boolean get() = says(PAYOFF)

/** Nadpłata albo spłata całości. */
val Expense.isEarly: Boolean get() = isPayOff || says(OVERPAYMENT)

/** Równa rata, która spłaca [leftGr] w [count] częściach. */
fun installmentGr(leftGr: Long, rateNano: Long, count: Int): Long {
    val rate = rateNano / 1e9
    return if (rate == 0.0) (leftGr + count - 1) / count else (leftGr * rate / (1 - (1 + rate).pow(-count))).roundToLong()
}

/**
 * Raty i historia po nadpłacie albo spłacie całości, dokładnie takie, jakie zapisze baza. [entry] to nowy wpis, a [changed] mówi, ile późniejszych rat
 * dostanie inny podział. [interestGr] to wszystkie odsetki: zapłacone i te, które jeszcze będą. [numbered] to raty wpisane ręcznie, które dostają numer,
 * bo po obniżeniu raty nie dałoby się ich poznać po kwocie.
 */
data class EarlyRepayment(
    val loan: Loan, val entry: Expense, val changed: Int, val leftGr: Long, val forecast: Forecast, val interestGr: Long, val numbered: List<Expense> = emptyList(),
) {
    val lastDate: LocalDate? get() = if (forecast.installments > 0) loan.dateOf(loan.added + forecast.installments) else null
}

/** Raty i historia razem z tymi, których dzień już nadszedł, a które aplikacja doda dopiero przy najbliższym sprawdzeniu. */
fun Loan.upToDate(entries: List<Entry>, today: LocalDate): Pair<Loan, List<Entry>> {
    val due = due(today, entries)
    return copy(added = due.added) to entries + due.entries.mapIndexed { i, entry -> entry.copy(id = Long.MAX_VALUE / 2 + i) }
}

/** Odsetki, jeśli nic się nie zmieni; różnica z [EarlyRepayment.interestGr] to oszczędność. */
fun Loan.allInterestGr(entries: List<Entry>): Long = repaid(entries)!!.interestGr + forecast(entries)!!.interestGr

private fun Loan.after(entry: Expense, entries: List<Entry>, today: LocalDate): EarlyRepayment {
    // Wpłata sprzed pierwszej raty też spłaca ten kredyt
    val loan = copy(credit = credit!!.copy(from = minOf(credit.from, entry.date)))
    // W bazie nowy wpis dostanie ostatni numer
    val all = entries + entry.copy(id = Long.MAX_VALUE)
    val due = loan.due(today, all, divide = Divide.ALL, after = entry.date)
    val replaced = due.divided.associateBy { it.id }
    val after = all.map { replaced[it.id] ?: it } + due.entries
    val now = loan.copy(added = due.added)
    val forecast = now.forecast(after)!!
    val repaid = now.repaid(after)!!
    return EarlyRepayment(loan, entry, due.divided.size, repaid.leftGr, forecast, repaid.interestGr + forecast.interestGr)
}

/** Nadpłata w całości spłaca kredyt. Rata zostaje, więc kredyt kończy się wcześniej, chyba że podano [newAmountGr]: wtedy zostaje tyle rat, ile było do końca. */
fun Loan.overpay(gr: Long, date: LocalDate, entries: List<Entry>, today: LocalDate, newAmountGr: Long? = null): EarlyRepayment {
    val entry = Expense(0, carId, date, null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, OVERPAYMENT)))
    if (newAmountGr == null) return after(entry, entries, today)
    val numbered = numbered(entries)
    val replaced = numbered.associateBy { it.id }
    // Wcześniejsza nadpłata mogła już skrócić kredyt
    val lowered = copy(amountGr = newAmountGr, count = added + forecast(entries)!!.installments)
    return lowered.after(entry, entries.map { replaced[it.id] ?: it }, today).copy(numbered = numbered)
}

private fun Loan.numbered(entries: List<Entry>): List<Expense> =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).mapNotNull { (number, entry) ->
        val plain = entry.label == null && entry.items.single { it.categoryId == BuiltInCategories.INSTALLMENT }.description.isNullOrBlank()
        if (!plain) null else entry.copy(items = entry.items.map { if (it.categoryId == BuiltInCategories.INSTALLMENT) it.copy(description = "$number z $count") else it })
    }

/** Rata, przy której po nadpłacie zostanie tyle samo rat, ile było do końca. Null, gdy żadna nie została. */
fun Loan.lowerAmountGr(entries: List<Entry>, after: EarlyRepayment): Long? =
    forecast(entries)!!.installments.takeIf { it > 0 && after.leftGr > 0 }?.let { installmentGr(after.leftGr, credit!!.rateNano, it) }

/** Odsetki od ostatniej raty do dnia [date], licząc dni; bank może policzyć trochę inaczej. */
fun Loan.accruedGr(entries: List<Entry>, date: LocalDate): Long {
    val last = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).values.filter { it.date <= date }.maxOfOrNull { it.date }
    val days = ChronoUnit.DAYS.between(last ?: dateOf(1).minusMonths(1), date).coerceIn(0, 31)
    return (repaid(entries)!!.leftGr * (credit!!.rateNano / 1e9) * 12 * days / 365).roundToLong()
}

/**
 * Spłata całości kwotą [gr] z banku. Co ponad pozostały kredyt, to odsetki. Gdy bank chce trochę mniej, niż wynika z historii,
 * kredyt i tak jest zamknięty.
 */
fun Loan.payOff(gr: Long, date: LocalDate, entries: List<Entry>, today: LocalDate): EarlyRepayment {
    val credit = minOf(gr, repaid(entries)!!.leftGr)
    val items = listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, credit, PAYOFF), ExpenseItem(BuiltInCategories.INTEREST, gr - credit))
    return after(Expense(0, carId, date, null, items), entries, today)
}

/** Raty z historii późniejsze niż [date]. */
fun Loan.installmentsAfter(date: LocalDate, entries: List<Entry>): Int =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).values.count { it.date > date }

/**
 * Raty po tym, jak w historii ktoś dodał, poprawił albo usunął nadpłatę lub spłatę całości ([before] na [after]), i późniejsze wpisy z podziałem
 * policzonym od nowa. [entries] są już po zmianie. Null, gdy nic się nie zmienia.
 */
fun Loan.divideAgain(before: Entry?, after: Entry?, entries: List<Entry>): Pair<Loan, List<Expense>>? {
    val credit = credit ?: return null
    val old = (before as? Expense)?.takeIf { it.isEarly }
    val new = (after as? Expense)?.takeIf { it.isEarly }
    fun Expense.effect() = Triple(date, leftAfter(credit.amountGr), isPayOff)
    if (old?.effect() == new?.effect()) return null
    val until = dateOf(added)
    val loan = copy(credit = credit.copy(from = minOf(credit.from, creditStart(entries, until, creating = false))))
    val start = listOfNotNull(old?.date, new?.date).filter { it >= loan.credit!!.from }.minOrNull() ?: return null
    return loan to loan.due(until, entries, divide = Divide.ALL, after = start).divided
}

/** Wiersz harmonogramu. [number] jest puste przy nadpłacie i spłacie całości; [paid] pochodzi z historii. */
data class ScheduleRow(val number: Int?, val title: String, val date: LocalDate, val creditGr: Long, val interestGr: Long, val leftGr: Long, val paid: Boolean)

/** Zapłacone raty i nadpłaty z historii, a po nich wyliczone przyszłe. */
fun Loan.schedule(entries: List<Entry>): List<ScheduleRow> {
    val credit = credit ?: return emptyList()
    val expenses = entries.filterIsInstance<Expense>()
    val numbers = matching(expenses, 1..added, creating = false).entries.associate { (number, entry) -> entry to number }
    var left = credit.amountGr
    val paid = expenses.filter { entry -> entry.date >= credit.from && entry.items.any { it.isInstallment } }.sortedWith(entryOrder).map { entry ->
        val principal = entry.items.filter { it.categoryId == BuiltInCategories.INSTALLMENT }.sumOf { it.amountGr }
        left = entry.leftAfter(left)
        val number = numbers[entry]
        val title = if (number != null) "$number. rata" else if (entry.isPayOff) "Spłata całości" else "Nadpłata"
        ScheduleRow(number, title, entry.date, principal, entry.installmentGr - principal, left, paid = true)
    }
    val future = mutableListOf<ScheduleRow>()
    for (number in added + 1..count) {
        if (left == 0L) break
        val (principal, interest) = next(left, number)
        left -= principal
        future += ScheduleRow(number, "$number. rata", dateOf(number), principal, interest, left, paid = false)
    }
    return paid + future
}
