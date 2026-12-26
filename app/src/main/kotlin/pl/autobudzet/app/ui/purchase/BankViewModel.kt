package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.core.Confirmed
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.PaidPoint
import pl.autobudzet.core.confirm
import pl.autobudzet.core.paidPoints

/** Ile kredytu zostało według banku po wpłacie [entryId]: racie albo nadpłacie. */
@Serializable
data class BankForm(val entryId: Long = 0, val amount: String = "")

/** Wszystko, co wynika z kwoty z banku. Kredyt musi mieć podaną kwotę, a [points] zawierać wpłatę z formularza. */
class BankMath(private val form: BankForm, private val loan: Loan, points: List<PaidPoint>, entries: List<Entry>) {
    private val at = points.indexOfFirst { it.entryId == form.entryId }
    val point = points[at]

    /** Sąsiednie wpłaty z historii. */
    val earlier: Long? = points.getOrNull(at - 1)?.entryId
    val later: Long? = points.getOrNull(at + 1)?.entryId
    val place = if (point.early) "Po nadpłacie z ${Dates.full(point.date)}" else "Po racie ${point.number} z ${loan.count}, ${Dates.full(point.date)}"

    /** Ile po tej wpłacie zostało do tej pory w aplikacji. */
    private val leftGr = point.leftGr
    private val gr = Numbers.parse(form.amount, 2)
    val result: Confirmed? = gr?.takeIf { it > 0 }?.let { loan.confirm(point.number, it + point.sinceGr, entries) }

    val problem: String? = when {
        form.amount.isBlank() -> "Wpisz kwotę z banku"
        gr == null -> "Popraw liczbę w polu „Zostało według banku”"
        gr == 0L -> "Gdy kredyt jest już spłacony, wróć i wybierz „Spłać całość”"
        gr > loan.credit!!.amountGr -> "Cały kredyt to ${Numbers.money(loan.credit!!.amountGr)} zł, więc nie mogło zostać więcej"
        result == null -> "Przy wpłatach z historii nie mogło tyle zostać. Sprawdź kwotę i to, po której wpłacie ją podano"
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
        get() = if (problem != null || abs(gr!! - leftGr) <= loan.amountGr / 2) null else "$difference Sprawdź, czy to na pewno kwota ${place.replaceFirstChar(Char::lowercase)}."
}

/** Twarde spacje, żeby kwota nie łamała się w połowie. */
private fun zl(gr: Long) = "${Numbers.money(gr)} zł".replace(' ', '\u00a0')

data class BankUiState(val form: BankForm, val math: BankMath? = null, val changed: Boolean = false, val save: EntrySaveState = EntrySaveState.Editing)

class BankViewModel(saved: SavedStateHandle, private val repository: EntryRepository) : FormViewModel<BankForm>(saved, BankForm.serializer()) {
    private var loan: Loan? = null
    private var points = emptyList<PaidPoint>()

    val state: StateFlow<BankUiState> = combine(form, repository.current, repository.loan, saving) { form, current, loan, saving ->
        this.loan = loan
        if (form == null || current == null || loan?.credit == null) return@combine BankUiState(BankForm())
        val points = loan.paidPoints(current.entries)
        this.points = points
        // Wpłatę mogła w tym czasie usunąć na przykład odtworzona kopia
        if (points.none { it.entryId == form.entryId }) BankUiState(BankForm()) else BankUiState(form, BankMath(form, loan, points, current.entries), isChanged(form), saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BankUiState(BankForm()))

    init {
        start {
            val loan = repository.loan.filterNotNull().first()
            val point = loan.paidPoints(repository.current.filterNotNull().first().entries).lastOrNull()
            BankForm(point?.entryId ?: 0, known(loan, point))
        }
    }

    fun setAmount(text: String) = edit { it.copy(amount = text) }

    /** Wpisana kwota zostaje, bo pomylić można samą wpłatę; kwota zapisana wcześniej przy tamtej nie. */
    fun show(entryId: Long) {
        val loan = loan ?: return
        fun known(id: Long) = known(loan, points.find { it.entryId == id })
        edit { form -> BankForm(entryId, if (form.amount.isBlank() || form.amount == known(form.entryId)) known(entryId) else form.amount) }
    }

    fun save() {
        val form = currentForm ?: return
        val gr = Numbers.parse(form.amount, 2) ?: return
        val math = state.value.math ?: return
        if (state.value.form != form || math.problem != null) return
        submitIf { repository.confirmBalance(math.point.number, gr + math.point.sinceGr) }
    }

    /** Kwota zapisana wcześniej, już po nadpłatach do tego miejsca. */
    private fun known(loan: Loan, point: PaidPoint?) = loan.credit?.bank?.find { it.number == point?.number }?.let { Numbers.money(it.leftGr - point!!.sinceGr) }.orEmpty()
}
