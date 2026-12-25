package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Car
import pl.autobudzet.core.Consumption
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Receipt
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelCalculator
import pl.autobudzet.core.RefuelField
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME
import pl.autobudzet.core.RefuelValues

/** Tylko to, co wpisał użytkownik. Wartość policzona przez aplikację nigdy tu nie trafia. */
@Serializable
data class RefuelForm(
    val date: String,
    val time: String = "",
    /** Godzina podpowiedziana przy otwarciu nowego wpisu; w poprawianym jest pusta. */
    val suggestedTime: String = "",
    val odometer: String = "",
    val price: String = "",
    val amount: String = "",
    val volume: String = "",
    val station: String = "",
    val full: Boolean = true,
    val missedPrevious: Boolean = false,
    /** Liczby pochodzą z paragonu, więc pod nimi stoi, czy się zgadzają. */
    val fromReceipt: Boolean = false,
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

    /** Trzy wartości razem z policzoną; niczego nie liczy, dopóki któraś wpisana jest nieczytelna. */
    fun completed(): RefuelValues {
        val typed = RefuelValues(value(PRICE), value(AMOUNT), value(VOLUME), null)
        val unreadable = RefuelField.entries.any { text(it).isNotBlank() && value(it) == null }
        return if (unreadable) typed else RefuelCalculator.complete(typed)
    }
}

/** Trzecia wartość, której użytkownik nie musiał wpisywać. */
data class Computed(val field: RefuelField, val text: String)

data class RefuelUiState(
    val form: RefuelForm,
    val ready: Boolean = false,
    val isNew: Boolean = true,
    val changed: Boolean = false,
    val odometerHint: String? = null,
    val odometerNotice: OdometerNotice? = null,
    val consumption: String = "–",
    val computed: Computed? = null,
    /** Gdy kwota z paragonu nie jest iloczynem ceny i litrów. */
    val amountNote: String? = null,
    /** Czego brakuje do zapisania; null, gdy można zapisać. */
    val problem: String? = null,
    val stations: List<String> = emptyList(),
    val lastKm: Int? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
) {
    val canSave get() = ready && problem == null
}

class RefuelViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val entryId: Long?,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : FormViewModel<RefuelForm>(saved, RefuelForm.serializer()), RefuelInput {
    private var car: Car? = null

