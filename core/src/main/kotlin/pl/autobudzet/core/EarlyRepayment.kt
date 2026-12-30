package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToLong

/** Opisy, po których widać, że wpłata nie jest zwykłą ratą. */
const val OVERPAYMENT = "nadpłata"
const val PAYOFF = "spłata całości"

/** Nadpłata, po której bank obniżył ratę, zamiast skrócić kredyt. Dalej w opisie jest rata sprzed niej i po niej, żeby dało się ją cofnąć. */
const val LOWERED = "nadpłata, niższa rata"
private val LOWERING = Regex("$LOWERED(?: z (\\S+) na (\\S+))?", RegexOption.IGNORE_CASE)

/** Opis mógł zostać wpisany ręcznie, a klawiatura zaczyna od wielkiej litery. */
private fun Expense.says(what: String) = items.any { it.categoryId == BuiltInCategories.INSTALLMENT && it.description?.trim().equals(what, ignoreCase = true) }

val Expense.isPayOff: Boolean get() = says(PAYOFF)

/** Nadpłata albo spłata całości. */
val Expense.isEarly: Boolean get() = isPayOff || says(OVERPAYMENT) || isLowered
val Expense.isLowered: Boolean get() = lowering != null

private val Expense.lowering: MatchResult? get() = items.firstNotNullOfOrNull { item -> item.description?.trim()?.takeIf { item.categoryId == BuiltInCategories.INSTALLMENT }?.let(LOWERING::matchEntire) }

/** Rata przed nadpłatą i po niej. */
private val Expense.lowered: Pair<Long, Long>?
    get() = lowering?.destructured?.let { (before, after) -> (Numbers.parse(before, 2) ?: return null) to (Numbers.parse(after, 2) ?: return null) }

/** Rata po nadpłacie, która ją obniżyła, i sprzed niej. */
internal val Expense.loweredGr: Long? get() = lowered?.second
internal val Expense.loweredFromGr: Long? get() = lowered?.first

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
    val loan: Loan, val entry: Expense, val changed: Int, val leftGr: Long, val forecast: Forecast, val interestGr: Long, val rateNano: Long, val numbered: List<Expense> = emptyList(),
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
    return EarlyRepayment(loan, entry, due.divided.size, repaid.leftGr, forecast, repaid.interestGr + forecast.interestGr, now.termsAfter(after).rateNano)
}

/** Nadpłata w całości spłaca kredyt. Rata zostaje, więc kredyt kończy się wcześniej, chyba że podano [newAmountGr]: wtedy zostaje tyle rat, ile było do końca. */
fun Loan.overpay(gr: Long, date: LocalDate, entries: List<Entry>, today: LocalDate, newAmountGr: Long? = null): EarlyRepayment {
    val entry = Expense(0, carId, date, null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, gr, if (newAmountGr == null) OVERPAYMENT else "$LOWERED z ${plain(amountGr)} na ${plain(newAmountGr)}")))
    if (newAmountGr == null) return after(entry, entries, today)
    val numbered = numbered(entries)
    val replaced = numbered.associateBy { it.id }
    // Przy oprocentowaniu wpisanym ręcznie wcześniejszą nadpłatę, która skróciła kredyt, widać tylko po liczbie rat
    val lowered = copy(amountGr = newAmountGr, count = if (credit!!.rateNano == null) count else added + forecast(entries)!!.installments)
    return lowered.after(entry, entries.map { replaced[it.id] ?: it }, today).copy(numbered = numbered)
}

private fun plain(gr: Long) = "${gr / 100},${(gr % 100).toString().padStart(2, '0')}"

/** Raty wpisane ręcznie, bez opisu, z dopisanym numerem: po zmianie kwoty nie dałoby się ich inaczej poznać. */
fun Loan.numbered(entries: List<Entry>): List<Expense> =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).mapNotNull { (number, entry) ->
        entry.numbered(number, count)
    }

