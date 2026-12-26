package pl.autobudzet.app.ui.car

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.DueInstallments
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Reviewed
import pl.autobudzet.core.contract
import pl.autobudzet.core.creditStart
import pl.autobudzet.core.due
import pl.autobudzet.core.followsFromInstallments
import pl.autobudzet.core.installmentGr
import pl.autobudzet.core.isEarly
import pl.autobudzet.core.isInstallment
import pl.autobudzet.core.isStep
import pl.autobudzet.core.present
import pl.autobudzet.core.rateNano

enum class PurchaseKind(val label: String) { CASH("Gotówka"), LOAN("Raty"), SKIP("Pomiń") }

/** Wkład własny jest wpisany w złotych ([own]) albo w procentach ([percent]), nigdy tu i tu; drugie się liczy. Puste [credit] to cena minus wkład. */
@Serializable
data class PurchaseForm(
    val kind: PurchaseKind = PurchaseKind.LOAN,
    val price: String = "",
    val date: String? = null,
    val own: String = "",
    val percent: String = "",
    val amount: String = "",
    val count: String = "",
    val first: String? = null,
    val credit: String = "",
    /** Poprawki na liście zapłaconych już rat, w kolejności wpisania. */
    val changes: List<PaidChange> = emptyList(),
    /** Otwarta jest lista zapłaconych rat. */
    val reviewing: Boolean = false,
) {
    /** Dopisuje poprawkę. Następne raty zostają przy tym, co mówiła poprzednia, ale poprawka ostatniej raty ([last]) zmienia też to, co miało być po niej. */
    fun with(change: PaidChange, last: Int) = copy(changes = (if (change.number == last) changes.filter { it.number != last } else changes) + change)
}

/** Inna kwota raty [number], także w następnych ([following]), albo puste [gr], gdy tej raty nie było. */
@Serializable
data class PaidChange(val number: Int, val gr: Long?, val following: Boolean = false)

/** Rata, której dzień już minął. [entryId] ma ta, która już jest w historii, a [gr] jest puste, gdy raty nie było. */
data class PaidRow(val number: Int, val date: LocalDate, val gr: Long?, val entryId: Long? = null) {
    val known: Boolean get() = entryId != null
}

/** Co o zakupie wiadomo już z historii ([entries]) i z rat, więc formularz tego nie zmienia i nie dodaje drugi raz. */
data class KnownPurchase(val today: LocalDate, val entries: List<Entry> = emptyList(), val loan: Loan? = null) {
    /** Wpłaty poza ratami. Własną ktoś mógł wpisać jako cenę auta, więc liczą się razem. */
    val ownGr: Long? = paid(BuiltInCategories.OWN_PAYMENT, BuiltInCategories.CAR_PRICE).takeIf { it > 0 }

    /** Wszystko, co już zapłacono za auto, razem z ratami. */
    val paidGr: Long = (ownGr ?: 0) + paid(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST)

    /** Rata i liczba rat z umowy; puste, gdy historia tego nie mówi i trzeba zapytać. */
    val contract: Pair<Long, Int>? = loan?.contract(entries)

    /** Największa rata z historii. */
    val highestGr: Long = entries.filterIsInstance<Expense>().filter { entry -> !entry.isEarly && entry.items.any { it.isInstallment } }.maxOfOrNull { it.amountGr } ?: 0

    private fun paid(vararg categories: Long) = entries.filterIsInstance<Expense>().flatMap { it.items }.filter { it.categoryId in categories }.sumOf { it.amountGr }
}

/** To, co wynika z wypełnionego formularza. Numer auta w [payments] i [loan] jest pusty. */
data class PurchaseResult(val bought: Bought?, val payments: List<Expense>, val loan: Loan?, val divide: Divide = Divide.NONE, val reviewed: Reviewed? = null)

/** Formularz razem z tym, co już wiadomo; wszystkie kwoty, które z tego wynikają. */
class PurchaseMath(private val form: PurchaseForm, private val known: KnownPurchase) {
    private val price = Numbers.parse(form.price, 2)
    private val percent = Numbers.parse(form.percent, 2)
    private val own: Long? = known.ownGr ?: when {
        form.own.isNotBlank() -> Numbers.parse(form.own, 2)
        form.percent.isNotBlank() -> if (price == null || percent == null || percent > 10_000) null else (price * percent + 5_000) / 10_000
        else -> 0
    }
    private val credit: Long? = if (form.credit.isNotBlank()) Numbers.parse(form.credit, 2) else if (price == null || own == null) null else price - own
    // Oprocentowanie wynika z umowy, więc przy ratach, które już trwają, liczą się pierwsza kwota i liczba, a nie obecne
    private val count = known.contract?.second ?: form.count.trim().toIntOrNull()
    private val amount = known.contract?.first ?: Numbers.parse(form.amount, 2)

