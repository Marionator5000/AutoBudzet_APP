package pl.autobudzet.app.ui.car

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Divide
import pl.autobudzet.core.DueInstallments
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.contract
import pl.autobudzet.core.creditStart
import pl.autobudzet.core.due
import pl.autobudzet.core.forecast
import pl.autobudzet.core.rateNano
import pl.autobudzet.core.repaid

enum class PurchaseKind(val label: String) { CASH("Gotówka"), LOAN("Raty"), SKIP("Pomiń") }

/** Wkład własny jest wpisany w złotych ([own]) albo w procentach ([percent]), nigdy tu i tu; drugie się liczy. Tak samo wszystkie odsetki ([interest]) i rata ([amount]). Puste [credit] to cena minus wkład. */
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
    val interest: String = "",
)

/** Co o zakupie wiadomo już z historii ([entries]) i z rat, więc formularz tego nie zmienia i nie dodaje drugi raz. */
data class KnownPurchase(val today: LocalDate, val entries: List<Entry> = emptyList(), val loan: Loan? = null) {
    /** Wpłaty poza ratami. Własną ktoś mógł wpisać jako cenę auta, więc liczą się razem. */
    val ownGr: Long? = paid(BuiltInCategories.OWN_PAYMENT, BuiltInCategories.CAR_PRICE).takeIf { it > 0 }

    /** Wszystko, co już zapłacono za auto, razem z ratami. */
    val paidGr: Long = (ownGr ?: 0) + paid(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST)

    /** Rata i liczba rat z umowy; puste, gdy historia tego nie mówi i trzeba zapytać. */
    val contract: Pair<Long, Int>? = loan?.contract(entries)

    private fun paid(vararg categories: Long) = entries.filterIsInstance<Expense>().flatMap { it.items }.filter { it.categoryId in categories }.sumOf { it.amountGr }
}

/** To, co wynika z wypełnionego formularza. Numer auta w [payments] i [loan] jest pusty. */
data class PurchaseResult(val bought: Bought?, val payments: List<Expense>, val loan: Loan?, val divide: Divide = Divide.NONE)

data class LoanFigures(val creditGr: Long, val interestGr: Long, val text: String)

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
    private val interest = Numbers.parse(form.interest, 2)
    private val amount = known.contract?.first ?: if (form.interest.isNotBlank()) fromInterest() else Numbers.parse(form.amount, 2)

    /** Rata do pełnego grosza, ale nie tak mała, żeby nie starczyło na kredyt. */
    private fun fromInterest(): Long? =
        if (interest == null || credit == null || credit <= 0 || count == null || count !in 1..MAX_COUNT) null else maxOf((credit + interest + count / 2) / count, (credit + count - 1) / count)

    /** Oprocentowanie, które nie wynika z umowy, bo ktoś je wpisał albo bank obniżył ratę; zostaje także po poprawieniu kwoty kredytu. */
    private val ownRate: Long? = if (amount == null || count == null) null else known.loan?.credit?.takeIf { it.rateNano != rateNano(it.amountGr, amount, count) }?.rateNano

    /** Policzone wartości do pokazania w pustych polach. */
    val computedOwn: String? get() = own?.takeIf { form.own.isBlank() && form.percent.isNotBlank() }?.let(Numbers::money)
    val computedPercent: String? get() = own?.takeIf { it > 0 && form.percent.isBlank() && price != null && price > 0 }?.let { tenths(it * 1000, price!!) }
    val computedCredit: String? get() = credit?.takeIf { form.credit.isBlank() && it > 0 && price != null && price > 0 }?.let(Numbers::money)
    val computedAmount: String? get() = amount?.takeIf { known.contract == null && form.interest.isNotBlank() }?.let(Numbers::money)
    val computedInterest: String?
        get() = if (form.interest.isNotBlank() || form.amount.isBlank() || amount == null || credit == null || credit <= 0 || count == null || count !in 1..MAX_COUNT) null
        else (amount * count - credit).takeIf { it >= 0 }?.let(Numbers::money)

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
                form.amount.isBlank() && form.interest.isBlank() && known.contract == null -> "Wpisz ratę albo odsetki"
                amount == null -> if (form.interest.isNotBlank()) "Popraw liczbę w polu „Odsetki razem”" else "Popraw liczbę w polu „Rata”"
                amount == 0L -> "Rata musi być większa od zera"
                form.first == null && known.loan == null -> "Wybierz datę pierwszej raty"
                ownRate == null && amount * count < credit -> "Raty dają razem ${Numbers.money(amount * count)} zł, mniej niż kredyt. Popraw liczby"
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
        return PurchaseResult(bought, if (known.ownGr != null || own == 0L) emptyList() else listOf(paid(BuiltInCategories.OWN_PAYMENT, own!!)), loan(), divide)
    }

    /** Po zmianie kwoty kredytu podział liczy się od nowa we wszystkich ratach, inaczej tylko w tych, które go nie mają. */
    val divide: Divide get() = if (known.loan?.credit.let { it != null && it.amountGr != credit }) Divide.ALL else Divide.UNDIVIDED

    /** Tylko dla rat bez błędów. */
    fun loan(): Loan {
        val before = known.loan
        if (before?.credit != null && before.credit!!.amountGr == credit) return before
        val rate = ownRate ?: rateNano(credit!!, amount!!, count!!)!!
        val plan = before ?: LocalDate.parse(form.first).let { Loan(0, amount!!, YearMonth.from(it), it.dayOfMonth, count!!) }
        val start = plan.creditStart(known.entries, known.today, creating = before == null)
        return plan.copy(credit = Credit(credit!!, minOf(start, before?.credit?.from ?: start), rate))
    }

    /** Co się zmieni w historii po zapisaniu; tylko dla rat bez błędów. */
    fun due(): DueInstallments = loan().due(known.today, known.entries, creating = known.loan == null, divide)

    /** Null, dopóki czegoś brakuje. */
    fun figures(): LoanFigures? {
        if (form.kind != PurchaseKind.LOAN || problem != null) return null
        val due = due()
        val loan = loan().copy(added = due.added)
        val changed = due.divided.map { it.id }.toSet()
        val after = known.entries.filter { it.id !in changed } + due.divided + due.entries
        val forecast = loan.forecast(after)!!
        val interest = loan.repaid(after)!!.interestGr + forecast.interestGr
        val rate = loan.credit!!.yearlyBasisPoints
        val text = listOf(
            "Razem z wkładem ${Numbers.money(own!! + credit!! + interest)} zł.",
            if (forecast.installments > 0) "Ostatnia rata ${Dates.full(loan.dateOf(loan.added + forecast.installments))}." else "Kredyt jest już spłacony.",
            if (rate == 0) "Bez odsetek." else "Oprocentowanie około ${tenths(rate.toLong(), 10)}% rocznie.",
        )
        return LoanFigures(credit, interest, text.joinToString(" "))
    }

    companion object {
        const val MAX_COUNT = 600

        /** [value] / [by] to dziesiąte części; wynik ma jedno miejsce po przecinku. */
        fun tenths(value: Long, by: Long): String = ((value * 2 + by) / (by * 2)).let { "${it / 10},${it % 10}" }
    }
}
