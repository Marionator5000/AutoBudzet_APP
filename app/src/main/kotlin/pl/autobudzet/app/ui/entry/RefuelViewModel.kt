package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Car
import pl.autobudzet.core.Consumption
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelCalculator
import pl.autobudzet.core.RefuelField
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME
import pl.autobudzet.core.RefuelValues
import java.time.LocalDate

/** Treść pól dokładnie tak, jak je widać. [computed] to pole wypełnione przez aplikację, [edited] to kolejność wpisywania. */
@Serializable
data class RefuelForm(
    val date: String,
    val odometer: String = "",
    val price: String = "",
    val amount: String = "",
    val volume: String = "",
    val station: String = "",
    val full: Boolean = true,
    val missedPrevious: Boolean = false,
    val computed: RefuelField? = null,
    val edited: List<RefuelField> = emptyList(),
) {
    fun text(field: RefuelField) = when (field) {
        PRICE -> price
        AMOUNT -> amount
        VOLUME -> volume
    }

    fun with(field: RefuelField, text: String) = when (field) {
        PRICE -> copy(price = text)
        AMOUNT -> copy(amount = text)
        VOLUME -> copy(volume = text)
    }

    fun value(field: RefuelField) = Numbers.parse(text(field), if (field == AMOUNT) 2 else 3)
}

data class RefuelUiState(
    val form: RefuelForm,
    val ready: Boolean = false,
    val isNew: Boolean = true,
    val changed: Boolean = false,
    val odometerHint: String? = null,
    val odometerWarning: String? = null,
    val consumption: String = "–",
    /** Czego brakuje do zapisania; null, gdy można zapisać. */
    val problem: String? = null,
    val stations: List<String> = emptyList(),
    val save: EntrySaveState = EntrySaveState.Editing,
) {
    val canSave get() = ready && problem == null
}

class RefuelViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val entryId: Long?,
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<RefuelForm>(saved, RefuelForm.serializer()), RefuelInput {
    private var car: Car? = null

    val state: StateFlow<RefuelUiState> = combine(
        form, repository.entries, repository.car, flow { emit(repository.stations()) }, saving,
    ) { form, entries, car, stations, saving ->
        this.car = car
        if (form == null || car == null) RefuelUiState(RefuelForm(today().toString())) else describe(form, entries, car, stations, saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RefuelUiState(RefuelForm(today().toString())))

    init {
        start {
            val entry = entryId?.let { id -> repository.entries.first().find { it.id == id } } as? Refuel
            entry?.toForm() ?: RefuelForm(today().toString())
        }
    }

    override fun setDate(date: LocalDate) = edit { it.copy(date = date.toString()) }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setStation(text: String) = edit { it.copy(station = text) }

    override fun setFull(full: Boolean) = edit { it.copy(full = full) }

    override fun setMissedPrevious(missed: Boolean) = edit { it.copy(missedPrevious = missed) }

    /** Wpisanie jednej z trzech wartości przelicza tę, której użytkownik nie podał. */
    override fun set(field: RefuelField, text: String) = edit { old ->
        val typed = old.with(field, text).copy(edited = if (text.isBlank()) old.edited - field else old.edited - field + field)
        val computed = old.computed.takeIf { it != field }
        fun clearComputed() = (computed?.let { typed.with(it, "") } ?: typed).copy(computed = null)
        if (typed.value(field) == null) return@edit clearComputed()
        fun given(f: RefuelField) = if (f == computed) null else typed.value(f)
        val result = RefuelCalculator.complete(RefuelValues(given(PRICE), given(AMOUNT), given(VOLUME), null), typed.edited)
        when (val target = result.computed) {
            null -> clearComputed()
            else -> typed.with(target, result.text(target)).copy(computed = target, edited = typed.edited - target)
        }
    }

    fun save() {
        val refuel = currentForm?.toRefuel(entryId ?: 0, car ?: return) ?: return
        submit { repository.save(refuel) }
    }

    private fun describe(form: RefuelForm, entries: List<Entry>, car: Car, stations: List<String>, saving: EntrySaveState): RefuelUiState {
        val date = LocalDate.parse(form.date)
        val km = OdometerInput.parse(form.odometer)
        val draft = form.toRefuel(entryId ?: DRAFT_ID, car)
        val consumption = draft?.let { refuel ->
            Consumption.segments(entries.filter { it.id != entryId } + refuel, refuel.fuel).find { it.endEntryId == refuel.id }
        }
        return RefuelUiState(
            form = form,
            ready = true,
            isNew = entryId == null,
            changed = isChanged(form),
            odometerHint = OdometerInput.hint(km, date, entryId, entries),
            odometerWarning = OdometerInput.warning(km, date, entryId, entries),
            consumption = consumption?.let { Numbers.consumption(it.mlPer100Km) } ?: "–",
            problem = problem(form),
            stations = stations,
            save = saving,
        )
    }

    private fun problem(form: RefuelForm): String? {
        OdometerInput.problem(form.odometer)?.let { return it }
        val typed = RefuelField.entries.filter { it != form.computed && form.text(it).isNotBlank() }
        typed.find { form.value(it) == null }?.let { return "Popraw liczbę w polu „${it.label}”" }
        if (typed.size < 2) return "Wpisz dwie wartości: cenę, kwotę albo litry"
        if (RefuelField.entries.any { form.value(it) == null || form.value(it) == 0L }) return "Cena, kwota i litry muszą być większe od zera"
        return null
    }

    private fun RefuelForm.toRefuel(id: Long, car: Car): Refuel? {
        if (problem(this) != null) return null
        return Refuel(
            id = id, carId = car.id, date = LocalDate.parse(date), odometerKm = OdometerInput.parse(odometer)!!,
            amountGr = value(AMOUNT)!!, priceMilli = value(PRICE)!!, volumeMl = value(VOLUME)!!,
            fuel = car.fuel, station = station.trim().ifEmpty { null }, full = full, missedPrevious = missedPrevious,
        )
    }

    private fun Refuel.toForm() = RefuelForm(
        date = date.toString(), odometer = odometerKm.toString(), price = exact(priceMilli), amount = Numbers.money(amountGr),
        volume = exact(volumeMl), station = station.orEmpty(), full = full, missedPrevious = missedPrevious,
        // Przy poprawianiu starego wpisu cena i kwota są pewniejsze niż litry
        edited = listOf(VOLUME, PRICE, AMOUNT),
    )

    private fun RefuelValues.text(field: RefuelField) = when (field) {
        PRICE -> exact(priceMilli!!)
        AMOUNT -> Numbers.money(amountGr!!)
        VOLUME -> exact(volumeMl!!)
    }

    /** Dwa miejsca po przecinku, a trzecie, gdy jest potrzebne: otwarcie wpisu do edycji nie może go zaokrąglić. */
    private fun exact(thousandths: Long) = Numbers.price(thousandths)
}

val RefuelField.label: String
    get() = when (this) {
        PRICE -> "Cena za litr"
        AMOUNT -> "Kwota"
        VOLUME -> "Litry"
    }
