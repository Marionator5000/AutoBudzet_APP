package pl.autobudzet.app.ui.purchase

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.CarEntries
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.core.Dates
import pl.autobudzet.core.EarlyRepayment
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.accruedGr
import pl.autobudzet.core.allInterestGr
import pl.autobudzet.core.forecast
import pl.autobudzet.core.installmentsAfter
import pl.autobudzet.core.installmentsUntil
import pl.autobudzet.core.lowerAmountGr
import pl.autobudzet.core.overpay
import pl.autobudzet.core.payOff
import pl.autobudzet.core.plural
import pl.autobudzet.core.repaid
import pl.autobudzet.core.upToDate

/** Puste [amount] przy spłacie całości i puste [newAmount] to kwoty policzone przez aplikację. */
@Serializable
data class EarlyForm(val date: String, val amount: String = "", /** Niższa rata zamiast krótszego kredytu. */ val lower: Boolean = false, val newAmount: String = "")

/** Skutek nadpłaty przy jednym z dwóch wyborów. */
data class Outcome(val installments: Int, val amountGr: Long, val lastDate: LocalDate?, val savedGr: Long)

/** Wszystko, co wynika z formularza nadpłaty albo ([payOff]) spłaty całości. Raty muszą mieć podaną kwotę kredytu. */
class EarlyMath(
    private val form: EarlyForm, private val payOff: Boolean, stored: Loan, current: CarEntries, today: LocalDate,
    /** Spłata przy rozstaniu z autem, na innym ekranie. */
    private val parting: Boolean = false,
) {
    private val until = current.car.installmentsUntil(today)
    private val upToDate = stored.upToDate(current.entries, until)
    private val loan = upToDate.first
    private val entries = upToDate.second
    private val boughtOn = current.car.bought?.date
    private val stopped = parting || current.car.former?.repaying == false
    private val interestGr = loan.allInterestGr(entries)
    private val date = LocalDate.parse(form.date)
    val leftGr = loan.repaid(entries)!!.leftGr
    val installments = loan.forecast(entries)!!.installments

    /** Kwota spłaty całości w przybliżeniu; dokładną zna bank. */
    val estimateGr = leftGr + loan.accruedGr(entries, date)
    private val gr = if (payOff && form.amount.isBlank()) estimateGr else Numbers.parse(form.amount, 2)

    private val shorter = gr?.takeIf { !payOff && it in 1..<leftGr && inTime }?.let { loan.overpay(it, date, entries, until) }?.takeIf { it.leftGr > 0 }
    val computedAmountGr = shorter?.let { loan.lowerAmountGr(entries, it) }
    private val newAmountGr = if (form.newAmount.isBlank()) computedAmountGr else Numbers.parse(form.newAmount, 2)?.takeIf { it > 0 && it < loan.amountGr }
    private val lower = if (computedAmountGr == null) null else loan.overpay(gr!!, date, entries, until, newAmountGr ?: computedAmountGr)
    private val inTime get() = boughtOn == null || date >= boughtOn

    /** Kredyt krótszy i z niższą ratą; puste, dopóki nie wiadomo, ile wynosi nadpłata. */
    val outcomes: Pair<Outcome, Outcome?>? = shorter?.let { outcome(it) to lower?.let(::outcome) }

    /** To, co się zapisze. */
    val result: EarlyRepayment? = if (problem != null) null else if (payOff) loan.payOff(gr!!, date, entries, until) else if (form.lower) lower else shorter
    val savedGr: Long? = result?.let { interestGr - it.interestGr }

    val problem: String?
        get() = when {
            leftGr == 0L -> "Kredyt jest już spłacony"
            !payOff && form.amount.isBlank() -> "Wpisz kwotę nadpłaty"
            gr == null -> "Popraw liczbę w polu „${if (parting) "Kwota spłaty z banku" else if (payOff) "Kwota z banku" else "Kwota nadpłaty"}”"
            gr == 0L -> "Kwota musi być większa od zera"
            !inTime -> "Auto kupiono ${Dates.full(boughtOn!!)}, więc wybierz późniejszy dzień"
            payOff -> payOffProblem(gr)
            shorter == null -> "Zostało do spłaty ${Numbers.money(leftGr)} zł. Żeby zamknąć kredyt, wróć i wybierz „Spłać całość”"
            form.lower && newAmountGr == null -> "Nowa rata musi być niższa niż ${Numbers.money(loan.amountGr)} zł"
            form.lower && lower == null -> "Nie ma już rat, które można obniżyć"
            else -> null
        }

    private fun payOffProblem(gr: Long): String? {
        val later = loan.installmentsAfter(date, entries)
        return when {
            later > 0 -> "Po tym dniu w historii ${plural(later, "jest rata", "są raty", "jest rat").let { it.substringAfter(' ').replaceFirst(" ", " już $later ") }}. Usuń z historii te, których nie było, albo wybierz późniejszy dzień"
            // Kilka złotych różnicy to inne zaokrąglenia w banku, a więcej to raczej nadpłata albo pomyłka
            gr < leftGr - leftGr / 50 -> "Zostało do spłaty ${Numbers.money(leftGr)} zł. " + if (stopped) "Sprawdź kwotę z banku" else "Jeśli spłacasz tylko część, wróć i wybierz „Nadpłać”"
            else -> null
        }
    }

    /** O co zapytać przed zapisem. */
    val doubt: String?
        get() = result?.takeIf { payOff && gr!! - leftGr > leftGr / 20 }?.let { "Kwota jest o ${Numbers.money(gr!! - leftGr)} zł większa niż pozostały kredyt. Ta różnica trafi do odsetek." }

    val notes: List<String>
        get() = if (result == null || payOff) emptyList() else buildList {
            add("Po nadpłacie zostanie ${Numbers.money(result.leftGr)} zł kredytu.")
            if (form.lower) result.loan.nextDate?.let { add("Nowa rata będzie od ${Dates.full(it)}.") }
            if (result.changed > 0) add("W ${plural(result.changed, "racie", "ratach", "ratach")} po tym dniu zmieni się podział na kredyt i odsetki, także poprawiony ręcznie. Kwoty tych rat zostaną.")
            if (result.forecast.unpaidGr > 0) add("Po ostatniej racie zostanie do spłaty ${Numbers.money(result.forecast.unpaidGr)} zł. Sprawdź nową ratę w banku.")
        }

    private fun outcome(of: EarlyRepayment) = Outcome(of.forecast.installments, of.loan.amountGr, of.lastDate, interestGr - of.interestGr)
}