/** Null, gdy rata ma już numer albo własny opis. */
fun Expense.numbered(number: Int, count: Int): Expense? =
    if (items.singleOrNull { it.categoryId == BuiltInCategories.INSTALLMENT }?.description.isNullOrBlank()) copy(items = items.map { if (it.categoryId == BuiltInCategories.INSTALLMENT) it.copy(description = "$number z $count") else it })
    else null

/** Rata, przy której po nadpłacie zostanie tyle samo rat, ile było do końca. Null, gdy żadna nie została. */
fun Loan.lowerAmountGr(entries: List<Entry>, after: EarlyRepayment): Long? =
    forecast(entries)!!.installments.takeIf { it > 0 && after.leftGr > 0 }?.let { installmentGr(after.leftGr, after.rateNano, it).coerceAtLeast(1) }

/** Odsetki od ostatniej raty do dnia [date], licząc dni; bank może policzyć trochę inaczej. */
fun Loan.accruedGr(entries: List<Entry>, date: LocalDate): Long {
    val last = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).values.filter { it.date <= date }.maxOfOrNull { it.date }
    val days = ChronoUnit.DAYS.between(last ?: dateOf(1).minusMonths(1), date).coerceIn(0, 31)
    return (repaid(entries)!!.leftGr * (termsAfter(entries).rateNano / 1e9) * 12 * days / 365).roundToLong()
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

/** Numer raty tego planu; null, gdy wpis jest czymś innym. */
fun Loan.numberOf(entry: Expense, entries: List<Entry>): Int? =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).entries.find { it.value.id == entry.id }?.key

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
    val now = loan.lowered(old, new, entries)
    return now to now.due(until, entries, divide = Divide.ALL, after = start).divided
}

/** Kredyt spłacany od wcześniejszego dnia, gdy przesunięto na niego pierwszą ratę; inaczej ta rata by się nie liczyła. */
fun Loan.startingEarlier(entries: List<Entry>): Loan {
    val credit = credit ?: return this
    val from = creditStart(entries, dateOf(added), creating = false)
    return if (from < credit.from) copy(credit = credit.copy(from = from)) else this
}

/** Usunięcie nadpłaty, która obniżyła ratę, przywraca poprzednią, a cofnięcie usunięcia niższą. Gdy była już jakaś niższa rata, nic się nie zmienia. */
private fun Loan.lowered(old: Expense?, new: Expense?, entries: List<Entry>): Loan {
    val changed = (if (old?.isLowered == true && new?.isLowered != true) old else if (new?.isLowered == true && old?.isLowered != true) new else null) ?: return this
    val (before, after) = changed.lowered ?: return this
    if (matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).values.any { it.date > changed.date && it.installmentGr == after }) return this
    val (from, to) = if (changed === old) after to before else before to after
    return if (amountGr == from) copy(amountGr = to) else this
}

internal fun List<Entry>.replaced(by: List<Expense>): List<Entry> = by.associateBy { it.id }.let { changed -> map { changed[it.id] ?: it } }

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
    val terms = termsAfter(entries)
    val future = mutableListOf<ScheduleRow>()
    for (number in added + 1..count) {
        if (left == 0L) break
        val (principal, interest) = terms.next(left, number)
        left -= principal
        future += ScheduleRow(number, "$number. rata", dateOf(number), principal, interest, left, paid = false)
    }
    return paid + future
}

/**
 * Rata [entry] ze zmienioną kwotą i [others], czyli inne wpisy, które zmieniają się razem z nią. [following] to liczba późniejszych rat z historii,
 * które miały tę samą kwotę co ona.
 */
data class InstallmentChange(val loan: Loan, val entry: Expense, val others: List<Expense>, val following: Int, /** Czy to ostatnia z dodanych rat. */ val isLast: Boolean)

/**
 * Zmiana kwoty raty. [lasting] znaczy, że bank zmienił ratę na stałe, więc następne są takie same; inaczej inna jest tylko ta jedna.
 * Z [typedInterest] podział tej raty zostaje taki, jaki wpisano. Null, gdy to nie rata tego planu albo kwota jest ta sama.
 */
