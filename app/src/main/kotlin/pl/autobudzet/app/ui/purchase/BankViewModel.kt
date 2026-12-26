package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.core.Confirmed
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.confirm
import pl.autobudzet.core.leftAfter
import pl.autobudzet.core.paidNumbers

/** Ile kredytu zostało według banku po racie [number]. */
@Serializable
data class BankForm(val number: Int = 0, val amount: String = "")

/** Wszystko, co wynika z kwoty z banku. Kredyt musi mieć podaną kwotę i choć jedną ratę w historii. */
class BankMath(private val form: BankForm, private val loan: Loan, entries: List<Entry>) {
    private val paid: Map<Int, LocalDate> = loan.paidNumbers(entries)
    val number = form.number
    val count = loan.count
    val date: LocalDate = paid.getValue(number)

    /** Sąsiednie raty z historii. */
    val earlier: Int? = paid.keys.lastOrNull { it < number }
    val later: Int? = paid.keys.firstOrNull { it > number }

    /** Ile po tej racie zostało do tej pory w aplikacji. */
    val leftGr: Long = loan.leftAfter(number, entries)!!
    private val gr = Numbers.parse(form.amount, 2)
    val result: Confirmed? = gr?.takeIf { it > 0 }?.let { loan.confirm(number, it, entries) }

    val problem: String? = when {
        form.amount.isBlank() -> "Wpisz kwotę z banku"
        gr == null -> "Popraw liczbę w polu „Zostało według banku”"
        gr == 0L -> "Gdy kredyt jest już spłacony, wróć i wybierz „Spłać całość”"
        gr > loan.credit!!.amountGr -> "Cały kredyt to ${Numbers.money(loan.credit!!.amountGr)} zł, więc nie mogło zostać więcej"
        result == null -> "Przy ratach z historii nie mogło tyle zostać. Sprawdź kwotę i numer raty"
        else -> null
    }

    /** „W aplikacji było 50 046,50 zł, czyli o 73,40 zł mniej.” */
    val difference: String
        get() {
            val app = "W aplikacji ${if (gr == null) "jest" else "było"} ${zl(leftGr)}"
            return when {
                gr == null -> "$app."
                gr == leftGr -> "$app, czyli tyle samo."
                else -> "$app, czyli o ${zl(abs(gr - leftGr))} ${if (leftGr < gr) "mniej" else "więcej"}."
            }
        }

    /** Różnica wielkości raty to zwykle kwota po innej racie. */
    val doubt: String?
        get() = if (problem != null || abs(gr!! - leftGr) <= loan.amountGr / 2) null else "$difference Sprawdź, czy to na pewno kwota po racie $number."
}

/** Twarde spacje, żeby kwota nie łamała się w połowie. */
private fun zl(gr: Long) = "${Numbers.money(gr)} zł".replace(' ', '\u00a0')

data class BankUiState(val form: BankForm, val math: BankMath? = null, val changed: Boolean = false, val save: EntrySaveState = EntrySaveState.Editing)

class BankViewModel(saved: SavedStateHandle, private val repository: EntryRepository) : FormViewModel<BankForm>(saved, BankForm.serializer()) {
    val state: StateFlow<BankUiState> = combine(form, repository.current, repository.loan, saving) { form, current, loan, saving ->
        // Ratę mogła w tym czasie usunąć na przykład odtworzona kopia
        if (form == null || current == null || loan?.credit == null || form.number !in loan.paidNumbers(current.entries)) return@combine BankUiState(BankForm())
        BankUiState(form, BankMath(form, loan, current.entries), isChanged(form), saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BankUiState(BankForm()))

    init {
        start {
            val loan = repository.loan.filterNotNull().first()
            val number = loan.paidNumbers(repository.current.filterNotNull().first().entries).keys.last()
            BankForm(number, known(loan, number))
        }
    }

    fun setAmount(text: String) = edit { it.copy(amount = text) }

    /** Wpisana kwota zostaje, bo pomylić można sam numer raty; kwota zapisana wcześniej przy tamtej racie nie. */
    fun show(number: Int) {
        viewModelScope.launch {
            val loan = repository.loan.filterNotNull().first()
            edit { form -> BankForm(number, if (form.amount.isBlank() || form.amount == known(loan, form.number)) known(loan, number) else form.amount) }
        }
    }

    fun save() {
        val form = currentForm ?: return
        val gr = Numbers.parse(form.amount, 2) ?: return
        if (state.value.form != form || state.value.math?.problem != null) return
        submitIf { repository.confirmBalance(form.number, gr) }
    }

    private fun known(loan: Loan, number: Int) = loan.credit?.bank?.find { it.number == number }?.let { Numbers.money(it.leftGr) }.orEmpty()
}
