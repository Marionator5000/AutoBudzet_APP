package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Kredyt, z którego są raty; bez niego raty nie mają podziału. [amountGr] to dług w dniu [from], tuż przed pierwszą ratą.
 * [rateNano] to miesięczne oprocentowanie w miliardowych częściach, wpisane ręcznie w starszej wersji. Zwykle jest puste i wynika z kwot rat ([Terms]).
 * [bank] mówi, ile po niektórych ratach zostało według banku.
 */
data class Credit(val amountGr: Long, val from: LocalDate, val rateNano: Long? = null, val bank: List<BankBalance> = emptyList())

/** Miesięczne oprocentowanie jako setne procenta na rok. */
fun yearlyBasisPoints(rateNano: Long): Int = (rateNano * 12 / 100_000.0).roundToLong().toInt()

/** Ile już spłacono i ile zostało. */
data class Repaid(val creditGr: Long, val interestGr: Long, val leftGr: Long)

/** Co będzie dalej przy obecnej racie: ile rat jeszcze, ile w nich odsetek i ile długu zostanie po ostatniej zaplanowanej. */
data class Forecast(val installments: Int, val interestGr: Long, val unpaidGr: Long)

/** Które raty z historii dzielić na kredyt i odsetki. */
enum class Divide { NONE, UNDIVIDED, ALL }

private const val NANO = 1_000_000_000L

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

/** Część raty: kredyt albo odsetki. */
val ExpenseItem.isInstallment: Boolean get() = categoryId == BuiltInCategories.INSTALLMENT || categoryId == BuiltInCategories.INTEREST

/** Rata podzielona na kredyt i odsetki, także zerowe, bez niczego więcej. */
val Expense.isDivided: Boolean get() = items.map { it.categoryId } == listOf(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST)

private fun Expense.sumOf(category: Long) = items.filter { it.categoryId == category }.sumOf { it.amountGr }

/** Kredyt i odsetki razem. */
val Expense.installmentGr: Long get() = items.filter { it.isInstallment }.sumOf { it.amountGr }

// Opis raty można wpisać ręcznie, więc liczba bez końca nie może przekroczyć zakresu
private val LABEL = Regex("""(\d{1,9}) z (\d{1,9})""")

/** Numer raty i liczba rat z opisu „13 z 60”. */
internal val Expense.label: Pair<Int, Int>?
    get() = items.singleOrNull { it.categoryId == BuiltInCategories.INSTALLMENT }?.description?.let { LABEL.matchEntire(it) }?.destructured?.let { (number, count) -> number.toInt() to count.toInt() }

internal fun Expense.withCount(count: Int): Expense =
    label?.let { (number, _) -> copy(items = items.map { if (it.categoryId == BuiltInCategories.INSTALLMENT) it.copy(description = "$number z $count") else it }) } ?: this

private fun Loan.labelled(entries: List<Entry>): List<Expense> =
    matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).toSortedMap().values.filter { it.label != null }

/** Raty z liczbą rat w opisie poprawioną na obecną. Wcześniejsza zmiana przez bank zostaje: poprawia się tylko ta liczba, którą mają ostatnie raty. */
internal fun Loan.recounted(entries: List<Entry>): List<Expense> {
    val labelled = labelled(entries)
    val wrong = labelled.lastOrNull()?.label?.second
    val all = looksMiscounted(entries)
    return labelled.filter { entry -> entry.label!!.second.let { it != count && (all || it == wrong) } }.map { it.withCount(count) }
}

/**
 * Czy raty z historii wyglądają na dodane przy pomylonej liczbie rat. Z tej samej kwoty i tego samego długu liczba rat wynika jednoznacznie,
 * więc gdy wszystkie są takie same jak teraz, żadnej nie brakuje i nie było nadpłat, to raczej nie bank coś zmienił. Pewność ma tylko właściciel.
 */
fun Loan.looksMiscounted(entries: List<Entry>): Boolean {
    val expenses = entries.filterIsInstance<Expense>()
    val paid = matching(expenses, 1..added, creating = false).values
    return paid.size == added && paid.any { it.label?.second.let { own -> own != null && own != count } } && paid.all { it.installmentGr == amountGr } && expenses.none { it.isEarly }
}

