package pl.autobudzet.app.ui.more

import android.database.SQLException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Reading
import pl.autobudzet.core.isInstallment
import pl.autobudzet.core.repaid

@Serializable
data class CarForm(
    val name: String = "",
    val fuel: FuelType = FuelType.BENZYNA,
    val odometer: String = "",
    val make: String = "",
    val model: String = "",
    val year: String = "",
    val plate: String = "",
    val vin: String = "",
    val tank: String = "",
    /** Przebieg podany przy dodawaniu auta i dzień, z którego jest; bez dnia nie ma czego poprawiać. */
    val now: String = "",
    val nowDate: String? = null,
)

data class CarUiState(
    val form: CarForm = CarForm(),
    val ready: Boolean = false,
    val changed: Boolean = false,
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
    val formerSince: LocalDate? = null,
    /** Zapisana nazwa; w formularzu może stać właśnie poprawiana albo pusta. */
    val name: String = "",
)

/** Co zniknie z telefonu razem z autem. [repaying] mówi, że raty jeszcze trwają. */
data class CarContents(val entries: Int = 0, val reminders: Int = 0, val loan: Boolean = false, val repaying: Boolean = false)

sealed interface CarFate {
    data object Here : CarFate

    /** Trwa zmiana; usuwanie może czekać, aż skończy się kopia. */
    data object Working : CarFate
    data object Deleted : CarFate
    data class Failed(val reason: String) : CarFate
}

class CarViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val id: Long,
    /** Odkłada obecny stan auta w telefonie, zanim zniknie. */
    private val putAside: suspend (Long) -> Unit = {},
    /** Zdejmują powiadomienia o terminie i o racie. */
    private val hideReminder: (Long) -> Unit = {},
    private val hideInstallment: (Long) -> Unit = {},
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<CarForm>(saved, CarForm.serializer()) {
    private var others = emptyList<String>()

    val state: StateFlow<CarUiState> = combine(form, repository.cars, saving) { form, cars, saving ->
        others = cars.filter { it.id != id }.map { it.name }
        val car = cars.find { it.id == id }
        if (form == null) CarUiState() else CarUiState(form, true, isChanged(form), problem(form), saving, car?.former?.since, car?.name.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CarUiState())

    init {
        start {
            stored()?.run {
                CarForm(
                    name, fuel, startOdometerKm.toString(),
                    make = make.orEmpty(), model = model.orEmpty(), year = year?.toString().orEmpty(), plate = plate.orEmpty(), vin = vin.orEmpty(),
                    tank = tankMl?.let(Numbers::price).orEmpty(), now = now?.km?.toString().orEmpty(), nowDate = now?.date?.toString(),
                )
            } ?: CarForm()
        }
    }

    fun change(change: (CarForm) -> CarForm) = edit(change)

    fun save() {
        val form = currentForm ?: return
        if (problem(form) != null) return
        fun String.orNull() = trim().ifEmpty { null }
        fun Car.filled() = copy(
            name = form.name.trim(), fuel = form.fuel, startOdometerKm = OdometerInput.parse(form.odometer)!!, make = form.make.orNull(), model = form.model.orNull(), year = form.year.orNull()?.toInt(),
            plate = form.plate.orNull()?.uppercase(), vin = form.vin.orNull()?.uppercase(), tankMl = form.tank.orNull()?.let { Numbers.parse(it, 3) },
            now = form.nowDate?.let { date -> OdometerInput.parse(form.now)?.let { Reading(it, LocalDate.parse(date)) } },
        )
        submit {
            stored()?.let { repository.saveCar(it.filled()) }
        }
    }

    private val _fate = MutableStateFlow<CarFate>(CarFate.Here)
    val fate: StateFlow<CarFate> = _fate

    suspend fun contents(): CarContents {
        val snapshot = repository.snapshot(id) ?: return CarContents()
        val loan = snapshot.loan
        return CarContents(snapshot.entries.size, snapshot.reminders.size, loan != null, loan?.nextDate != null && loan.repaid(snapshot.entries)?.leftGr != 0L)
    }

    /** Auta już nie ma, ale jego historia zostaje. Raty przestają dochodzić, chyba że dalej są spłacane; ich plan zostaje. */
    fun makeFormer(since: LocalDate, stillRepaying: Boolean) = changeCar {
        repository.setFormer(id, Former(since, stillRepaying))
        repository.remindersOf(id).forEach { hideReminder(it.id) }
    }

    fun makeOwned() = changeCar { repository.setFormer(id, null) }

    fun delete() = changeCar {
        val reminders = repository.remindersOf(id)
        val entries = repository.entriesOf(id)
        putAside(id)
        repository.deleteCar(id)
        reminders.forEach { hideReminder(it.id) }
        entries.filter { entry -> entry is Expense && entry.items.any { it.isInstallment } }.forEach { hideInstallment(it.id) }
        _fate.value = CarFate.Deleted
    }

    private fun changeCar(change: suspend () -> Unit) {
        if (_fate.value == CarFate.Deleted || _fate.value == CarFate.Working) return
        _fate.value = CarFate.Working
        viewModelScope.launch {
            try {
                change()
                _fate.compareAndSet(CarFate.Working, CarFate.Here)
            } catch (_: IOException) {
                _fate.value = CarFate.Failed("Za mało miejsca w telefonie. Nic się nie zmieniło.")
            } catch (_: SQLException) {
                _fate.value = CarFate.Failed(SAVE_FAILED)
            }
        }
    }

    private suspend fun stored(): Car? = repository.cars.first().find { it.id == id }

    private fun problem(form: CarForm): String? = when {
        form.name.isBlank() -> "Wpisz nazwę auta"
        others.any { it.equals(form.name.trim(), ignoreCase = true) } -> "Masz już auto o tej nazwie"
        OdometerInput.problem(form.odometer) != null -> OdometerInput.problem(form.odometer)
        OdometerInput.problem(form.now, required = false) != null -> OdometerInput.problem(form.now, required = false)
        form.year.isNotBlank() && form.year.trim().toIntOrNull() !in 1900..today().year + 1 -> "Popraw rok produkcji"
        form.tank.isNotBlank() && (Numbers.parse(form.tank, 3) ?: 0) == 0L -> "Popraw pojemność baku"
        else -> null
    }
}
