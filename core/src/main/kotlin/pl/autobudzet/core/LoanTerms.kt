package pl.autobudzet.core

import kotlin.math.abs

private const val NANO = 1_000_000_000L

/** 40% rocznie. Większe wyszłoby z pomyłki w kwocie, a nie ze zmiany stopy. */
private const val HIGHEST = 33_333_333L

/**
 * Warunki kredytu rata po racie. Gdy zmienia się stopa, bank liczy ratę od nowa na tyle samo rat, więc nowe oprocentowanie wynika z nowej kwoty raty.
 * Kwota inna tylko w jednej racie niczego nie zmienia, a nadpłata, po której rata zostaje, skraca kredyt.
 * [payments] to wszystkie wpłaty od najstarszej, a [isPlanned] wskazuje te, które są ratami, z historii albo do dodania. Przy oprocentowaniu wpisanym kiedyś ręcznie ([Credit.rateNano]) nic się nie zmienia.
 */
internal class Terms(private val loan: Loan, payments: List<Expense>, isPlanned: (Expense) -> Boolean) {
    private val fixed = loan.credit!!.rateNano
    private val planned = payments.filter(isPlanned)
    private val amounts = planned.map { it.installmentGr } + loan.amountGr

    /** Rata, która obowiązywała po każdej z [planned]: mówi to następna albo nadpłata, która ją obniżyła. */
    private val nexts = payments.mapNotNull { entry -> if (isPlanned(entry)) entry.installmentGr to true else entry.loweredFromGr?.let { it to false } }
        .let { all -> all.indices.filter { all[it].second }.map { all.getOrNull(it + 1)?.first ?: loan.amountGr } }
    private var count = planned.firstNotNullOfOrNull { it.label }?.second ?: loan.count

    /** Numer ostatniej raty, jaka naprawdę będzie. */
    private var last = if (fixed != null) loan.count else count
    private var index = 0
    private var number = 0

    /** Kwota raty, która teraz obowiązuje. */
    var planGr: Long = loan.amountGr
        private set
    var rateNano: Long = fixed ?: 0
        private set
    val remaining: Int get() = (last - loan.added).coerceAtLeast(0)

    init {
        // Pierwsza rata bywa inna, na przykład za niepełny miesiąc
        if (fixed == null) amounts.firstOrNull { rateNano(loan.credit!!.amountGr, it, count) != null }?.let {
            planGr = it
            rateNano = rateNano(loan.credit!!.amountGr, it, count)!!
        }
    }

    /** Odsetki w racie [number] z kwotą [amountGr], gdy przed nią zostało [leftGr]; [count] to liczba rat z jej opisu. */
    fun interestGr(leftGr: Long, number: Int, amountGr: Long, count: Int?): Long {
        val next = nexts.getOrElse(index++) { loan.amountGr }
        planned(count)
        if (fixed == null && isLasting(amountGr, next)) change(leftGr, amountGr, last - number + 1)
        this.number = number
        return ((leftGr * rateNano + NANO / 2) / NANO).coerceIn(0, amountGr)
    }

    /** Bank zmienił ratę, gdy następna jest taka sama. Gdy i ona jest inna, na przykład przy stopie zmienianej co miesiąc, rozstrzyga wielkość zmiany. */
    private fun isLasting(amountGr: Long, next: Long): Boolean = when (next) {
        planGr -> false
        amountGr -> amountGr != planGr
        else -> amountGr != planGr && amountGr in planGr * 85 / 100..planGr * 115 / 100
    }

    /** Kredyt i odsetki w racie dodawanej przez aplikację. Gdy zostało mniej niż zwykła rata, jest odpowiednio mniejsza. */
    fun next(leftGr: Long, number: Int): Pair<Long, Long> {
        val amount = loan.amountGr
        val interest = interestGr(leftGr, number, amount, loan.count)
        return when {
            isClosing(leftGr, number, amount, interest) -> leftGr to amount - leftGr
            amount - interest >= leftGr -> leftGr to interest
            else -> amount - interest to interest
        }
    }

    /** To samo dla raty o kwocie podanej przez właściciela, której nie wolno zmienić. */
    fun paid(leftGr: Long, number: Int, amountGr: Long): Pair<Long, Long> {
        val interest = interestGr(leftGr, number, amountGr, loan.count)
        val principal = if (isClosing(leftGr, number, amountGr, interest)) leftGr else minOf(leftGr, amountGr - interest)
        return principal to amountGr - principal
    }

    /** Ostatnia rata wyrównuje grosze z zaokrągleń. */
    private fun isClosing(leftGr: Long, number: Int, amountGr: Long, interestGr: Long): Boolean {
        val rounding = maxOf(100L, loan.count.toLong())
        return number == last && leftGr <= amountGr && amountGr - (leftGr + interestGr) in -rounding..rounding
    }

