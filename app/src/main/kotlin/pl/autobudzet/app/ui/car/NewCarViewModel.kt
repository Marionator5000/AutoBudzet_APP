package pl.autobudzet.app.ui.car

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormViewModel
import pl.autobudzet.app.ui.entry.OdometerInput
import pl.autobudzet.core.Car
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Reading

/** Trzy kroki: jakie auto, przebieg, zakup. */
@Serializable
data class NewCarForm(
    val step: Int = 1,
    val name: String = "", val make: String = "", val model: String = "", val year: String = "", val plate: String = "",
    val fuel: FuelType = FuelType.BENZYNA,
    val start: String = "", val now: String = "",
    val purchase: PurchaseForm = PurchaseForm(),
)

data class NewCarUiState(
    val form: NewCarForm = NewCarForm(), val ready: Boolean = false, val changed: Boolean = false,
    /** Czego brakuje w bieżącym kroku. */
    val problem: String? = null,
    /** Raty zapłacone przed dodaniem auta. */
    val paid: List<PaidRow> = emptyList(), val nextGr: Long? = null, val nextDate: LocalDate? = null, val save: EntrySaveState = EntrySaveState.Editing,
)

class NewCarViewModel(saved: SavedStateHandle, private val repository: EntryRepository, private val today: () -> LocalDate = LocalDate::now) :
    FormViewModel<NewCarForm>(saved, NewCarForm.serializer()) {
    private var others = emptyList<String>()

    val state: StateFlow<NewCarUiState> = combine(form, repository.cars, saving) { form, cars, saving ->
        others = cars.map { it.name }
        if (form == null) return@combine NewCarUiState()
        val math = math(form)
        NewCarUiState(form, true, isChanged(form), problem(form, form.step), math.rows, if (math.rows.isEmpty()) null else math.nextGr, math.nextDate, saving)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, NewCarUiState())

    init {
        start { NewCarForm() }
    }

    fun change(change: (NewCarForm) -> NewCarForm) = edit(change)

    fun changePurchase(change: (PurchaseForm) -> PurchaseForm) = edit { it.copy(purchase = change(it.purchase)) }

    /** Następny krok, a po ostatnim zapis. */
    fun next() {
        val form = currentForm ?: return
        if (problem(form, form.step) != null) return
        if (form.step < STEPS || form.step == STEPS && math(form).toReview) edit { it.copy(step = it.step + 1) } else save(form)
    }

    fun back() = edit { it.copy(step = (it.step - 1).coerceAtLeast(1)) }

    private fun save(form: NewCarForm) {
        if ((1..STEPS).any { problem(form, it) != null }) return
        fun String.orNull() = trim().ifEmpty { null }
        val start = OdometerInput.parse(form.start)!!
        val result = math(form).result(start)
        val car = Car(
            id = 0, name = form.name.trim(), fuel = form.fuel, startOdometerKm = start, make = form.make.orNull(), model = form.model.orNull(),
            year = form.year.orNull()?.toInt(), plate = form.plate.orNull()?.uppercase(), uid = UUID.randomUUID().toString(),
            now = OdometerInput.parse(form.now)?.let { Reading(it, today()) }, bought = result.bought,
        )
        submit { repository.savePurchase(car, result.payments, result.loan, result.divide, today(), result.reviewed) }
    }

    private fun problem(form: NewCarForm, step: Int): String? = when (step) {
        1 -> when {
            form.name.isBlank() -> "Wpisz nazwę auta"
            others.any { it.equals(form.name.trim(), ignoreCase = true) } -> "Masz już auto o tej nazwie"
            form.year.isNotBlank() && form.year.trim().toIntOrNull() !in 1900..today().year + 1 -> "Popraw rok produkcji"
            else -> null
        }
        2 -> OdometerInput.problem(form.start) ?: OdometerInput.problem(form.now, required = false)
            ?: "Teraz nie może być mniej niż na początku".takeIf { (OdometerInput.parse(form.now) ?: Int.MAX_VALUE) < OdometerInput.parse(form.start)!! }
        else -> math(form).problem
    }

    private fun math(form: NewCarForm) = PurchaseMath(form.purchase, KnownPurchase(today()))

    companion object {
        const val STEPS = 3

        /** Dodatkowy krok: lista zapłaconych rat. */
        const val REVIEW = 4
    }
}
