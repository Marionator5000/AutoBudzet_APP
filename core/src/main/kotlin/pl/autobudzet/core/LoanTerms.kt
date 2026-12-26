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

    /** Co widać po racie: ile razy z rzędu była taka sama kwota i jaka przyszła potem; puste [then], gdy obowiązuje do dziś. */
    private class Ahead(val run: Int, val then: Long?)

    private val ahead: List<Ahead> = run {
        // Nadpłata, która obniżyła ratę, też mówi, jaka była przed nią
        val seen = payments.mapNotNull { entry -> if (isPlanned(entry)) entry.installmentGr to true else entry.loweredFromGr?.let { it to false } }
        val all = seen.map { it.first } + loan.amountGr
        seen.indices.filter { seen[it].second }.map { at ->
            val next = (at + 1..all.lastIndex).firstOrNull { all[it] != all[at] }
            Ahead((next ?: all.size) - at, next?.let(all::get))
        }
    }
    private var count = planned.firstNotNullOfOrNull { it.label }?.second ?: loan.count

    /** Numer ostatniej raty, jaka naprawdę będzie. */
    private var last = if (fixed != null) loan.count else count
    private var index = 0
    private var number = 0

    /** Kwota raty, która teraz obowiązuje. */
    var planGr: Long = loan.amountGr
        private set

    /** Niższa rata zapowiedziana przez nadpłatę. Zaczyna obowiązywać, gdy pojawi się pierwsza taka, bo nadpłatę można wpisać po czasie. */
    private var loweredGr: Long? = null
    private var paidSince = false

    /** Nadpłata skróciła kredyt, więc rat jest mniej, niż mówi [count]. */
    private var shortened = false
    private var confirmed = false
    private val expectedGr: Long get() = loweredGr ?: planGr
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
        planned(count)
        val seen = ahead.getOrElse(index++) { Ahead(1, null) }
        if (fixed == null && amountGr != planGr) {
            if (amountGr == loweredGr) lower(leftGr, last - number + 1) else if (isLasting(amountGr, seen)) change(leftGr, amountGr, last - number + 1)
        }
        paidSince = true
        this.number = number
        return ((leftGr * rateNano + NANO / 2) / NANO).coerceIn(0, amountGr)
    }

    /**
     * Bank zmienił ratę na stałe, gdy taka sama jest też następna. Jeśli jednak potem wraca dokładnie poprzednia, to tylko wyjątek:
     * po zmianie stopy rata nigdy nie jest co do grosza taka jak dawniej. Gdy każda jest inna, rozstrzyga wielkość zmiany.
     */
    private fun isLasting(amountGr: Long, ahead: Ahead): Boolean = when {
        ahead.then == null -> true
        ahead.then == planGr || ahead.then == loweredGr -> false
        else -> ahead.run > 1 || isStep(amountGr, expectedGr)
    }

    /** Kredyt i odsetki w racie dodawanej przez aplikację. Gdy zostało mniej niż zwykła rata, jest odpowiednio mniejsza. */
    fun next(leftGr: Long, number: Int): Pair<Long, Long> {
        val amount = loan.amountGr
        val interest = interestGr(leftGr, number, amount, loan.count)
        return when {
            isClosing(leftGr, number, amount, interest) -> leftGr to amount - leftGr
            amount - interest >= leftGr -> leftGr to interest
            // Co bank policzył inaczej niż aplikacja, trafia do ostatniej raty
            confirmed && number == last && leftGr + interest <= amount * 3 / 2 -> leftGr to interest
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
    fun paidOnce(leftGr: Long, amountGr: Long) { if (amountGr > expectedGr && amountGr != planGr) shorten(leftGr) }

    /** Wpłata [entry] poza ratami, po której zostało [leftGr]. Gdy bank obniżył po niej ratę, rat jest tyle samo. */
    fun overpaid(leftGr: Long, entry: Expense) {
        if (fixed != null) return
        if (!entry.isLowered) return shorten(leftGr)
        loweredGr = entry.loweredGr ?: if (leftGr > 0 && last > number) installmentGr(leftGr, rateNano, last - number) else null
        paidSince = false
    }

    /** Od teraz obowiązuje niższa rata. Oprocentowanie dopasowuje się do kwoty z banku, chyba że po nadpłacie były jeszcze raty po staremu. */
    private fun lower(leftGr: Long, left: Int) {
        val amount = loweredGr!!
        loweredGr = null
        if (!paidSince || !isEnough(leftGr, amount, left)) return change(leftGr, amount, left)
        planGr = amount
        shorten(leftGr)
    }

    /** Bank potwierdził, że zostało [leftGr]. Oprocentowanie zostaje, a różnicę wyrówna ostatnia rata; po nadpłacie, która skróciła kredyt, zmienia się też liczba rat. */
    fun confirmed(leftGr: Long) {
        confirmed = true
        if (fixed != null || leftGr <= 0 || !shortened) return
        last = count
        shorten(leftGr)
    }

    /** Czy [count] takich rat spłaci dług przy obecnym oprocentowaniu. */
    private fun isEnough(leftGr: Long, amountGr: Long, count: Int): Boolean {
        var left = leftGr
        repeat(count) { if (left > 0) left -= amountGr - (left * rateNano + NANO / 2) / NANO }
        return left <= 0
    }

    private fun shorten(leftGr: Long) {
        if (fixed != null) return
        var left = leftGr
        var needed = 0
        while (left > 0 && needed < last - number) {
            needed++
            left -= expectedGr - (left * rateNano + NANO / 2) / NANO
        }
        last = number + needed
        shortened = true
    }

    /** Kwota i liczba rat na przyszłość, jeśli są inne niż dotąd. */
    fun agree(leftGr: Long) {
        planned(loan.count)
        if (fixed == null && loan.amountGr != planGr) if (loan.amountGr == loweredGr) lower(leftGr, last - loan.added) else change(leftGr, loan.amountGr, last - loan.added)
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
        loweredGr = null
        shortened = false
    }
}

/** Tyle mogła zmienić ratę jedna zmiana stopy. */
fun isStep(gr: Long, from: Long): Boolean = gr in from * 85 / 100..from * 115 / 100

/** Raty tego samego kredytu, choć po zmianie stopy: różnią się najwyżej o jedną czwartą. */
internal fun isAlike(gr: Long, other: Long): Boolean = gr in other * 3 / 4..other * 5 / 4

/** Warunki po tym, co jest w historii, gotowe do liczenia następnych rat. */
internal fun Loan.termsAfter(entries: List<Entry>): Terms {
    val credit = credit!!
    val payments = entries.filterIsInstance<Expense>().filter { it.date >= credit.from }.sortedWith(entryOrder)
    val numbers = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).entries.associate { (number, entry) -> entry to number }
    val terms = Terms(this, payments) { it in numbers }
    val left = replay(terms, payments.map { numbers[it] to it }, activeBalances(entries).map { it.number }.toSet())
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

/** Przeprowadza [terms] przez [payments], podzielone już wpłaty z numerami rat, i mówi, ile po nich zostało. [bank] to raty, po których kwotę podał bank. */
internal fun Loan.replay(terms: Terms, payments: List<Pair<Int?, Expense>>, bank: Set<Int>): Long {
    var left = credit!!.amountGr
    payments.forEach { (number, entry) ->
        val after = entry.leftAfter(left)
        if (number != null) {
            terms.interestGr(left, number, entry.installmentGr, entry.label?.second)
            terms.paidOnce(after, entry.installmentGr)
            if (number in bank) terms.confirmed(after)
        } else if (after != left) {
            terms.overpaid(after, entry)
        }
        left = after
    }
    return left
}
