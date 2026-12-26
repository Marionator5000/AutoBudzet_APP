package pl.autobudzet.core

import java.time.LocalDate

/**
 * Ile kredytu zostało według banku po racie [number]. [paidGr] to wszystkie wpłaty z historii do tej raty włącznie: gdy ktoś coś między nimi doda
 * albo usunie, kwota z banku przestaje do nich pasować i nie obowiązuje, dopóki wpłaty nie będą znowu takie same.
 */
data class BankBalance(val number: Int, val leftGr: Long, val paidGr: Long)

/** Wpłaty od początku kredytu do raty [number] włącznie; puste, gdy tej raty nie ma w historii. */
private fun Loan.paidUntil(number: Int, expenses: List<Expense>, matched: Map<Int, Expense>): List<Expense> {
    val end = matched[number] ?: return emptyList()
    return expenses.filter { entry -> entry.date >= credit!!.from && entry.items.any { it.isInstallment } && entryOrder.compare(entry, end) <= 0 }.sortedWith(entryOrder)
}

/** Kwoty z banku, które pasują do historii, od najstarszej. */
internal fun Loan.activeBalances(entries: List<Entry>): List<BankBalance> {
    val known = credit?.bank.orEmpty()
    if (known.isEmpty()) return emptyList()
    val expenses = entries.filterIsInstance<Expense>()
    val matched = matching(expenses, 1..added, creating = false)
    return known.sortedBy { it.number }.filter { balance ->
        paidUntil(balance.number, expenses, matched).let { paid -> paid.isNotEmpty() && paid.none { it.isPayOff } && paid.sumOf { it.installmentGr } == balance.paidGr }
    }
}

/**
 * Wpłaty jednego odcinka, na początku którego zostało [from], z odsetkami dopasowanymi tak, żeby na końcu zostało [to]. Raty mają numery, a nadpłaty nie.
 * Kwot nie rusza: różnica rozkłada się na odsetki tym mocniej, im są większe. Odsetki w racie [typed] właśnie wpisano ręcznie, więc zostają,
 * a wyrównują je późniejsze raty, a gdy się nie da, wcześniejsze. Null, gdy tyle zostać nie mogło.
 */
internal fun levelled(payments: List<Pair<Int?, Expense>>, from: Long, to: Long, typed: Long?): List<Expense>? {
    val rows = payments.filter { it.first != null }.map { it.second }
    val interest = payments.sumOf { it.second.installmentGr } - (from - to) - payments.filter { it.first == null }.sumOf { it.second.interestGr }
    val at = rows.indexOfFirst { it.id == typed }
    val free = if (at < 0) listOf(rows) else listOf(rows.drop(at + 1), rows.take(at))
    if (rows.sumOf { it.interestGr } == interest) return payments.map { it.second }
    val changed = free.firstNotNullOfOrNull { some ->
        val others = rows.filter { row -> some.none { it.id == row.id } }.sumOf { it.interestGr }
        spread(interest - others, some)?.let { parts -> some.map { it.id }.zip(parts).toMap() }
    } ?: return null
    return payments.map { (_, entry) -> changed[entry.id]?.let { entry.divided(entry.installmentGr - it, it) } ?: entry }
}

private val Expense.interestGr: Long get() = items.filter { it.categoryId == BuiltInCategories.INTEREST }.sumOf { it.amountGr }

/** Odsetki [gr] rozłożone na [rows] w takim stosunku jak dotąd; null, gdy się w tych ratach nie mieszczą. Suma zgadza się co do grosza. */
private fun spread(gr: Long, rows: List<Expense>): List<Long>? {
    if (rows.isEmpty() || gr < 0 || gr > rows.sumOf { it.installmentGr }) return null
    if (rows.sumOf { it.interestGr } == gr) return rows.map { it.interestGr }
    fun by(weights: List<Long>): List<Long>? {
        val all = weights.sum().takeIf { it > 0 } ?: return null
        var weight = 0L
        var given = 0L
        // Każda rata dostaje różnicę między sumami narastającymi, więc zaokrąglenia się nie zbierają
        return weights.map { weight += it; (Math.multiplyExact(gr, weight) / all - given).also { part -> given += part } }.takeIf { parts -> parts.zip(rows).all { (part, row) -> part <= row.installmentGr } }
    }
    return by(rows.map { it.interestGr }) ?: by(rows.map { it.installmentGr })
}

/** Raty po wpisaniu kwoty z banku; [before] i [after] to stan po ostatniej racie z historii. */
data class Confirmed(val loan: Loan, val divided: List<Expense>, val before: Repaid, val after: Repaid)

/**
 * Przyjmuje, że po racie [number] zostało [leftGr]. Raty do niej dostają inne odsetki, a późniejsze liczą się od nowa od tej kwoty.
 * Inne kwoty z banku zostają, o ile da się je pogodzić z tą. Null, gdy przy wpłatach z historii nie mogło tyle zostać.
 */