data class EarlyUiState(
    val form: EarlyForm, val math: EarlyMath? = null, val changed: Boolean = false, val save: EntrySaveState = EntrySaveState.Editing,
)

class EarlyViewModel(saved: SavedStateHandle, private val repository: EntryRepository, val payOff: Boolean, private val today: () -> LocalDate = LocalDate::now) :
    FormViewModel<EarlyForm>(saved, EarlyForm.serializer()) {

    val state: StateFlow<EarlyUiState> = combine(form, repository.current, repository.loan, saving) { form, current, loan, saving ->
        if (form == null || current == null || loan?.credit == null) return@combine EarlyUiState(EarlyForm(today().toString()))
        EarlyUiState(form, EarlyMath(form, payOff, loan, current, today()), isChanged(form), saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, EarlyUiState(EarlyForm(today().toString())))

    init {
        start { EarlyForm(today().toString()) }
    }

    fun change(change: (EarlyForm) -> EarlyForm) = edit(change)

    fun save() {
        val form = currentForm ?: return
        if (state.value.math == null || state.value.form != form || state.value.math?.problem != null) return
        submitIf {
            // Rata mogła dojść w czasie wpisywania
            val result = EarlyMath(form, payOff, repository.loan.filterNotNull().first(), repository.current.filterNotNull().first(), today()).result
            if (result != null) repository.repayEarly(result, today())
            result != null
        }
    }
}