    /** Oprocentowanie, które nie wynika z umowy, bo ktoś je kiedyś wpisał; zostaje także po poprawieniu kwoty kredytu. */
    private val ownRate: Long? = if (amount == null || count == null) null else known.loan?.credit?.takeIf { it.rateNano != null && it.rateNano != rateNano(it.amountGr, amount, count) }?.rateNano

    /** Po obniżce rata z historii bywa mniejsza niż w umowie, więc przy trwającym kredycie liczy się największa. */
    private val highest = maxOf(amount ?: 0, if (known.loan?.credit == null) 0 else known.highestGr)

    /** Policzone wartości do pokazania w pustych polach. */
    val computedOwn: String? get() = own?.takeIf { form.own.isBlank() && form.percent.isNotBlank() }?.let(Numbers::money)
    val computedPercent: String? get() = own?.takeIf { it > 0 && form.percent.isBlank() && price != null && price > 0 }?.let { tenths(it * 1000, price!!) }
    val computedCredit: String? get() = credit?.takeIf { form.credit.isBlank() && it > 0 && price != null && price > 0 }?.let(Numbers::money)
    /** Kwota kredytu, gdyby bank niczego nie doliczył. */
    val priceMinusOwn: String? get() = if (price == null || own == null) null else (price - own).takeIf { it > 0 }?.let(Numbers::money)

    /** Kredyt, który wynika z wypełnionych pól. */
    val creditGr: Long? get() = credit?.takeIf { it > 0 }

    val problem: String?
        get() {
            if (form.kind == PurchaseKind.SKIP) return null
            return when {
                form.price.isBlank() -> "Wpisz cenę auta"
                price == null -> "Popraw liczbę w polu „Cena auta”"
                price == 0L -> "Cena musi być większa od zera"
                form.date == null -> "Wybierz datę zakupu"
                form.kind == PurchaseKind.CASH -> null
                own == null -> if (form.own.isNotBlank()) "Popraw liczbę w polu „Wkład własny”" else "Popraw liczbę procent"
                own > price -> if (known.ownGr != null) "W historii jest już więcej wpłat, niż wynosi cena" else "Wkład własny jest większy niż cena"
                credit == null -> "Popraw liczbę w polu „Kwota kredytu”"
                credit <= 0 -> "Przy takim wkładzie nie ma czego spłacać. Wybierz „Gotówka”"
                form.count.isBlank() && known.contract == null -> "Wpisz liczbę rat"
                count == null || count !in 1..MAX_COUNT -> "Popraw liczbę rat"
                form.amount.isBlank() && known.contract == null -> "Wpisz kwotę pierwszej raty"
                amount == null -> "Popraw liczbę w polu „Pierwsza rata”"
                amount == 0L -> "Rata musi być większa od zera"
                form.first == null && known.loan == null -> "Wybierz datę pierwszej raty"
                ownRate == null && highest * count < credit -> "Raty dają razem ${Numbers.money(amount * count)} zł, mniej niż kredyt. Popraw liczby"
                else -> null
            }
        }

    /** Tylko dla formularza bez błędów. [startKm] to przebieg przy zakupie. */
    fun result(startKm: Int?): PurchaseResult {
        if (form.kind == PurchaseKind.SKIP) return PurchaseResult(null, emptyList(), null)
        val date = LocalDate.parse(form.date)
        fun paid(category: Long, gr: Long) = Expense(0, 0, date, startKm, listOf(ExpenseItem(category, gr)))
        val bought = Bought(price!!, date)
        if (form.kind == PurchaseKind.CASH) {
            return PurchaseResult(bought, if (known.paidGr > 0) emptyList() else listOf(paid(BuiltInCategories.CAR_PRICE, price)), null)
        }
        return PurchaseResult(bought, if (known.ownGr != null || own == 0L) emptyList() else listOf(paid(BuiltInCategories.OWN_PAYMENT, own!!)), loan(), divide, reviewed)
    }

    /** Po zmianie kwoty kredytu podział liczy się od nowa we wszystkich ratach, inaczej tylko w tych, które go nie mają. */
    val divide: Divide get() = if (known.loan?.credit.let { it != null && it.amountGr != credit }) Divide.ALL else Divide.UNDIVIDED