fun Loan.confirm(number: Int, leftGr: Long, entries: List<Entry>): Confirmed? {
    val credit = credit ?: return null
    val expenses = entries.filterIsInstance<Expense>()
    val matched = matching(expenses, 1..added, creating = false)
    val end = matched[number] ?: return null
    val balance = BankBalance(number, leftGr, paidUntil(number, expenses, matched).sumOf { it.installmentGr })
    val others = activeBalances(entries).filter { it.number != number }
    // Najpierw z wszystkimi, potem bez późniejszych, a na końcu sama nowa: ostatnio wpisana jest najważniejsza
    // Odsetki wpisane ręcznie w późniejszych ratach zostają
    val byHand = due(dateOf(added), entries, divide = Divide.ALL).divided.filter { it.date > end.date }.map { it.id }.toSet()
    for (kept in listOf(others, others.filter { it.number < number }, emptyList()).distinct()) {
        val loan = copy(credit = credit.copy(bank = (kept + balance).sortedBy { it.number }))
        val divided = loan.due(dateOf(added), entries, divide = Divide.ALL, after = end.date, keep = byHand).divided
        val after = entries.replaced(divided)
        if (loan.withoutBroken(after) == loan) return Confirmed(loan, divided, repaid(entries)!!, loan.repaid(after)!!)
    }
    return null
}

/** Kwoty z banku, których mimo dopasowania nie da się pogodzić z wpłatami, przestają obowiązywać. */
internal fun Loan.withoutBroken(entries: List<Entry>): Loan {
    val broken = activeBalances(entries).filter { leftAfter(it.number, entries) != it.leftGr }.toSet()
    return if (broken.isEmpty()) this else copy(credit = credit!!.copy(bank = credit.bank - broken))
}

/**
 * Raty i plan po tym, jak w racie [id] wpisano ręcznie inne odsetki: dopasowują się pozostałe, a gdy tak się nie da, kwota z banku znika,
 * bo ostatnio wpisana jest ważniejsza. Null, gdy nic się nie zmienia.
 */
fun Loan.retyped(id: Long, entries: List<Entry>): Pair<Loan, List<Expense>>? {
    if (activeBalances(entries).isEmpty()) return null
    val changed = due(dateOf(added), entries, typed = id).divided
    val now = withoutBroken(entries.replaced(changed))
    return if (now == this && changed.isEmpty()) null else now to changed
}

/** Ile kredytu zostało po racie [number] według historii; puste, gdy tej raty nie ma. */
fun Loan.leftAfter(number: Int, entries: List<Entry>): Long? {
    val expenses = entries.filterIsInstance<Expense>()
    val paid = paidUntil(number, expenses, matching(expenses, 1..added, creating = false))
    return if (paid.isEmpty()) null else paid.fold(credit!!.amountGr) { left, entry -> entry.leftAfter(left) }
}

/**
 * Wpłata, po której bank mógł podać, ile zostało: rata [number] albo nadpłata po niej ([early]). [leftGr] to tyle, ile zostało według historii,
 * a [sinceGr] nadpłaty od tamtej raty do tego miejsca.
 */
data class PaidPoint(val entryId: Long, val number: Int, val early: Boolean, val date: LocalDate, val leftGr: Long, val sinceGr: Long)

/** Raty i nadpłaty od najstarszej, do spłaty całości. */
fun Loan.paidPoints(entries: List<Entry>): List<PaidPoint> {
    val credit = credit ?: return emptyList()
    val expenses = entries.filterIsInstance<Expense>()
    val numbers = matching(expenses, 1..added, creating = false).entries.associate { (number, entry) -> entry.id to number }
    var left = credit.amountGr
    var last = 0 to left
    return expenses.filter { entry -> entry.date >= credit.from && entry.items.any { it.isInstallment } }.sortedWith(entryOrder).takeWhile { !it.isPayOff }.mapNotNull { entry ->
        left = entry.leftAfter(left)
        val number = numbers[entry.id]
        if (number != null) last = number to left
        if (last.first == 0) null else PaidPoint(entry.id, last.first, number == null, entry.date, left, last.second - left)
    }
}

/** Te same kwoty z banku po poprawieniu kwoty raty [number]: wpłat jest teraz o [byGr] więcej, ale bank mówił o tym samym długu. */
internal fun Loan.withPaid(number: Int, byGr: Long): Loan =
    credit?.takeIf { it.bank.isNotEmpty() && byGr != 0L }?.let { c -> copy(credit = c.copy(bank = c.bank.map { if (it.number >= number) it.copy(paidGr = it.paidGr + byGr) else it })) } ?: this
