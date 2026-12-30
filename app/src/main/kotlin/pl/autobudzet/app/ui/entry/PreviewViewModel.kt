package pl.autobudzet.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.CarEntries
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.History
import pl.autobudzet.core.HistoryRow
import pl.autobudzet.core.InstallmentDetails
import pl.autobudzet.core.ItemGroup
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelDetails
import pl.autobudzet.core.details
import pl.autobudzet.core.groups
import pl.autobudzet.core.installmentDetails
import pl.autobudzet.core.isLoanPayment

/** [older] i [newer] to numery sąsiednich wpisów w historii. Zależnie od rodzaju wpisu wypełnione jest [refuel], [installment] albo [groups]. */
data class Preview(
    val row: HistoryRow, val category: String, val older: Long?, val newer: Long?,
    val refuel: RefuelDetails? = null, val tankMl: Long? = null, val installment: InstallmentDetails? = null, val groups: List<ItemGroup> = emptyList(),
) {
    val entry: Entry get() = row.entry
}

/** [gone]: wpisu już nie ma, na przykład właśnie go usunięto. */
data class PreviewUiState(val preview: Preview? = null, val gone: Boolean = false)

/** Zapisany wpis do obejrzenia; strzałki przechodzą po historii w tej samej kolejności co lista. */
@OptIn(ExperimentalCoroutinesApi::class)
class PreviewViewModel(private val saved: SavedStateHandle, private val repository: EntryRepository, id: Long) : ViewModel() {
    private val shown = saved.getStateFlow(SHOWN, id)

    val state: StateFlow<PreviewUiState> = shown.flatMapLatest { id ->
        repository.currentFor(id).flatMapLatest { current ->
            if (current == null) flowOf(PreviewUiState()) else combine(repository.categories, repository.loan(current.car.id)) { categories, loan -> preview(id, current, categories, loan) }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PreviewUiState())

    private fun preview(id: Long, current: CarEntries, categories: List<Category>, loan: Loan?): PreviewUiState {
        val (car, entries) = current
        val rows = History.build(entries, categories, loan).flatMap { it.rows }
        val at = rows.indexOfFirst { it.entry.id == id }
        if (at < 0) return PreviewUiState(gone = true)
        val row = rows[at]
        val name = categories.find { it.id == (row.mainId ?: row.categoryId) }?.name.orEmpty()
        val preview = Preview(row, name, older = rows.getOrNull(at + 1)?.entry?.id, newer = rows.getOrNull(at - 1)?.entry?.id)
        return PreviewUiState(
            when (val entry = row.entry) {
                is Refuel -> preview.copy(refuel = entry.details(entries), tankMl = car.tankMl)
                is Expense -> if (entry.isLoanPayment) preview.copy(installment = entry.installmentDetails(entries, loan)) else preview.copy(groups = entry.groups(categories))
            },
        )
    }

    fun show(id: Long) {
        saved[SHOWN] = id
    }

    private companion object {
        const val SHOWN = "wpis"
    }
}