/** Czy da się przyjąć, że obecna liczba rat obowiązywała od początku. Po spłacie całości i przy oprocentowaniu wpisanym ręcznie już nie. */
fun Loan.canRecount(entries: List<Entry>): Boolean {
    val labelled = labelled(entries)
    return credit?.rateNano == null && recounted(entries).isNotEmpty() && entries.none { it is Expense && it.isPayOff } &&
        (credit == null || labelled.maxOf { it.installmentGr } * count >= credit.amountGr)
}

/** Ile zostanie po tej wpłacie. Spłata całości zamyka kredyt także wtedy, gdy bank policzył trochę inaczej niż aplikacja. */
internal fun Expense.leftAfter(leftGr: Long): Long = if (isPayOff) 0 else (leftGr - sumOf(BuiltInCategories.INSTALLMENT)).coerceAtLeast(0)

/** Null, gdy nie podano kwoty kredytu. Rata bez podziału liczy się tu w całości jako spłata kredytu, tak samo jak nadpłata. */
fun Loan.repaid(entries: List<Entry>): Repaid? = credit?.let { credit ->
    val since = entries.filterIsInstance<Expense>().filter { it.date >= credit.from }
    val paid = minOf(credit.amountGr, since.sumOf { it.sumOf(BuiltInCategories.INSTALLMENT) })
    Repaid(paid, since.sumOf { it.sumOf(BuiltInCategories.INTEREST) }, if (since.any { it.isPayOff }) 0 else credit.amountGr - paid)
}

fun Loan.forecast(entries: List<Entry>): Forecast? {
    var left = repaid(entries)?.leftGr ?: return null
    val terms = termsAfter(entries)
    var interest = 0L
    var used = 0
    while (left > 0 && used < count - added) {
        used++
        val part = terms.next(left, added + used)
        interest += part.second
        left -= part.first
    }
    return Forecast(used, interest, left)
}

/**
 * Wpisy z historii, które są ratami tego planu, po jednym na numer. Reszta to nadpłaty.
 * Raty dodane przez aplikację poznaje po numerach, także gdy ich terminy przesunięto. Gdy numery nie układają się od pierwszej do ostatniej dodanej,
 * bo raty wpisano ręcznie albo założono od nowa, decyduje dzień raty albo jej miesiąc, i kwota.
 */
internal fun Loan.matching(entries: List<Expense>, numbers: IntRange, creating: Boolean): Map<Int, Expense> {
    val pool = entries.filter { entry -> !entry.isEarly && entry.items.count { it.categoryId == BuiltInCategories.INSTALLMENT } == 1 }.sortedWith(entryOrder)
    if (!creating) series(pool)?.let { series ->
        // Ktoś mógł wpisać ratę po swojemu albo skasować jej numer: stoi wtedy między sąsiednimi i ma kwotę jednej z nich albo podobną
        val all = series.toMutableMap()
        for (n in (1..added).filter { it !in series }) {
            val before = all[n - 1] ?: continue
            val after = series.filterKeys { it > n }.minByOrNull { it.key }?.value ?: continue
            val between = pool.filter { it.label == null && it.date > before.date && it.date < after.date && it !in all.values }
            val same = between.find { it.installmentGr == before.installmentGr || it.installmentGr == after.installmentGr }
            (same ?: between.singleOrNull { YearMonth.from(it.date) == YearMonth.from(dateOf(n)) && isAlike(it.installmentGr, before.installmentGr) })?.let { all[n] = it }
        }
        return all
    }
    val used = mutableSetOf<Expense>()
    val found = mutableMapOf<Int, Expense>()
    fun find(rule: (Int, Expense) -> Boolean) = numbers.filter { it !in found }.forEach { n ->
        pool.find { it !in used && rule(n, it) }?.let { found[n] = it; used += it }
    }
    fun sameMonth(n: Int, entry: Expense) = YearMonth.from(entry.date) == YearMonth.from(dateOf(n))
    find { n, entry -> entry.date == dateOf(n) && (entry.label != null || entry.installmentGr == amountGr) }
    find { n, entry -> sameMonth(n, entry) && (entry.label != null || entry.installmentGr == amountGr) }
    // Ratę wpisaną z inną kwotą odróżnia od nadpłaty to, że jest do niej podobna
    fun similar(entry: Expense) = entry.installmentGr in amountGr / 2..amountGr * 2
    find { n, entry -> entry.date == dateOf(n) && (creating || similar(entry)) }
    // Przy zakładaniu rat za podobną uchodzi tylko taka, jaką mogła zrobić zmiana stopy
    find { n, entry -> sameMonth(n, entry) && (if (creating) isAlike(entry.installmentGr, amountGr) else similar(entry)) && pool.count { sameMonth(n, it) } == 1 }
    return found
}