    /** Rata z historii, po której zostało [leftGr]. Większa niż zwykle działa jak nadpłata. */
    fun paidOnce(leftGr: Long, amountGr: Long) { if (amountGr > planGr) shorten(leftGr) }

    /** Wpłata [entry] poza ratami, po której zostało [leftGr]. Gdy bank obniżył po niej ratę, rat jest tyle samo, a stopa się nie zmienia. */
    fun overpaid(leftGr: Long, entry: Expense) {
        if (fixed != null) return
        if (!entry.isLowered) return shorten(leftGr)
        planGr = entry.loweredGr ?: if (leftGr > 0 && last > number) installmentGr(leftGr, rateNano, last - number) else planGr
    }

    private fun shorten(leftGr: Long) {
        if (fixed != null) return
        var left = leftGr
        var needed = 0
        while (left > 0 && needed < last - number) {
            needed++
            left -= planGr - (left * rateNano + NANO / 2) / NANO
        }
        last = number + needed
    }

    /** Kwota i liczba rat na przyszłość, jeśli są inne niż dotąd. */
    fun agree(leftGr: Long) {
        planned(loan.count)
        if (fixed == null && loan.amountGr != planGr) change(leftGr, loan.amountGr, last - loan.added)
    }

    private fun planned(count: Int?) {
        if (fixed != null || count == null) return
        // Nowa liczba rat może tylko powtarzać to, że nadpłata skróciła kredyt
        last = if (count < this.count) minOf(last, count) else last + count - this.count
        this.count = count
    }

    private fun change(leftGr: Long, amountGr: Long, left: Int) {
        if (left <= 1) return
        rateNano(leftGr, amountGr, left)?.takeIf { it <= HIGHEST }?.let { rateNano = it }
        planGr = amountGr
    }
}

/** Raty tego samego kredytu, choć po zmianie stopy: różnią się najwyżej o jedną czwartą. */
internal fun isAlike(gr: Long, other: Long): Boolean = gr in other * 3 / 4..other * 5 / 4

/** Warunki po tym, co jest w historii, gotowe do liczenia następnych rat. */
internal fun Loan.termsAfter(entries: List<Entry>): Terms {
    val credit = credit!!
    val payments = entries.filterIsInstance<Expense>().filter { it.date >= credit.from }.sortedWith(entryOrder)
    val numbers = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).entries.associate { (number, entry) -> entry to number }
    val terms = Terms(this, payments) { it in numbers }
    var left = credit.amountGr
    payments.forEach { entry ->
        val after = entry.leftAfter(left)
        val number = numbers[entry]
        if (number != null) {
            terms.interestGr(left, number, entry.installmentGr, entry.label?.second)
            terms.paidOnce(after, entry.installmentGr)
        } else if (after != left) {
            terms.overpaid(after, entry)
        }
        left = after
    }
    terms.agree(left)
    return terms
}

/** Obecne oprocentowanie w setnych procenta na rok; null, gdy nie podano kwoty kredytu. */
fun Loan.yearlyBasisPoints(entries: List<Entry>): Int? = credit?.let { yearlyBasisPoints(termsAfter(entries).rateNano) }

/**
 * Czy oprocentowanie wpisane kiedyś ręcznie albo policzone przez starszą wersję wynika też z samych rat. Nie wynika na przykład wtedy,
 * gdy nadpłata ze starszej wersji obniżyła ratę, bo z jej opisu tego nie widać.
 */
fun Loan.followsFromInstallments(entries: List<Entry>): Boolean {
    val credit = credit ?: return true
    val rate = credit.rateNano ?: return true
    val terms = copy(credit = credit.copy(rateNano = null)).termsAfter(entries)
    return abs(terms.rateNano - rate) <= rate / 1000 + 1000 && terms.remaining == forecast(entries)!!.installments
}

/**
 * Plan z nową ratą albo liczbą rat, bo bank je zmienił. Oprocentowanie ze starszej wersji ustępuje temu, które wynika z rat,
 * a gdy z historii wynikałoby inne, liczy się na nowo z tego, co zostało do spłaty.
 */
fun Loan.agreed(amountGr: Long, count: Int, entries: List<Entry>): Loan {
    val changed = copy(amountGr = amountGr, count = count)
    val rate = credit?.rateNano ?: return changed
    if (changed == this) return this
    if (followsFromInstallments(entries)) return changed.copy(credit = credit.copy(rateNano = null))
    val left = forecast(entries)!!.installments
    val remaining = if (count < this.count) minOf(left, count - added) else left + count - this.count
    val next = rateNano(repaid(entries)!!.leftGr, amountGr, remaining)?.takeIf { it <= HIGHEST }
    return changed.copy(credit = credit.copy(rateNano = next ?: rate))
}
