package pl.autobudzet.app.ui.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Period
import pl.autobudzet.core.Statistics
import pl.autobudzet.core.Stats
import java.time.LocalDate
import java.time.YearMonth

enum class StatsMode(val label: String) { MONTH("Miesiąc"), YEAR("Rok"), RANGE("Zakres") }

data class StatsUiState(
    val mode: StatsMode, val label: String, val period: Period, val hasNext: Boolean, val stats: Stats, val withPurchase: Boolean = false,
)

/** Wybrany okres przeżywa zamknięcie aplikacji przez system. */
class StatsViewModel(
    private val saved: SavedStateHandle,
    repository: EntryRepository,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    /** Bez [range] zakres obejmuje wszystko od pierwszego wpisu. */
    private data class Selection(val mode: StatsMode, val month: YearMonth, val range: Period?, val withPurchase: Boolean)

    private val selection = MutableStateFlow(
        Selection(
            mode = saved.get<String>(MODE)?.let(StatsMode::valueOf) ?: StatsMode.YEAR,
            month = saved.get<String>(MONTH)?.let(YearMonth::parse) ?: YearMonth.from(today()),
            range = saved.get<String>(FROM)?.let { Period(LocalDate.parse(it), LocalDate.parse(saved.get<String>(TO))) },
            withPurchase = saved.get<Boolean>(PURCHASE) ?: false,
        ),
    )

    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<StatsUiState?> = combine(repository.entries, repository.categories, selection) { entries, categories, selection ->
        val period = selection.period(entries)
        StatsUiState(
            mode = selection.mode,
            label = when (selection.mode) {
                StatsMode.MONTH -> Dates.month(selection.month)
                StatsMode.YEAR -> selection.month.year.toString()
                StatsMode.RANGE -> "${Dates.full(period.from)} – ${Dates.full(period.to)}"
            },
            period = period,
            hasNext = selection.next() != selection,
            stats = Statistics.build(entries, categories, period, today(), selection.withPurchase),
            withPurchase = selection.withPurchase,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMode(mode: StatsMode) = select { copy(mode = mode) }

    /** Czy doliczać kategorię „Zakup i finansowanie”. */
    fun setWithPurchase(on: Boolean) = select { copy(withPurchase = on) }

    fun previous() = select {
        when (mode) {
            StatsMode.MONTH -> copy(month = month.minusMonths(1))
            StatsMode.YEAR -> copy(month = month.minusYears(1))
            StatsMode.RANGE -> this
        }
    }

    fun next() = select { next() }

    fun setFrom(date: LocalDate) = select { copy(range = ordered(date, range?.to ?: today())) }

    fun setTo(date: LocalDate) = select { copy(range = ordered(range?.from ?: state.value?.period?.from ?: date, date)) }

    private fun Selection.period(entries: List<Entry>) = when (mode) {
        StatsMode.MONTH -> Period.month(month)
        StatsMode.YEAR -> Period.year(month.year)
        StatsMode.RANGE -> range ?: ordered(entries.minOfOrNull { it.date } ?: today(), today())
    }

    /** Następny okres, ale nie dalej niż bieżący. */
    private fun Selection.next(): Selection {
        val current = YearMonth.from(today())
        return when (mode) {
            StatsMode.MONTH -> if (month < current) copy(month = month.plusMonths(1)) else this
            StatsMode.YEAR -> if (month.year < current.year) copy(month = minOf(month.plusYears(1), current)) else this
            StatsMode.RANGE -> this
        }
    }

    private fun ordered(a: LocalDate, b: LocalDate) = Period(minOf(a, b), maxOf(a, b))

    private fun select(change: Selection.() -> Selection) {
        val new = selection.value.change()
        saved[MODE] = new.mode.name
        saved[MONTH] = new.month.toString()
        saved[FROM] = new.range?.from?.toString()
        saved[TO] = new.range?.to?.toString()
        saved[PURCHASE] = new.withPurchase
        selection.value = new
    }

    private companion object {
        const val MODE = "mode"
        const val MONTH = "month"
        const val FROM = "from"
        const val TO = "to"
        const val PURCHASE = "purchase"
    }
}
