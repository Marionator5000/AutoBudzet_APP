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
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.due
import pl.autobudzet.core.plural

@Serializable
data class LoanForm(
    val amount: String = "",
    /** Pierwsza rata, a gdy jakieś już dodano, następna. */
    val date: String? = null,
    val count: String = "",
    /** Raty dodane w chwili otwarcia formularza i data następnej; pusta, gdy rat jeszcze nie było. */
    val added: Int = 0,
    val planned: String? = null,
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
) {
    val isNew get() = form.planned == null
}

/** Nowe raty albo zmiana obecnych, zależnie od tego, czy jakieś są. */
class LoanViewModel(saved: SavedStateHandle, private val repository: EntryRepository, private val today: () -> LocalDate = LocalDate::now) :
    FormViewModel<LoanForm>(saved, LoanForm.serializer()) {

    val state: StateFlow<LoanUiState> = combine(form, repository.current, repository.loan, saving) { form, current, before, saving ->
        if (form == null || current == null) return@combine LoanUiState()
        val problem = problem(form)
        LoanUiState(form, true, isChanged(form), if (problem == null) summary(form, loan(form, before, current.car.id), current.entries, creating = before == null) else null, problem, saving)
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
        submit { repository.save(loan(form, repository.loan.first(), repository.carId()), today()) }
    }

    /** Wywoływane tylko dla formularza bez błędów. Rata mogła dojść w czasie wpisywania, więc licznik nigdy się nie cofa. */
    private fun loan(form: LoanForm, before: Loan?, carId: Long): Loan {
        val amount = Numbers.parse(form.amount, 2)!!
        val count = form.count.trim().toInt()
        if (before != null && form.date == form.planned) return before.copy(amountGr = amount, count = maxOf(count, before.added))
        val date = LocalDate.parse(form.date)
        return Loan(carId, amount, YearMonth.from(date).minusMonths(form.added.toLong()), date.dayOfMonth, count, maxOf(form.added, before?.added ?: 0).coerceAtMost(count))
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

    private fun summary(form: LoanForm, loan: Loan, entries: List<Entry>, creating: Boolean): LoanSummary {
        val due = loan.due(today(), entries, creating)
        val overdue = due.entries
        val repeated = due.added - loan.added - overdue.size
        val notes = buildList {
            if (form.added > 0) add("Dodane już raty (${form.added}) zostają bez zmian.")
            if (overdue.size == 1) add("Dodam od razu ratę, która już minęła: ${Dates.full(overdue[0].date)}, ${Numbers.money(loan.amountGr)} zł.")
            if (overdue.size > 1) {
                val total = Numbers.money(overdue.sumOf { it.amountGr })
                add("Dodam od razu ${plural(overdue.size, "ratę", "raty", "rat")}, które już minęły: od ${Dates.full(overdue.first().date)} do ${Dates.full(overdue.last().date)}, razem $total zł.")
            }
            if (repeated > 0) {
                val are = plural(repeated, "jest", "są", "jest").substringAfter(' ')
                add("W historii $are już ${plural(repeated, "rata", "raty", "rat")} z tego okresu, więc nie dodam ${if (repeated == 1) "jej" else "ich"} drugi raz.")
            }
            if (due.added < loan.count) {
                val who = if (due.added > loan.added || form.added > 0) "Następne" else "Raty"
                val short = if (loan.day > 28) ", a w krótszym miesiącu ostatniego dnia" else ""
                add("$who dodadzą się same, zawsze ${loan.day}. dnia miesiąca$short. Dostaniesz wtedy powiadomienie z pytaniem o przebieg.")
            }
        }
        val (money, label) = if (form.planned == null) loan.amountGr * loan.count to "zł razem" else loan.leftGr to "zł zostało"
        return LoanSummary(Numbers.money(money), label, Dates.full(loan.lastDate), notes)
    }

    private companion object {
        const val MAX_COUNT = 600
    }
}