/** Ostatni szereg rosnących numerów, jeśli zaczyna się od 1 i kończy na ostatniej dodanej racie. Wcześniejsze numery są z innego planu. */
private fun Loan.series(entries: List<Expense>): Map<Int, Expense>? {
    val labelled = entries.mapNotNull { entry -> entry.label?.let { it.first to entry } }
    val start = (labelled.lastIndex downTo 1).firstOrNull { labelled[it - 1].first >= labelled[it].first } ?: 0
    val series = labelled.drop(start)
    return series.toMap().takeIf { series.isNotEmpty() && series.first().first == 1 && series.last().first == added }
}

/** Numery rat, które mogą już być w historii. */
internal fun Loan.planned(today: LocalDate, creating: Boolean) = 1..(if (creating) (1..count).takeWhile { dateOf(it) <= today }.lastOrNull() ?: 0 else added)

/** Raty, które przy zakładaniu planu są już w historii, po numerach. */
fun Loan.present(entries: List<Expense>, today: LocalDate): Map<Int, Expense> = matching(entries, planned(today, creating = true), creating = true)

/**
 * Raty, których dzień minął przed założeniem planu, sprawdzone przez właściciela: [paid] to kwoty do dodania, puste, gdy raty nie było,
 * a [known] to numery wpisów z historii, które już są tymi ratami.
 */
data class Reviewed(val paid: Map<Int, Long?>, val known: Map<Int, Long>)

/**
 * Dzień, od którego wpłaty spłacają ten kredyt: pierwsza rata z planu albo z historii, jeśli wpisano ją wcześniej, albo nadpłata z miesiąca przed nią.
 * To, co było do spłaty całości, należy do poprzedniego kredytu.
 */
fun Loan.creditStart(entries: List<Entry>, today: LocalDate, creating: Boolean): LocalDate {
    val expenses = entries.filterIsInstance<Expense>()
    val first = dateOf(1)
    val closed = expenses.filter { it.isPayOff && it.date <= first }.maxOfOrNull { it.date }
    val overpaid = expenses.filter { it.isEarly && !it.isPayOff && it.date >= first.minusMonths(1) && (closed == null || it.date > closed) }.minOfOrNull { it.date }
    return listOfNotNull(first, matching(expenses, planned(today, creating), creating)[1]?.date, overpaid).min()
}

/** Rata i liczba rat z umowy, sprzed późniejszych zmian: tyle, ile mówią raty w historii. Null, gdy nie mają numerów tego planu. */
fun Loan.contract(entries: List<Entry>): Pair<Long, Int>? {
    val paid = matching(entries.filterIsInstance<Expense>(), 1..added, creating = false).toSortedMap()
    val planned = paid.firstNotNullOfOrNull { (number, entry) -> entry.label?.takeIf { it.first == number }?.second } ?: return null
    // Pojedynczą ratę ktoś mógł poprawić, więc liczy się kwota, która się powtórzyła
    val amount = paid.values.zipWithNext().firstOrNull { (a, b) -> a.installmentGr == b.installmentGr }?.first?.installmentGr ?: amountGr
    return amount to planned
}

/** [new] to raty do dodania, [divided] raty z historii po podziale, [firstSkipped] numer pierwszej raty, której po spłacie całości nie będzie. */
internal class Settled(val new: List<Expense>, val divided: List<Expense>, val firstSkipped: Int?)

