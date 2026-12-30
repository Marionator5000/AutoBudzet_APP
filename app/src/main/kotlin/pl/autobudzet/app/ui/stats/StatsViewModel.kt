package pl.autobudzet.app.ui.stats

import android.database.sqlite.SQLiteException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.days
import pl.autobudzet.core.Car
import pl.autobudzet.core.CarLife
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.OdometerHistory
import pl.autobudzet.core.Period
import pl.autobudzet.core.Statistics
import pl.autobudzet.core.Stats
import pl.autobudzet.core.Worth
import pl.autobudzet.core.YearCompare
import pl.autobudzet.core.carLife
import pl.autobudzet.core.odometerHistory

enum class StatsMode(val label: String) { MONTH("Miesiąc"), YEAR("Rok"), RANGE("Zakres") }

/** Auto do zaznaczenia; [stats] i [chart] ma tylko zaznaczone, patrz [StatsUiState]. */
data class StatsCar(val id: Long, val name: String, val stats: Stats?, val chart: Stats? = stats, val life: CarLife? = null)

/** To, co o aucie liczy się od początku, a nie z wybranego okresu. */
private class SinceStart(val life: CarLife?, val odometer: OdometerHistory?)

/**
 * [stats] obejmuje wszystkie zaznaczone auta. [cars] jest puste, gdy auto jest jedno i nie ma czego zaznaczać.
 * [life], [odometer], [carId], [tankMl] i [former] są o jednym zaznaczonym aucie, a przy kilku są puste.
 * [chart] i [chartPeriod] są do wykresów: jeden miesiąc widać w nich na tle dwunastu, a poza tym to samo co w [stats].
 */
data class StatsUiState(
    val mode: StatsMode, val label: String, val period: Period, val hasNext: Boolean, val stats: Stats, val withPurchase: Boolean = false,
    val cars: List<StatsCar> = emptyList(), val chart: Stats = stats, val chartPeriod: Period = period, val compare: YearCompare? = null,
    val life: CarLife? = null, val carId: Long? = null, val tankMl: Long? = null, val former: Boolean = false, val odometer: OdometerHistory? = null,
) {
    /** Wybrany miesiąc, gdy statystyki są z jednego miesiąca. */
    val month: YearMonth? get() = YearMonth.from(period.from).takeIf { mode == StatsMode.MONTH }

    val several: Boolean get() = cars.count { it.stats != null } > 1
}

/** Okres, od którego zaczynają się statystyki otwarte z podsumowania w historii: miesiąc albo cały jego rok. */
data class StatsStart(val month: YearMonth, val wholeYear: Boolean)