    /** Tylko dla rat bez błędów. */
    fun loan(): Loan {
        val before = known.loan
        if (before?.credit != null && before.credit!!.amountGr == credit) return before
        // Gdy historia nie mówi wszystkiego o kredycie, oprocentowanie jest z umowy
        val derived = before == null || known.contract != null && before.followsFromInstallments(known.entries)
        val rate = ownRate ?: if (derived) null else rateNano(credit!!, amount!!, count!!)
        val plan = before ?: plan(nextGr)
        val start = (before ?: plan(amount!!)).creditStart(known.entries, known.today, creating = before == null)
        return plan.copy(credit = Credit(credit!!, minOf(start, before?.credit?.from ?: start), rate, before?.credit?.bank.orEmpty()))
    }

    private fun plan(gr: Long) = LocalDate.parse(form.first).let { Loan(0, gr, YearMonth.from(it), it.dayOfMonth, count!!) }

    /** Co się zmieni w historii po zapisaniu; tylko dla rat bez błędów. */
    fun due(): DueInstallments = loan().due(known.today, known.entries, creating = known.loan == null, divide, reviewed = reviewed)

    /** Raty, których dzień już minął, z poprawkami właściciela; puste, gdy żadnej nie ma albo raty są już w aplikacji. */
    val rows: List<PaidRow> by lazy {
        if (form.kind != PurchaseKind.LOAN || known.loan != null || problem != null) return@lazy emptyList()
        val plan = plan(amount!!)
        val present = plan.present(known.entries.filterIsInstance<Expense>(), known.today)
        val amounts = sortedMapOf<Int, Long?>()
        var usual: Long = amount
        (1..plan.count).takeWhile { plan.dateOf(it) <= known.today }.forEach { number ->
            // Gdy w historii widać już inną ratę, dalsze propozycje są takie jak ona, chyba że była wyjątkowa
            val paid = present[number]?.installmentGr
            val next = present[number + 1]?.installmentGr
            if (paid != null && paid != usual && next != usual && (next == paid || isStep(paid, usual))) usual = paid
            amounts[number] = paid ?: usual
        }
        proposedGr = usual
        form.changes.filter { it.number in amounts && it.number !in present }.forEach { change ->
            amounts[change.number] = change.gr
            if (change.following && change.gr != null) {
                amounts.tailMap(change.number + 1).keys.toList().filter { it !in present && amounts[it] != null }.forEach { amounts[it] = change.gr }
                // Późniejsze raty z historii wiedzą lepiej, jaka jest teraz
                if (present.keys.none { it > change.number }) proposedGr = change.gr
            }
        }
        amounts.map { (number, gr) -> PaidRow(number, plan.dateOf(number), gr, present[number]?.id) }
    }
    private var proposedGr: Long? = null

    /** Wpłaty z historii w podkategorii „Rata” z tego samego czasu, które nie wyglądają na raty z listy. Mogą nimi być, więc właściciel musi o nich wiedzieć. */
    val unrecognised: List<Expense>
        get() {
            val first = rows.firstOrNull()?.date ?: return emptyList()
            val known = rows.mapNotNull { it.entryId }.toSet()
            return this.known.entries.filterIsInstance<Expense>()
                .filter { entry -> entry.id !in known && !entry.isEarly && YearMonth.from(entry.date) >= YearMonth.from(first) && entry.items.any { it.categoryId == BuiltInCategories.INSTALLMENT } }.sortedBy { it.date }
        }

    /** Czy pokazać listę przed zapisem: są raty do sprawdzenia albo z historii wynika inna rata, niż wpisano. */
    val toReview: Boolean get() = rows.any { !it.known } || rows.isNotEmpty() && nextGr != amount

    /** Rata na przyszłość; tylko dla rat bez błędów. */
    val nextGr: Long get() = rows.let { proposedGr } ?: amount!!
    val nextDate: LocalDate? get() = if (rows.isEmpty()) null else plan(nextGr).run { if (rows.size < count) dateOf(rows.size + 1) else null }
    private val reviewed: Reviewed?
        get() = if (rows.isEmpty()) null else Reviewed(rows.filter { !it.known }.associate { it.number to it.gr }, rows.filter { it.known }.associate { it.number to it.entryId!! })

    companion object {
        const val MAX_COUNT = 600

        /** [value] / [by] to dziesiąte części; wynik ma jedno miejsce po przecinku. */
        fun tenths(value: Long, by: Long): String = ((value * 2 + by) / (by * 2)).let { "${it / 10},${it % 10}" }
    }
}