/**
 * Przechodzi przez wpłaty od najstarszej i dzieli raty: te do dodania ([new], po numerach) i wskazane z historii, z [after] tylko późniejsze niż ten dzień.
 * Kwot z historii nie zmienia, a rat sprawdzonych przez właściciela ([reviewed]) i wymienionych w [keep] też nie. Na koniec dopasowuje podział do kwot z banku,
 * zostawiając odsetki wpisane właśnie w racie [typed].
 */
internal fun Loan.settle(
    entries: List<Expense>, new: Map<Int, Expense>, divide: Divide, after: LocalDate?, today: LocalDate, creating: Boolean, reviewed: Reviewed?, keep: Set<Long> = emptySet(), typed: Long? = null,
): Settled {
    val credit = credit ?: return Settled(new.values.toList(), emptyList(), null)
    val matched = if (reviewed == null) matching(entries, planned(today, creating), creating) else entries.associateBy { it.id }.let { byId -> reviewed.known.mapNotNull { (number, id) -> byId[id]?.let { number to it } }.toMap() }
    val old = if (divide == Divide.NONE) emptySet() else matched.values
        .filter { (after == null || it.date > after) && it.id !in keep }.filter { divide == Divide.ALL || it.items.none { item -> item.categoryId == BuiltInCategories.INTEREST } }.toSet()
    val numbers = (matched + new).entries.associate { (number, entry) -> entry to number }
    val payments = (entries + new.values).filter { it.date >= credit.from }.sortedWith(entryOrder)
    var terms = Terms(this, payments) { it in numbers }
    val fresh = new.values.toSet()
    val bank = activeBalances(entries).associateBy { it.number }
    var left = credit.amountGr
    val added = mutableListOf<Expense>()
    // Wpłaty z historii z numerami, już po zmianach; [checked] to ich liczba do ostatniej kwoty z banku, a [checkedGr] ta kwota
    val walked = mutableListOf<Pair<Int?, Expense>>()
    var checked = 0
    var checkedGr = left
    var firstSkipped: Int? = null
    payments.forEach { entry ->
        val number = numbers[entry]
        if (number == null) {
            val rest = entry.leftAfter(left)
            if (rest != left) terms.overpaid(rest, entry)
            left = rest
            walked += null to entry
        } else if (entry in fresh) {
            if (left == 0L) {
                firstSkipped = firstSkipped ?: number
            } else {
                val (principal, interest) = if (reviewed != null) terms.paid(left, number, entry.installmentGr) else terms.next(left, number)
                added += entry.divided(principal, interest)
                left -= principal
                terms.paidOnce(left, entry.installmentGr)
            }
        } else {
            val interest = terms.interestGr(left, number, entry.installmentGr, entry.label?.second)
            if (entry in old && left > 0) {
                walked += number to entry.divided(entry.installmentGr - interest, interest)
                left = (left - (entry.installmentGr - interest)).coerceAtLeast(0)
            } else {
                walked += number to entry
                left = entry.leftAfter(left)
            }
            terms.paidOnce(left, entry.installmentGr)
            val balance = bank[number]
            val levelled = balance?.let { levelled(walked.drop(checked), checkedGr, it.leftGr, typed) }
            if (levelled != null) {
                levelled.forEachIndexed { i, now -> walked[checked + i] = walked[checked + i].first to now }
                left = balance.leftGr
                checked = walked.size
                checkedGr = left
                // Oprocentowanie po zmianie raty zależy od tego, ile wtedy zostało, więc liczy się od nowa z poprawionej historii
                terms = Terms(this, payments) { it in numbers }.also { replay(it, walked, bank.keys) }
            }
        }
    }
    val stored = entries.associateBy { it.id }
    val divided = walked.map { it.second }.filter { it != stored[it.id] }
    return Settled(added, divided, firstSkipped)
}

internal fun Expense.divided(creditGr: Long, interestGr: Long): Expense = copy(
    items = items.filter { it.categoryId != BuiltInCategories.INTEREST }.flatMap {
        if (it.categoryId != BuiltInCategories.INSTALLMENT) listOf(it) else listOf(it.copy(amountGr = creditGr), ExpenseItem(BuiltInCategories.INTEREST, interestGr))
    },
)
