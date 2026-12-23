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
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.BackupPolicy
import pl.autobudzet.core.History
import pl.autobudzet.core.reviewCategories
import java.time.Instant
import java.time.LocalDate

class HistoryViewModel(
    repository: EntryRepository,
    settings: SettingsStore,
    today: () -> LocalDate = LocalDate::now,
    now: () -> Instant = Instant::now,
) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<HistoryState?> = combine(repository.entries, repository.categories, settings.changes) { entries, categories, _ ->
        historyState(History.build(entries, categories), today())
            .copy(
                notice = BackupPolicy.notice(entries.size, settings.lastBackupAt, settings.dirtySince, now()),
                toReview = if (settings.reviewCategories) reviewCategories(entries, categories).distinctBy { it.entry.id }.size else 0,
            )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
