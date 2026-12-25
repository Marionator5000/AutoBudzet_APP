package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.car.PurchaseMath
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.core.Car
import pl.autobudzet.core.Dates
import pl.autobudzet.core.DueInstallments
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.agreed
import pl.autobudzet.core.due
import pl.autobudzet.core.canRecount
import pl.autobudzet.core.forecast
import pl.autobudzet.core.installmentsUntil
import pl.autobudzet.core.looksMiscounted
import pl.autobudzet.core.plural
import pl.autobudzet.core.repaid
import pl.autobudzet.core.yearlyBasisPoints

@Serializable
data class LoanForm(
    val amount: String = "",
    /** Pierwsza rata, a gdy jakieś już dodano, następna. */
    val date: String? = null,
    val count: String = "",
    /** Raty dodane w chwili otwarcia formularza i data następnej; pusta, gdy rat jeszcze nie było. */
    val added: Int = 0,
    val planned: String? = null,
    /** Odpowiedź na pytanie, skąd inna liczba rat: pomyłka czy bank. */
    val correction: Boolean? = null,
)

/** [notes] mówią przed zapisem, co się stanie. */
data class LoanSummary(val money: String, val moneyLabel: String, val lastDate: String, val notes: List<String>)

data class LoanUiState(
    val form: LoanForm = LoanForm(),
    val ready: Boolean = false,
    val changed: Boolean = false,
    val summary: LoanSummary? = null,
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
    /** Czy zapytać, skąd inna liczba rat niż w historii; [corrects] to odpowiedź, że była pomylona. */
    val asks: Boolean = false,
    val corrects: Boolean = false,
) {
    val isNew get() = form.planned == null
}

/** Nowe raty albo zmiana obecnych, zależnie od tego, czy jakieś są. */
/** Co się stanie z ratami: które dojdą od razu, które już są i kiedy przyjdą następne. [added] to liczba rat dodanych wcześniej. */
fun loanNotes(loan: Loan, due: DueInstallments, added: Int, stopped: Boolean = false, paidOff: Boolean = false, corrects: Boolean = false): List<String> = buildList {
    val overdue = due.entries
    val repeated = due.added - loan.added - overdue.size
    if (added > 0) add(if (corrects) "Kwoty dodanych już rat (${added}) się nie zmienią." else "Dodane już raty (${added}) zostają bez zmian.")
    if (overdue.size == 1) add("Dodam od razu ratę, która już minęła: ${Dates.full(overdue[0].date)}, ${Numbers.money(loan.amountGr)} zł.")
    if (overdue.size > 1) {
        val total = Numbers.money(overdue.sumOf { it.amountGr })
        add("Dodam od razu ${plural(overdue.size, "ratę", "raty", "rat")}, które już minęły: od ${Dates.full(overdue.first().date)} do ${Dates.full(overdue.last().date)}, razem $total zł.")
    }
    if (repeated > 0) {
        val are = plural(repeated, "jest", "są", "jest").substringAfter(' ')
        add("W historii $are już ${plural(repeated, "rata", "raty", "rat")} z tego okresu, więc nie dodam ${if (repeated == 1) "jej" else "ich"} drugi raz.")
    }
    if (paidOff) {
        add("Kredyt jest spłacony, więc raty nie dochodzą.")
    } else if (stopped) {
        add("To dawne auto, więc nowe raty nie dochodzą.")
    } else if (due.added < loan.count) {
        val who = if (due.added > loan.added || added > 0) "Następne" else "Raty"
        val short = if (loan.day > 28) ", a w krótszym miesiącu ostatniego dnia" else ""
        add("$who dodadzą się same, zawsze ${loan.day}. dnia miesiąca$short. Dostaniesz wtedy powiadomienie, z którego poprawisz kwotę albo przebieg.")
    }
}