fun Loan.changeInstallment(changed: Expense, lasting: Boolean, typedInterest: Boolean, entries: List<Entry>): InstallmentChange? {
    val planned = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).toSortedMap()
    val (number, old) = planned.entries.find { it.value.id == changed.id }?.toPair() ?: return null
    val (before, amount) = old.installmentGr to changed.installmentGr
    if (before == amount) return null
    val later = planned.tailMap(number + 1).values.toList()
    val following = later.takeWhile { it.installmentGr == before }
    // Gdy bank zmieniał ratę jeszcze później, przyszłe raty już mają swoją kwotę
    val future = following.size == later.size && (later.isEmpty() || amountGr == before)
    // Nowe warunki wynikają z tego, co było przed tą ratą
    val earlier = entries.filter { it.date < old.date }
    val loan = if (lasting && future) copy(added = number - 1).agreed(amount, count, earlier).copy(added = added) else this
    // Oprocentowanie ze starszej wersji jest jedno na cały kredyt, a dawne raty mogły mieć inne, więc ich podział zostaje, a w tej racie odsetki są jak dotąd
    val keep = credit?.rateNano != null && loan.credit == credit
    val edited = if (keep && !typedInterest) changed.copy(items = old.withInstallment(amount).items) else changed
    val moved = listOf(edited) + if (lasting) following.map { it.withInstallment(amount) } else emptyList()
    val numbered = numbered(entries.replaced(moved.map { it.withInstallment(before) })).map { entry -> moved.find { it.id == entry.id }?.let { entry.withInstallment(amount) } ?: entry }
    val replaced = entries.replaced(moved).replaced(numbered)
    // Od późniejszych rat zależy, czy wcześniejsza zmiana była na stałe, więc liczą się od nowa także wcześniejsze. Zostają te z odsetkami wpisanymi ręcznie,
    // a przy oprocentowaniu ze starszej wersji wszystkie
    val byHand = if (credit?.rateNano != null) planned.values.map { it.id } else due(dateOf(added), entries, divide = Divide.ALL).divided.map { it.id }
    val untouched = byHand.toSet().intersect(planned.headMap(number).values.map { it.id }.toSet()) + if (typedInterest) setOf(changed.id) else emptySet()
    val corrected = if (lasting) (listOf(old) + following).fold(loan) { l, entry -> l.withPaid(planned.entries.first { it.value.id == entry.id }.key, amount - before) } else loan.withPaid(number, amount - before)
    // Przy oprocentowaniu ze starszej wersji podział zostaje, chyba że trzeba go dopasować do kwoty z banku
    fun divided(plan: Loan) = plan.due(dateOf(added), replaced, divide = if (keep) Divide.NONE else Divide.ALL, keep = untouched, typed = changed.id.takeIf { typedInterest }).divided
    // Po dużej poprawce kwoty z banku nie da się pogodzić z wpłatami
    val now = corrected.withoutBroken(replaced.replaced(divided(corrected)))
    val divided = divided(now)
    val after = replaced.replaced(divided)
    val stored = entries.associateBy { it.id }
    val different = after.filterIsInstance<Expense>().filter { it != stored[it.id] }
    return InstallmentChange(now, different.first { it.id == changed.id }, different.filter { it.id != changed.id }, following.size, later.isEmpty())
}

/** Ta sama rata z inną kwotą: odsetki zostają, a zmienia się spłata kredytu. */
private fun Expense.withInstallment(gr: Long): Expense {
    val interest = items.filter { it.categoryId == BuiltInCategories.INTEREST }.sumOf { it.amountGr }.coerceAtMost(gr)
    return copy(items = items.map {
        when (it.categoryId) {
            BuiltInCategories.INSTALLMENT -> it.copy(amountGr = gr - interest)
            BuiltInCategories.INTEREST -> it.copy(amountGr = interest)
            else -> it
        }
    })
}
