package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Frequent
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem
import java.time.LocalDate

@Serializable
data class ItemForm(val name: String = "", val amount: String = "") {
    val isBlank get() = name.isBlank() && amount.isBlank()
    val amountGr get() = Numbers.parse(amount, 2)
}

@Serializable
data class ServiceForm(
    val date: String,
    val odometer: String = "",
    val workshop: String = "",
    val items: List<ItemForm> = listOf(ItemForm()),
)

data class ServiceUiState(
    val form: ServiceForm,
    val ready: Boolean = false,
    val changed: Boolean = false,
    val odometerHint: String? = null,
    val odometerNotice: OdometerNotice? = null,
    /** Pozycje do dotknięcia zamiast wpisywania, bez już dodanych. */
    val suggestions: List<String> = emptyList(),
    val total: String = "0,00",
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
) {
    val canSave get() = ready && problem == null
}

interface ServiceInput {
    fun setDate(date: LocalDate)
    fun setOdometer(text: String)
    fun setWorkshop(text: String)
    fun setItem(index: Int, name: String, amount: String)
    fun addItem()
    fun pickItem(name: String)
    fun removeItem(index: Int)
}

class ServiceViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val entryId: Long?,
    /** Pozycja, od której zaczyna się nowy wpis, na przykład z terminu. */
    private val presetItem: String? = null,
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<ServiceForm>(saved, ServiceForm.serializer()), ServiceInput {
    val state: StateFlow<ServiceUiState> = combine(form, repository.entries, repository.car, saving) { form, entries, car, saving ->
        if (form == null) return@combine ServiceUiState(ServiceForm(today().toString()))
        val date = LocalDate.parse(form.date)
        val km = OdometerInput.parse(form.odometer)
        ServiceUiState(
            form = form, ready = true, changed = isChanged(form),
            odometerHint = OdometerInput.hint(km, date, entryId, entries), odometerNotice = OdometerInput.notice(km, date, entryId, entries, car),
            suggestions = Frequent.serviceItems(entries).filter { name -> form.items.none { it.name.trim().equals(name, ignoreCase = true) } },
            total = Numbers.money(form.items.sumOf { it.amountGr ?: 0 }), problem = problem(form), save = saving,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ServiceUiState(ServiceForm(today().toString())))

    init {
        start {
            val service = entryId?.let { id -> repository.entries.first().find { it.id == id } } as? Service
            service?.run {
                ServiceForm(date.toString(), odometerKm.toString(), workshop.orEmpty(), items.map { ItemForm(it.name, Numbers.money(it.amountGr)) })
            } ?: ServiceForm(today().toString(), items = listOf(ItemForm(presetItem.orEmpty())))
        }
    }

    override fun setDate(date: LocalDate) = edit { it.copy(date = date.toString()) }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setWorkshop(text: String) = edit { it.copy(workshop = text) }

    override fun setItem(index: Int, name: String, amount: String) =
        edit { form -> form.copy(items = form.items.mapIndexed { i, item -> if (i == index) ItemForm(name, amount) else item }) }

    override fun addItem() = edit { it.copy(items = it.items + ItemForm()) }

    override fun pickItem(name: String) = edit { form ->
        val empty = form.items.indexOfFirst { it.isBlank }
        val items = if (empty < 0) form.items + ItemForm(name) else form.items.mapIndexed { i, item -> if (i == empty) ItemForm(name) else item }
        form.copy(items = items)
    }

    override fun removeItem(index: Int) =
        edit { form -> form.copy(items = form.items.filterIndexed { i, _ -> i != index }.ifEmpty { listOf(ItemForm()) }) }

    fun save() {
        val form = currentForm ?: return
        if (problem(form) != null) return
        val service = Service(
            id = entryId ?: 0, carId = CAR_ID, date = LocalDate.parse(form.date), odometerKm = OdometerInput.parse(form.odometer)!!,
            workshop = form.workshop.trim().ifEmpty { null },
            items = form.items.filterNot { it.isBlank }.map { ServiceItem(it.name.trim(), it.amountGr!!) },
        )
        submit { repository.save(service) }
    }

    private fun problem(form: ServiceForm): String? {
        OdometerInput.problem(form.odometer)?.let { return it }
        val items = form.items.filterNot { it.isBlank }
        if (items.isEmpty()) return "Dodaj co najmniej jedną pozycję z nazwą i kwotą"
        return items.firstNotNullOfOrNull { item ->
            when {
                item.name.isBlank() -> "Wpisz nazwę pozycji za ${item.amount.trim()} zł"
                item.amount.isBlank() -> "Wpisz kwotę pozycji „${item.name.trim()}”"
                item.amountGr == null -> "Popraw kwotę pozycji „${item.name.trim()}”"
                else -> null
            }
        }
    }
}
