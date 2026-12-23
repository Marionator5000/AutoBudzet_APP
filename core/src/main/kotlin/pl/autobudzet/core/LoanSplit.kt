package pl.autobudzet.core

import java.time.LocalDate
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Kredyt, z którego są raty; bez niego raty nie mają podziału. [amountGr] to dług w dniu [from], przed pierwszą ratą.
 * [rateNano] to miesięczne oprocentowanie w miliardowych częściach. Nie zmienia go nadpłata, tylko poprawienie rat.
 */
data class Credit(val amountGr: Long, val from: LocalDate, val rateNano: Long) {
    /** W setnych procenta na rok. */
    val yearlyBasisPoints: Int get() = (rateNano * 12 / 100_000.0).roundToLong().toInt()
}

data class Split(val creditGr: Long, val interestGr: Long)

/** Ile już spłacono i ile zostało. */
data class Repaid(val creditGr: Long, val interestGr: Long, val leftGr: Long)

private const val NANO = 1_000_000_000L

/** Wyrównanie groszy w ostatniej racie. */
private const val ROUNDING_GR = 100L

/** Oprocentowanie, przy którym [count] rat po [amountGr] spłaca [creditGr]; null, gdy rat jest na to za mało. */
fun rateNano(creditGr: Long, amountGr: Long, count: Int): Long? {
    if (creditGr <= 0 || count <= 0 || amountGr * count < creditGr) return null
    if (amountGr * count == creditGr) return 0
    var low = 0.0
    var high = 1.0
    repeat(60) {
        val rate = (low + high) / 2
        // Dzisiejsza wartość rat: im wyższe oprocentowanie, tym mniejszy kredyt spłacają
        val worth = amountGr * (1 - (1 + rate).pow(-count)) / rate
        if (worth > creditGr) low = rate else high = rate
    }
    return (high * NANO).roundToLong()
}

/**
 * Podział raty przy długu [leftGr]. Gdy do spłaty zostało mniej niż zwykła rata, na przykład po nadpłacie, rata jest odpowiednio mniejsza,
 * a po spłacie całości zerowa.
 */
fun Loan.split(leftGr: Long, number: Int?): Split? {
    val rate = credit?.rateNano ?: return null
    if (leftGr <= 0) return Split(0, 0)
    val interest = ((leftGr * rate + NANO / 2) / NANO).coerceAtMost(amountGr)
    val last = number == count && amountGr - (leftGr + interest) in -ROUNDING_GR..ROUNDING_GR && leftGr <= amountGr
    return when {
        last -> Split(leftGr, amountGr - leftGr)
        amountGr - interest >= leftGr -> Split(leftGr, interest)
        else -> Split(amountGr - interest, interest)
    }
}

/** [divided] to raty bez podziału, już podzielone; null zamiast tych, których po spłacie całości nie powinno być. */
private class Repayment(val leftGr: Long, val paidGr: Long, val divided: Map<Expense, Expense?>)

private val BY_NUMBER = Regex("""(\d+) z \d+""")

/** Przechodzi przez raty i nadpłaty od najstarszej. Rata to wpis z numerem albo z kwotą raty; każda inna wpłata to nadpłata. */
private fun Loan.repay(entries: List<Entry>): Repayment {
    var left = credit!!.amountGr
    var paid = 0L
    val divided = mutableMapOf<Expense, Expense?>()
    entries.filterIsInstance<Expense>().filter { it.date >= credit.from }.sortedWith(entryOrder).forEach { entry ->
        val items = entry.items.filter { it.isInstallment }
        if (items.isEmpty()) return@forEach
        val amount = items.sumOf { it.amountGr }
        paid += amount
        val undivided = items.singleOrNull()?.takeIf { it.categoryId == BuiltInCategories.INSTALLMENT }
        val number = undivided?.description?.let { BY_NUMBER.matchEntire(it)?.groupValues?.get(1)?.toInt() }
        if (undivided != null && (number != null || amount == amountGr)) {
            // Kwota raty mogła się od tamtej pory zmienić
            val split = copy(amountGr = amount).split(left, number)!!
            left -= split.creditGr
            divided[entry] = if (split.creditGr == 0L) null else entry.copy(
                items = entry.items.flatMap { if (it !== undivided) listOf(it) else listOfNotNull(it.copy(amountGr = split.creditGr), interest(split.interestGr)) },
            )
        } else {
            left = (left - items.filter { it.categoryId == BuiltInCategories.INSTALLMENT }.sumOf { it.amountGr }).coerceAtLeast(0)
        }
    }
    return Repayment(left, paid, divided)
}

private fun interest(gr: Long) = if (gr > 0) ExpenseItem(BuiltInCategories.INTEREST, gr) else null

/** Część raty: kredyt albo odsetki. */
val ExpenseItem.isInstallment: Boolean get() = categoryId == BuiltInCategories.INSTALLMENT || categoryId == BuiltInCategories.INTEREST

/** Null, gdy nie podano kwoty kredytu. */
fun Loan.repaid(entries: List<Entry>): Repaid? = credit?.let { credit ->
    val now = repay(entries)
    val creditPaid = credit.amountGr - now.leftGr
    Repaid(creditPaid, (now.paidGr - creditPaid).coerceAtLeast(0), now.leftGr)
}

/** Raty, które nie mają jeszcze podziału, po podzieleniu. Kwoty, daty i reszta wpisu się nie zmieniają. */
fun Loan.divide(entries: List<Entry>): List<Expense> =
    if (credit == null) emptyList() else repay(entries).divided.mapNotNull { (before, after) -> after?.takeIf { it != before && it.amountGr == before.amountGr } }

/** Dzieli raty, które dopiero mają dojść; po spłacie całego kredytu nie dochodzi już żadna. */
internal fun Loan.divideNew(new: List<Expense>, entries: List<Entry>): List<Expense> {
    if (credit == null || new.isEmpty()) return new
    val divided = repay(entries + new).divided
    return new.mapNotNull { if (it in divided) divided[it] else it }
}

/** Ten sam kredyt po zmianie kwoty albo liczby rat: oprocentowanie wynika z tego, co zostało. Null, gdy raty go nie spłacą. */
fun Loan.withNewRate(entries: List<Entry>): Loan? {
    val now = credit ?: return this
    val left = repaid(entries)!!.leftGr
    if (left == 0L || added == count) return this
    return rateNano(left, amountGr, count - added)?.let { copy(credit = now.copy(rateNano = it)) }
}

/** Dzień, od którego liczą się wpłaty: pierwsza rata z historii albo z planu. */
fun Loan.creditStart(entries: List<Entry>): LocalDate = entries.filterIsInstance<Expense>()
    .filter { entry -> entry.items.any { it.installment() != null } }.minOfOrNull { it.date }?.let { minOf(it, dateOf(1)) } ?: dateOf(1)
