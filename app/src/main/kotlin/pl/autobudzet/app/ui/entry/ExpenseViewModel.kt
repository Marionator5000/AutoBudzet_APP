package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Category
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Frequent
import pl.autobudzet.core.Numbers
import java.time.LocalDate

@Serializable
data class ExpenseForm(
    val date: String,
    val amount: String = "",
    val categoryId: Long? = null,
    val odometer: String = "",
    val description: String = "",
)

data class ExpenseUiState(
    val form: ExpenseForm,
    val ready: Boolean = false,
    val changed: Boolean = false,
    val categories: List<Category> = emptyList(),
    val categoryProblem: String? = null,
    val odometerHint: String? = null,
    val odometerNotice: OdometerNotice? = null,
    /** Opisy użyte wcześniej w wybranej kategorii. */
    val descriptions: List<String> = emptyList(),
    val problem: String? = null,
    val save: EntrySaveState = EntrySaveState.Editing,
) {
    val canSave get() = ready && problem == null
}

interface ExpenseInput {
    fun setDate(date: LocalDate)
    fun setAmount(text: String)
    fun setCategory(id: Long)
    fun addCategory(name: String)
    fun setOdometer(text: String)
    fun setDescription(text: String)
}

class ExpenseViewModel(
    saved: SavedStateHandle,
    private val repository: EntryRepository,
    private val entryId: Long?,
    private val presetCategory: Long? = null,
    private val today: () -> LocalDate = LocalDate::now,
) : FormViewModel<ExpenseForm>(saved, ExpenseForm.serializer()), ExpenseInput {
    private val categoryProblem = MutableStateFlow<String?>(null)

    val state: StateFlow<ExpenseUiState> = combine(
        form, combine(repository.entries, repository.car, ::Pair), repository.categories, categoryProblem, saving,
    ) { form, (entries, car), categories, categoryProblem, saving ->
        if (form == null) return@combine ExpenseUiState(ExpenseForm(today().toString()))
        ExpenseUiState(
            form = form, ready = true, changed = isChanged(form), categories = categories, categoryProblem = categoryProblem,
            odometerHint = OdometerInput.hint(OdometerInput.parse(form.odometer), LocalDate.parse(form.date), entryId, entries),
            odometerNotice = OdometerInput.notice(OdometerInput.parse(form.odometer), LocalDate.parse(form.date), entryId, entries, car),
            descriptions = form.categoryId?.let { Frequent.descriptions(entries, it) }.orEmpty(),
            problem = problem(form), save = saving,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ExpenseUiState(ExpenseForm(today().toString())))

    init {
        start {
            val expense = entryId?.let { id -> repository.entries.first().find { it.id == id } } as? Expense
            expense?.run { ExpenseForm(date.toString(), Numbers.money(amountGr), categoryId, odometerKm?.toString().orEmpty(), description.orEmpty()) }
                ?: ExpenseForm(today().toString(), categoryId = presetCategory)
        }
    }

    override fun setDate(date: LocalDate) = edit { it.copy(date = date.toString()) }

    override fun setAmount(text: String) = edit { it.copy(amount = text) }

    override fun setCategory(id: Long) = edit { it.copy(categoryId = id) }

    override fun setOdometer(text: String) = edit { it.copy(odometer = text) }

    override fun setDescription(text: String) = edit { it.copy(description = text) }

    override fun addCategory(name: String) {
        viewModelScope.launch {
            val added = repository.addCategory(name)
            categoryProblem.value = if (added == null) "Taka kategoria już jest" else null
            if (added != null) setCategory(added.id)
        }
    }

    fun save() {
        val form = currentForm ?: return
        if (problem(form) != null) return
        val expense = Expense(
            id = entryId ?: 0, carId = CAR_ID, date = LocalDate.parse(form.date), odometerKm = OdometerInput.parse(form.odometer),
            amountGr = Numbers.parse(form.amount, 2)!!, categoryId = form.categoryId!!, description = form.description.trim().ifEmpty { null },
        )
        submit { repository.save(expense) }
    }

    private fun problem(form: ExpenseForm): String? {
        val amount = Numbers.parse(form.amount, 2)
        return when {
            form.amount.isBlank() -> "Wpisz kwotę"
            amount == null -> "Popraw liczbę w polu „Kwota”"
            amount == 0L -> "Kwota musi być większa od zera"
            form.categoryId == null -> "Wybierz kategorię"
            else -> OdometerInput.problem(form.odometer, required = false)
        }
    }
}
