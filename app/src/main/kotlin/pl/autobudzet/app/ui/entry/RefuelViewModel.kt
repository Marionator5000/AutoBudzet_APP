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
import pl.autobudzet.core.SpokenRefuel
import pl.autobudzet.core.entryOrder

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
    /** Liczby powiedziano, więc niezgodność może znaczyć, że telefon źle usłyszał. */
    val fromVoice: Boolean = false,
    /** Stację wpisano albo wybrano ręcznie, więc paragon jej nie zmienia. */
    val ownStation: Boolean = false,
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
    val changed: Boolean = false,
    val odometerNotice: OdometerNotice? = null,
    val computed: Computed? = null,
    /** Cena z ostatniego tankowania, na szaro w pustym polu nowego wpisu. */
    val lastPrice: String? = null,
    /** Zatankowane litry, wpisane albo policzone. */
    val volumeMl: Long? = null,
    val tankMl: Long? = null,
    /** Gdy kwota z paragonu nie jest iloczynem ceny i litrów. */
    val amountNote: String? = null,
    /** To samo po mówieniu, wyraźniej. */
    val voiceDoubt: String? = null,
    /** Cena litra, jakiej nie ma na żadnej stacji: zwykle zgubiony przecinek. Pytanie pojawia się przed zapisem. */
    val priceDoubt: String? = null,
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
        form, repository.currentFor(entryId), flow { emit(repository.stations(entryId)) }, saving,
    ) { form, current, stations, saving ->
        val car = current?.car
        val entries = current?.entries.orEmpty()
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

    /** Wybrana godzina ma zostać po zmianie daty, a usunięta nie wracać, więc podpowiedź już się nie liczy. */
    override fun setTime(time: LocalTime?) = edit { it.copy(time = time?.toString().orEmpty(), suggestedTime = "") }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setStation(text: String) = edit { it.copy(station = text, ownStation = text.isNotBlank()) }

    override fun setFull(full: Boolean) = edit { it.copy(full = full) }

    override fun setMissedPrevious(missed: Boolean) = edit { it.copy(missedPrevious = missed) }

    override fun set(field: RefuelField, text: String) = edit { it.with(field, text).copy(fromVoice = false) }

    /** Wypełnia pola tym, co powiedziano; o czym nie było mowy, zostaje bez zmian. [day] to dzień, gdy nie dzisiejszy. */
    fun speak(spoken: SpokenRefuel, day: LocalDate? = null) = edit { form ->
        // Sam przebieg niczego nie mówi o tym, skąd są pozostałe liczby
        val fuel = spoken.priceMilli != null || spoken.volumeMl != null || spoken.amountGr != null
        form.copy(
            odometer = spoken.km?.toString() ?: form.odometer, price = spoken.priceMilli?.let(::exact) ?: form.price, amount = spoken.amountGr?.let(Numbers::money) ?: form.amount,
            volume = spoken.volumeMl?.let(::exact) ?: form.volume, station = spoken.station ?: form.station, fromReceipt = form.fromReceipt && !fuel, fromVoice = form.fromVoice || fuel,
            full = spoken.full ?: form.full, date = day?.toString() ?: form.date, time = if (day == null) form.time else EntryTime.after(day, now().toLocalDate(), form.time, form.suggestedTime),
        )
    }

    /** Wypełnia pola tym, co odczytał aparat; czego nie odczytał, zostaje bez zmian. */
    fun fill(km: Int?, receipt: Receipt?) = edit { form ->
        val withKm = if (km != null) form.copy(odometer = km.toString()) else form
        if (receipt == null) return@edit withKm
        val date = receipt.date ?: LocalDate.parse(form.date)
        withKm.copy(
            price = exact(receipt.priceMilli), amount = Numbers.money(receipt.amountGr), volume = exact(receipt.volumeMl), fromReceipt = true, fromVoice = false,
            date = date.toString(), time = receipt.time?.toString() ?: EntryTime.after(date, now().toLocalDate(), form.time, form.suggestedTime),
            station = if (form.ownStation) form.station else receipt.station ?: form.station,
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
        val values = form.completed()
        val last = if (entryId == null) entries.filterIsInstance<Refuel>().filter { it.fuel == car.fuel && it.date <= date }.maxWithOrNull(entryOrder) else null
        return RefuelUiState(
            form = form,
            ready = true,
            changed = isChanged(form),
            odometerNotice = if (kept) null else OdometerInput.notice(km, date, entryId, entries, car)?.takeIf { it.suspicious },
            lastPrice = last?.let { exact(it.priceMilli) },
            volumeMl = values.volumeMl?.takeIf { it > 0 },
            tankMl = car.tankMl?.takeIf { it > 0 },
            computed = values.run { computed?.let { Computed(it, text(it)) } },
            amountNote = if (entryId != null && !isChanged(form) || form.fromVoice) null else amountNote(form),
            priceDoubt = if (entryId != null && isAsBefore(form) { listOf(it.price, it.amount, it.volume) }) null else priceDoubt(values.priceMilli),
            voiceDoubt = if (form.fromVoice) voiceDoubt(form) else null,
            problem = problem(form),
            stations = stations,
            lastKm = OdometerInput.last(date, entryId, entries, car),
            save = saving,
        )
    }

    /** W kolejności pól na ekranie. */
    private fun problem(form: RefuelForm): String? {
        val typed = RefuelField.entries.filter { form.text(it).isNotBlank() }
        typed.find { form.value(it) == null }?.let { return "Popraw liczbę w polu „${it.label}”" }
        if (typed.size < 2) return "Wpisz dwie wartości: cenę, kwotę albo litry"
        typed.find { form.value(it)!! > RefuelCalculator.LARGEST }?.let { return "Za duża liczba w polu „${it.label}”" }
        val (price, amount, volume) = form.completed()
        if (listOf(price, amount, volume).any { it == null || it == 0L }) return "Cena, kwota i litry muszą być większe od zera"
        return OdometerInput.problem(form.odometer)
    }

    private fun priceDoubt(priceMilli: Long?): String? = priceMilli?.takeIf { it > 0 && it !in RefuelCalculator.USUAL_PRICES }
        ?.let { "Cena za litr wychodzi ${Numbers.price(it)} zł. Sprawdź, czy w cenie, kwocie i litrach jest przecinek." }

    private fun voiceDoubt(form: RefuelForm): String? {
        val price = form.value(PRICE) ?: return null
        val amount = form.value(AMOUNT) ?: return null
        val expected = RefuelCalculator.differentAmount(price, amount, form.value(VOLUME) ?: return null) ?: return null
        return "Cena razy litry daje ${Numbers.money(expected)} zł, a kwota to ${Numbers.money(amount)} zł. Sprawdź, czy liczby są dobrze usłyszane."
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
        VOLUME -> "Ilość paliwa"
    }
