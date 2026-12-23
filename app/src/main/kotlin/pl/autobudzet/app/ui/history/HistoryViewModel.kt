package pl.autobudzet.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.History
import java.time.LocalDate

class HistoryViewModel(repository: EntryRepository, today: () -> LocalDate = LocalDate::now) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<HistoryState?> = combine(repository.entries, repository.categories) { entries, categories ->
        historyState(History.build(entries, categories), today())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