/** Wybrany okres przeżywa zamknięcie aplikacji przez system. */
class StatsViewModel(
    private val saved: SavedStateHandle,
    private val repository: EntryRepository,
    start: StatsStart? = null,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    /**
     * Bez [from] zakres zaczyna się od pierwszego wpisu zaznaczonych aut, a bez [to] kończy dziś. [picked] to auta zaznaczone, gdy na górze było wybrane [pickedAt];
     * po wybraniu innego auta statystyki zaczynają znowu od niego samego.
     */
    private data class Selection(
        val mode: StatsMode, val month: YearMonth, val from: LocalDate?, val to: LocalDate?, val withPurchase: Boolean, val picked: Set<Long>, val pickedAt: Long?,
    )

    private val selection = MutableStateFlow(
        Selection(
            mode = saved.get<String>(MODE)?.let(StatsMode::valueOf) ?: if (start == null || start.wholeYear) StatsMode.YEAR else StatsMode.MONTH,
            month = saved.get<String>(MONTH)?.let(YearMonth::parse) ?: start?.month ?: YearMonth.from(today()),
            from = saved.get<String>(FROM)?.let(LocalDate::parse),
            to = saved.get<String>(TO)?.let(LocalDate::parse),
            // Historia liczy też raty i zakup, a po dotknięciu jej podsumowania suma ma być ta sama
            withPurchase = saved.get<Boolean>(PURCHASE) ?: (start != null),
            picked = saved.get<LongArray>(CARS)?.toSet().orEmpty(),
            pickedAt = saved.get<Long>(CARS_AT),
        ),
    )

    /** Koszt od zakupu nie zależy od okresu, więc nie liczy się od nowa przy każdej jego zmianie. */
    private val lives = combine(
        repository.cars, repository.car, repository.allEntries.combine(repository.allLoans, ::Pair), repository.categories,
        selection.map { it.picked to it.pickedAt }.distinctUntilChanged().combine(days(today)) { picked, _ -> picked },
    ) { cars, current, (all, loans), categories, _ ->
        val on = selection.value.cars(cars, current ?: return@combine emptyMap())
        cars.filter { it.id in on }.associate { car ->
            val entries = all.filter { it.carId == car.id }
            car.id to SinceStart(carLife(car, entries, categories, loans.find { it.carId == car.id }, today()), odometerHistory(car, entries, categories))
        }
    }

    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<StatsUiState?> = combine(
        repository.cars, repository.car, repository.allEntries, repository.categories, selection.combine(days(today)) { selection, _ -> selection },
    ) { cars, current, all, categories, selection ->
        val on = selection.cars(cars, current ?: return@combine null)
        val byCar = all.groupBy { it.carId }
        val entries = on.flatMap { byCar[it].orEmpty() }
        val period = selection.period(entries)
        val chartPeriod = if (selection.mode == StatsMode.MONTH) selection.around() else period
        val former = cars.associate { it.id to it.former?.since }
        // Gdy żadnego z zaznaczonych aut już nie ma, dzień, w którym odeszło ostatnie
        val allFormer = on.map { former[it] }.takeIf { null !in it }?.maxOf { it!! }
        fun car(carId: Long, period: Period) = Statistics.build(byCar[carId].orEmpty(), categories, period, today(), selection.withPurchase, former[carId])
        fun together(period: Period) = if (on.size == 1) car(on.single(), period) else Statistics.together(entries, categories, period, today(), selection.withPurchase, allFormer)
        val stats = together(period)
        val single = cars.find { it.id == on.singleOrNull() }
        StatsUiState(
            mode = selection.mode,
            label = when (selection.mode) {
                StatsMode.MONTH -> Dates.month(selection.month)
                StatsMode.YEAR -> selection.month.year.toString()
                StatsMode.RANGE -> "${Dates.full(period.from)} – ${Dates.full(period.to)}"
            },
            period = period,
            hasNext = selection.next() != selection,
            stats = stats,
            withPurchase = selection.withPurchase,
            cars = if (cars.size == 1) emptyList() else cars.map { car ->
                val own = if (car.id in on) car(car.id, period) else null
                StatsCar(car.id, car.name, own, if (own == null || chartPeriod == period) own else car(car.id, chartPeriod))
            },
            chart = if (chartPeriod == period) stats else together(chartPeriod),
            chartPeriod = chartPeriod,
            compare = if (selection.mode != StatsMode.YEAR) null else Statistics.yearOnYear(entries, categories, selection.month.year, today(), selection.withPurchase, allFormer),
            carId = single?.id, tankMl = single?.tankMl, former = single?.former != null,
        )
    }.combine(lives) { state, lives -> state?.copy(life = lives[state.carId]?.life, odometer = lives[state.carId]?.odometer, cars = state.cars.map { it.copy(life = lives[it.id]?.life) }) }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Zaznaczenie zrobione przy innym aucie nie wraca, gdy znowu się na nie przejdzie
        viewModelScope.launch {
            repository.car.filterNotNull().collect { car -> if (selection.value.pickedAt.let { it != null && it != car.id }) select { copy(picked = emptySet(), pickedAt = null) } }
        }
    }

    fun setMode(mode: StatsMode) = select { copy(mode = mode) }

    /** Przechodzi do miesiąca dotkniętego na wykresie. */
    fun showMonth(month: YearMonth) = select { copy(mode = StatsMode.MONTH, month = minOf(month, YearMonth.from(today()))) }

    /** Czy doliczać kategorię „Zakup i finansowanie”. */
    fun setWithPurchase(on: Boolean) = select { copy(withPurchase = on) }

    /** Za ile można dziś sprzedać zaznaczone auto; null usuwa podaną wartość. [onDone] mówi, czy się zapisało. */
    fun setWorth(priceGr: Long?, onDone: (Boolean) -> Unit) {
        val carId = state.value?.carId ?: return
        viewModelScope.launch {
            onDone(
                try {
                    repository.setWorth(carId, priceGr?.let { Worth(it, today()) })
                    true
                } catch (_: SQLiteException) {
                    false
                },
            )
        }
    }

    private val toggling = Mutex()

    /** Zaznacza albo odznacza auto; ostatniego zaznaczonego nie da się odznaczyć. */
    fun toggleCar(id: Long) {
        viewModelScope.launch {
            // Szybkie dotknięcia działają w kolejności, w jakiej były
            toggling.withLock {
                val cars = repository.cars.first()
                val current = repository.car.first() ?: return@launch
                select {
                    val on = cars(cars, current)
                    copy(picked = if (id !in on) on + id else if (on.size > 1) on - id else on, pickedAt = current.id)
                }
            }
        }
    }

    fun previous() = select {
        when (mode) {
            StatsMode.MONTH -> copy(month = month.minusMonths(1))
            StatsMode.YEAR -> copy(month = month.minusYears(1))
            StatsMode.RANGE -> this
        }
    }

    fun next() = select { next() }

    fun setFrom(date: LocalDate) = select { copy(from = date) }

    fun setTo(date: LocalDate) = select { copy(to = date) }

    /** Zaznaczone auta, zawsze co najmniej jedno. */
    private fun Selection.cars(all: List<Car>, current: Car): Set<Long> =
        if (pickedAt == current.id) picked.intersect(all.map { it.id }.toSet()).ifEmpty { setOf(current.id) } else setOf(current.id)

    private fun Selection.period(entries: List<Entry>) = when (mode) {
        StatsMode.MONTH -> Period.month(month)
        StatsMode.YEAR -> Period.year(month.year)
        StatsMode.RANGE -> ordered(from ?: entries.minOfOrNull { it.date } ?: today(), to ?: today())
    }

    /** Dwanaście miesięcy na wykresie za jednym wybranym: jego rok, a gdy jeszcze trwa, ostatnie dwanaście do dziś. */
    private fun Selection.around(): Period {
        val last = minOf(YearMonth.of(month.year, 12), maxOf(YearMonth.from(today()), month))
        return Period(last.minusMonths(11).atDay(1), last.atEndOfMonth())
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
        saved[FROM] = new.from?.toString()
        saved[TO] = new.to?.toString()
        saved[PURCHASE] = new.withPurchase
        saved[CARS] = new.picked.toLongArray()
        saved[CARS_AT] = new.pickedAt
        selection.value = new
    }

    private companion object {
        const val MODE = "mode"
        const val MONTH = "month"
        const val FROM = "from"
        const val TO = "to"
        const val PURCHASE = "purchase"
        const val CARS = "cars"
        const val CARS_AT = "cars-at"
    }
}
