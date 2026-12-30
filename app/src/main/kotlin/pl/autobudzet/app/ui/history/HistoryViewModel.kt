package pl.autobudzet.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.data.Snapshot
import pl.autobudzet.app.ui.days
import pl.autobudzet.core.BackupPolicy
import pl.autobudzet.core.reviewCategories

class HistoryViewModel(
    repository: EntryRepository,
    settings: SettingsStore,
    today: () -> LocalDate = LocalDate::now,
    now: () -> Instant = Instant::now,
) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<HistoryState?> = combine(
        repository.current, repository.categories, repository.reminders, repository.loan, days(today).combine(settings.changes) { day, _ -> day },
    ) { current, categories, reminders, loan, day ->
        val (car, entries) = current ?: return@combine null
        val backup = settings.of(car.uid)
        val hasData = Snapshot(car, categories, entries, reminders, loan).hasData
        historyState(entries, categories, day, loan)
            .copy(
                carId = car.id,
                notice = BackupPolicy.notice(hasData, backup.lastBackupAt, backup.dirtySince, now()),
                toReview = if (backup.reviewCategories) reviewCategories(entries, categories).distinctBy { it.entry.id }.size else 0,
            )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