    val state: StateFlow<RefuelUiState> = combine(
        form, repository.entries, repository.car, flow { emit(repository.stations()) }, saving,
    ) { form, entries, car, stations, saving ->
        this.car = car
        if (form == null || car == null) RefuelUiState(RefuelForm(now().toLocalDate().toString())) else describe(form, entries, car, stations, saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RefuelUiState(RefuelForm(now().toLocalDate().toString())))

    init {
        start {
            val entry = entryId?.let { repository.entry(it) } as? Refuel
            entry?.toForm() ?: EntryTime.suggested(now()).let { RefuelForm(now().toLocalDate().toString(), it, it) }
        }
    }

    override fun setDate(date: LocalDate) =
        edit { it.copy(date = date.toString(), time = EntryTime.after(date, now().toLocalDate(), it.time, it.suggestedTime)) }

    /** Usunięta godzina ma nie wracać po zmianie daty, więc znika też podpowiedź. */
    override fun setTime(time: LocalTime?) = edit { it.copy(time = time?.toString().orEmpty(), suggestedTime = if (time == null) "" else it.suggestedTime) }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setStation(text: String) = edit { it.copy(station = text) }

    override fun setFull(full: Boolean) = edit { it.copy(full = full) }

    override fun setMissedPrevious(missed: Boolean) = edit { it.copy(missedPrevious = missed) }

    override fun set(field: RefuelField, text: String) = edit { it.with(field, text) }

    /** Wypełnia pola tym, co odczytał aparat; czego nie odczytał, zostaje bez zmian. */
    fun fill(km: Int?, receipt: Receipt?) = edit { form ->
        val withKm = if (km != null) form.copy(odometer = km.toString()) else form
        if (receipt == null) return@edit withKm
        val date = receipt.date ?: LocalDate.parse(form.date)
        withKm.copy(
            price = exact(receipt.priceMilli), amount = Numbers.money(receipt.amountGr), volume = exact(receipt.volumeMl), fromReceipt = true,
            date = date.toString(), time = receipt.time?.toString() ?: EntryTime.after(date, now().toLocalDate(), form.time, form.suggestedTime),
            station = receipt.station ?: form.station,
        )
    }

    fun save() {
        val refuel = currentForm?.toRefuel(entryId ?: 0, car ?: return) ?: return
        submit {
            // Poprawiony wpis zostaje w swoim aucie
            val before = entryId?.let { repository.entry(it) } as? Refuel
            repository.save(if (before == null) refuel else refuel.copy(carId = before.carId, fuel = before.fuel))
        }
    }

    private fun describe(form: RefuelForm, entries: List<Entry>, car: Car, stations: List<String>, saving: EntrySaveState): RefuelUiState {
        val date = LocalDate.parse(form.date)
        val km = OdometerInput.parse(form.odometer)
        // Zapisany wpis pokazuje się bez podpowiedzi, dopóki nikt go nie poprawia
        val kept = entryId != null && isAsBefore(form) { it.odometer to it.date }
        val draft = form.toRefuel(entryId ?: DRAFT_ID, car)
        val consumption = draft?.let { refuel ->
            Consumption.segments(entries.filter { it.id != entryId } + refuel, refuel.fuel).find { it.endEntryId == refuel.id }
        }
        return RefuelUiState(
            form = form,
            ready = true,
            isNew = entryId == null,
            changed = isChanged(form),
            odometerHint = if (kept) null else OdometerInput.hint(km, date, entryId, entries, car),
            odometerNotice = if (kept) null else OdometerInput.notice(km, date, entryId, entries, car)?.takeIf { entryId == null || it.suspicious },
            consumption = consumption?.let { Numbers.consumption(it.mlPer100Km) } ?: "–",
            computed = form.completed().run { computed?.let { Computed(it, text(it)) } },
            amountNote = if (entryId != null && !isChanged(form)) null else amountNote(form),
            problem = problem(form),
            stations = stations,
            lastKm = OdometerInput.last(date, entryId, entries, car),
            save = saving,
        )
    }

    private fun problem(form: RefuelForm): String? {
        OdometerInput.problem(form.odometer)?.let { return it }
        val typed = RefuelField.entries.filter { form.text(it).isNotBlank() }
        typed.find { form.value(it) == null }?.let { return "Popraw liczbę w polu „${it.label}”" }
        if (typed.size < 2) return "Wpisz dwie wartości: cenę, kwotę albo litry"
        val (price, amount, volume) = form.completed()
        if (listOf(price, amount, volume).any { it == null || it == 0L }) return "Cena, kwota i litry muszą być większe od zera"
        return null
    }

    private fun amountNote(form: RefuelForm): String? {
        val price = form.value(PRICE) ?: return null
        val amount = form.value(AMOUNT) ?: return null
        val volume = form.value(VOLUME) ?: return null
        val expected = RefuelCalculator.differentAmount(price, amount, volume)
            ?: return if (form.fromReceipt) "${exact(volume)} l × ${exact(price)} zł = ${Numbers.money(amount)} zł, zgadza się" else null
        return "Cena razy litry daje ${Numbers.money(expected)} zł. Zapiszę kwotę, którą wpisano."
    }

    private fun RefuelForm.toRefuel(id: Long, car: Car): Refuel? {
        if (problem(this) != null) return null
        val (price, amount, volume) = completed()
        return Refuel(
            id = id, carId = car.id, date = LocalDate.parse(date), odometerKm = OdometerInput.parse(odometer)!!,
            amountGr = amount!!, priceMilli = price!!, volumeMl = volume!!,
            fuel = car.fuel, station = station.trim().ifEmpty { null }, full = full, missedPrevious = missedPrevious,
            time = time.ifEmpty { null }?.let(LocalTime::parse),
        )
    }

    private fun Refuel.toForm() = RefuelForm(
        date = date.toString(), time = time?.toString().orEmpty(), odometer = odometerKm.toString(), price = exact(priceMilli), amount = Numbers.money(amountGr),
        volume = exact(volumeMl), station = station.orEmpty(), full = full, missedPrevious = missedPrevious,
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