class LoanViewModel(saved: SavedStateHandle, private val repository: EntryRepository, private val today: () -> LocalDate = LocalDate::now) :
    FormViewModel<LoanForm>(saved, LoanForm.serializer()) {

    val state: StateFlow<LoanUiState> = combine(form, repository.current, repository.loan, saving) { form, current, before, saving ->
        if (form == null || current == null) return@combine LoanUiState()
        val problem = problem(form)
        if (problem != null) return@combine LoanUiState(form, true, isChanged(form), null, problem, saving)
        val loan = loan(form, before, current.car.id, current.entries)
        val corrects = corrects(form, loan, before, current.entries)
        LoanUiState(
            form, true, isChanged(form), summary(form, loan, current.car, current.entries, creating = before == null, corrects), null, saving,
            asks = isAsked(loan, before, current.entries), corrects = corrects,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LoanUiState())

    init {
        start {
            repository.loan.first()?.run {
                val next = dateOf(added + 1).toString()
                LoanForm(Numbers.money(amountGr), next, count.toString(), added, next)
            } ?: LoanForm()
        }
    }

    fun change(edit: (LoanForm) -> LoanForm) = edit(edit)

    fun save() {
        val form = currentForm ?: return
        if (problem(form) != null) return
        submit {
            val id = repository.carId()
            val before = repository.loan.first()
            val entries = repository.entriesOf(id)
            val loan = loan(form, before, id, entries)
            repository.save(loan, today(), corrected = corrects(form, loan, before, entries))
        }
    }

    /** Bez kwoty kredytu od liczby rat nie zależą żadne odsetki, więc nie ma o co pytać. */
    private fun isAsked(loan: Loan, before: Loan?, entries: List<Entry>): Boolean =
        before != null && loan.credit != null && loan.canRecount(entries) && (loan.count != before.count || loan.looksMiscounted(entries))

    /** Dopóki nikt nie odpowiedział, liczy się to, na co wygląda historia. */
    private fun corrects(form: LoanForm, loan: Loan, before: Loan?, entries: List<Entry>): Boolean = when {
        isAsked(loan, before, entries) -> form.correction ?: loan.looksMiscounted(entries)
        else -> before != null && loan.credit == null && loan.looksMiscounted(entries)
    }

    /** Wywoływane tylko dla formularza bez błędów. Rata mogła dojść w czasie wpisywania, więc licznik nigdy się nie cofa. */
    private fun loan(form: LoanForm, before: Loan?, carId: Long, entries: List<Entry>): Loan {
        val amount = Numbers.parse(form.amount, 2)!!
        val count = form.count.trim().toInt()
        val agreed = before?.agreed(amount, maxOf(count, before.added), entries)
        if (agreed != null && form.date == form.planned) return agreed
        val date = LocalDate.parse(form.date)
        return Loan(carId, amount, YearMonth.from(date).minusMonths(form.added.toLong()), date.dayOfMonth, count, maxOf(form.added, before?.added ?: 0).coerceAtMost(count), agreed?.credit)
    }

    private fun problem(form: LoanForm): String? {
        val amount = Numbers.parse(form.amount, 2)
        val count = form.count.trim().toIntOrNull()
        return when {
            form.amount.isBlank() -> "Wpisz kwotę raty"
            amount == null -> "Popraw liczbę w polu „Kwota raty”"
            amount == 0L -> "Kwota musi być większa od zera"
            form.date == null -> if (form.added == 0) "Wybierz datę pierwszej raty" else "Wybierz datę następnej raty"
            form.count.isBlank() -> "Wpisz liczbę rat"
            count == null || count !in 1..MAX_COUNT -> "Popraw liczbę rat"
            count < form.added -> "Dodano już ${plural(form.added, "ratę", "raty", "rat")}, więc nie może być ich mniej"
            else -> null
        }
    }

    private fun summary(form: LoanForm, loan: Loan, car: Car, before: List<Entry>, creating: Boolean, corrects: Boolean): LoanSummary {
        val due = loan.due(car.installmentsUntil(today()), before, creating, corrected = corrects)
        val entries = due.divided.associateBy { it.id }.let { changed -> before.map { changed[it.id] ?: it } }
        val forecast = loan.forecast(entries)
        val left = loan.count - loan.added
        val paidOff = loan.repaid(entries)?.leftGr == 0L
        val notes = loanNotes(loan, due, form.added, stopped = car.former?.repaying == false, paidOff, corrects) + listOfNotNull(
            forecast?.takeIf { it.unpaidGr > 0 }?.let { "Po ostatniej racie zostanie do spłaty ${Numbers.money(it.unpaidGr)} zł. Sprawdź kwotę raty." },
            forecast?.takeIf { it.installments < left && !paidOff }?.let {
                "Dzięki nadpłatom kredyt spłaci się wcześniej, po ${plural(it.installments, "racie", "ratach", "ratach")}."
            },
        )
        val rate = loan.yearlyBasisPoints(entries)?.takeIf { !paidOff }?.let { "Z kwoty raty wynika oprocentowanie około ${PurchaseMath.tenths(it.toLong(), 10)}% rocznie." }
        val lastDate = if (forecast != null && loan.added + forecast.installments > 0) loan.dateOf(loan.added + forecast.installments) else loan.lastDate
        val (money, label) = when {
            form.planned == null -> loan.amountGr * loan.count to "zł razem"
            forecast == null -> loan.leftGr to "zł zostało"
            else -> loan.repaid(entries)!!.leftGr to "zł kredytu zostało"
        }
        return LoanSummary(Numbers.money(money), label, Dates.full(lastDate), notes + listOfNotNull(rate))
    }

    private companion object {
        const val MAX_COUNT = 600
    }
}
