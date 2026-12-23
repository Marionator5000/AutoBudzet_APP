package pl.autobudzet.app.ui.more

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Numbers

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
)

data class CarUiState(
    val form: CarForm = CarForm(),
    val ready: Boolean = false,
    val changed: Boolean = false,
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
)

/** Bez [id] zakłada nowe auto. */
class CarViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val id: Long?,
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<CarForm>(saved, CarForm.serializer()) {
    private var others = emptyList<String>()

    val state: StateFlow<CarUiState> = combine(form, repository.cars, saving) { form, cars, saving ->
        others = cars.filter { it.id != id }.map { it.name }
        if (form == null) CarUiState() else CarUiState(form, true, isChanged(form), problem(form), saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CarUiState())

    init {
        start {
            stored()?.run {
                CarForm(
                    name, fuel, startOdometerKm.toString(), make.orEmpty(), model.orEmpty(), year?.toString().orEmpty(),
                    plate.orEmpty(), vin.orEmpty(), tankMl?.let(Numbers::price).orEmpty(),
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
        )
        submit {
            val before = stored() ?: Car(0, "", form.fuel, 0, uid = UUID.randomUUID().toString())
            repository.saveCar(before.filled())
        }
    }

    private suspend fun stored(): Car? = id?.let { repository.cars.first().find { car -> car.id == it } }

    private fun problem(form: CarForm): String? = when {
        form.name.isBlank() -> "Wpisz nazwę auta"
        others.any { it.equals(form.name.trim(), ignoreCase = true) } -> "Masz już auto o tej nazwie"
        OdometerInput.problem(form.odometer) != null -> OdometerInput.problem(form.odometer)
        form.year.isNotBlank() && form.year.trim().toIntOrNull() !in 1900..today().year + 1 -> "Popraw rok produkcji"
        form.tank.isNotBlank() && (Numbers.parse(form.tank, 3) ?: 0) == 0L -> "Popraw pojemność baku"
        else -> null
    }
}
