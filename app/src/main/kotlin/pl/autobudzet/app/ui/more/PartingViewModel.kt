package pl.autobudzet.app.ui.more

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.CarEntries
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.app.ui.entry.OdometerNotice
import pl.autobudzet.app.ui.purchase.EarlyForm
import pl.autobudzet.app.ui.purchase.EarlyMath
import pl.autobudzet.core.Dates
import pl.autobudzet.core.EarlyRepayment
import pl.autobudzet.core.Former
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.installmentsAfter
import pl.autobudzet.core.installmentsUntil
import pl.autobudzet.core.repaid
import pl.autobudzet.core.upToDate

/** Co dalej z kredytem po rozstaniu z autem. */
enum class LoanFate { PAID_OFF, REPAYING, GONE }

/** Puste [bank] to spłata policzona przez aplikację, a puste [loan] najczęstszy wybór. */
@Serializable
data class PartingForm(val date: String, val sold: Boolean = true, val price: String = "", val km: String = "", val loan: LoanFate? = null, val bank: String = "")

/** Wszystko, co wynika z formularza rozstania z autem. */
class PartingMath(private val form: PartingForm, stored: Loan?, private val current: CarEntries, today: LocalDate) {
    private val car = current.car
    private val price = Numbers.parse(form.price, 2)
    private val km = OdometerInput.parse(form.km)
    private val date = LocalDate.parse(form.date)

    /** Raty jeszcze trwają, więc trzeba wiedzieć, co z nimi. */
    val asksAboutLoan = stored != null && (stored.repaid(current.entries)?.let { it.leftGr > 0 } ?: (stored.nextDate != null))

    /** Bez kwoty kredytu nie wiadomo, ile zostało do spłaty. */
    val canPayOff = asksAboutLoan && stored?.credit != null
    val fate: LoanFate? = if (!asksAboutLoan) null else form.loan?.takeIf { it != LoanFate.PAID_OFF || canPayOff } ?: LoanFate.PAID_OFF.takeIf { canPayOff }
    private val early = if (fate == LoanFate.PAID_OFF) EarlyMath(EarlyForm(form.date, form.bank), payOff = true, stored!!, then(repaying = false), today, parting = true) else null
    private val loan = stored?.takeIf { asksAboutLoan }?.upToDate(current.entries, then(fate == LoanFate.REPAYING).car.installmentsUntil(today))

    /** Auto po rozstaniu tego dnia: raty dochodzą do niego, a nie do dnia zapisanego wcześniej. */
    private fun then(repaying: Boolean) = current.copy(car = car.copy(former = Former(date, repaying)))

    /** Dług, który jest częścią ceny, gdy przejmuje go kupujący. */
    val takenOverGr: Long? = if (fate == LoanFate.GONE) loan?.let { (plan, entries) -> plan.repaid(entries)?.leftGr } else null

    val estimateGr: Long? = early?.estimateGr

    /** Ile zostanie z ceny po spłacie albo przejęciu kredytu; ujemne, gdy trzeba dopłacić. */
    val leftFromSaleGr: Long? = if (!form.sold || price == null) null else (early?.result?.entry?.amountGr ?: takenOverGr)?.let { price - it }
    val payOff: EarlyRepayment? = early?.result
    val kmHint: String? = OdometerInput.hint(km, date, null, current.entries, car)
    val kmNotice: OdometerNotice? = OdometerInput.notice(km, date, null, current.entries, car)

    /** O co zapytać przed zapisem. */
    val doubt: String? = listOfNotNull(
        early?.doubt, kmNotice?.takeIf { it.suspicious }?.text,
        if (fate == LoanFate.GONE) stored?.installmentsAfter(date, current.entries)?.takeIf { it > 0 }?.let { "Raty z historii po tym dniu: $it. Wliczą się do kosztu auta, a jeśli ich nie było, usuń je z historii." } else null,
    ).ifEmpty { null }?.joinToString(" ")
    val former = Former(date, fate == LoanFate.REPAYING, price.takeIf { form.sold }, km)

    val problem: String? = when {
        form.sold && form.price.isBlank() -> "Wpisz cenę sprzedaży"
        form.sold && price == null -> "Popraw liczbę w polu „Cena sprzedaży”"
        form.sold && price == 0L -> "Cena musi być większa od zera. Jeśli auto oddano za darmo, wybierz „Inaczej”"
        car.bought.let { it != null && date < it.date } -> "Auto kupiono ${Dates.full(car.bought!!.date)}, więc wybierz późniejszy dzień"
        OdometerInput.problem(form.km, required = false) != null -> OdometerInput.problem(form.km, required = false)
        asksAboutLoan && fate == null -> "Wybierz, co z kredytem"
        else -> early?.problem
    }
}

data class PartingUiState(
    val form: PartingForm, val math: PartingMath? = null, val changed: Boolean = false, val save: EntrySaveState = EntrySaveState.Editing,
    /** Auto jest już dawne, a to tylko poprawka. */
    val again: Boolean = false,
)

class PartingViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val id: Long,
    /** Zdejmuje powiadomienie o terminie. */
    private val hideReminder: (Long) -> Unit = {},
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<PartingForm>(saved, PartingForm.serializer()) {
    private val car: Flow<CarEntries?> = combine(repository.cars, repository.allEntries) { cars, entries -> cars.find { it.id == id }?.let { car -> CarEntries(car, entries.filter { it.carId == id }) } }

    val state: StateFlow<PartingUiState> = combine(form, car, repository.loan(id), saving) { form, current, loan, saving ->
        if (form == null || current == null) return@combine PartingUiState(PartingForm(today().toString()))
        PartingUiState(form, PartingMath(form, loan, current, today()), isChanged(form), saving, again = current.car.former != null)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PartingUiState(PartingForm(today().toString())))

    init {
        start {
            car.first()?.car?.former?.run {
                PartingForm(since.toString(), saleGr != null, saleGr?.let(Numbers::money).orEmpty(), km?.toString().orEmpty(), if (repaying) LoanFate.REPAYING else LoanFate.GONE)
            } ?: PartingForm(today().toString())
        }
    }

    fun change(change: (PartingForm) -> PartingForm) = edit(change)

    fun save() {
        val form = currentForm ?: return
        val now = state.value
        if (now.form != form || now.math == null || now.math.problem != null) return
        submitIf {
            // Rata mogła dojść w czasie wpisywania
            val math = car.first()?.let { PartingMath(form, repository.loan(id).first(), it, today()) }
            if (math == null || math.problem != null) return@submitIf false
            repository.part(id, math.former, math.payOff, today())
            repository.remindersOf(id).forEach { hideReminder(it.id) }
            true
        }
    }
}
