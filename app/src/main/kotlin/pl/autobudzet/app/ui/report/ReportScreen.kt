package pl.autobudzet.app.ui.report

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.report.sendReport
import pl.autobudzet.app.report.viewReport
import pl.autobudzet.app.ui.CarBar
import pl.autobudzet.app.ui.CarLine
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.SwitchRow
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.app.ui.theme.open
import pl.autobudzet.core.ReportChoice
import pl.autobudzet.core.SaleReport
import pl.autobudzet.core.plural
import pl.autobudzet.core.saleReport

/** [works] i [refuels] to liczba wpisów, które mogą trafić do raportu, a [ids], [places] i [notes] mówią, czy w ogóle jest co pokazać. */
data class ReportUiState(val works: Int, val refuels: Int, val costs: Boolean, val ids: Boolean, val places: Boolean, val notes: Boolean)

/** [write] zapisuje raport do pliku; null znaczy, że się nie udało. */
class ReportViewModel(private val saved: SavedStateHandle, private val repository: EntryRepository, private val write: suspend (SaleReport) -> Uri?, private val today: () -> LocalDate = LocalDate::now) : ViewModel() {
    private val _choice = MutableStateFlow(saved.get<BooleanArray>(CHOICE)?.let(::unpack) ?: ReportChoice())
    val choice: StateFlow<ReportChoice> = _choice

    /** Plik się tworzy, więc przyciski czekają. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem

    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<ReportUiState?> = combine(repository.car, repository.allEntries, repository.categories) { car, all, categories ->
        car?.let {
            val everything = ReportChoice(ids = true, places = true, notes = true)
            fun report(choice: ReportChoice) = saleReport(it, all.filter { entry -> entry.carId == it.id }, categories, emptyList(), choice, today())
            val whole = report(everything)
            ReportUiState(
                whole.works.size, whole.fuel?.figures?.first()?.value?.toInt() ?: 0, whole.costs != null, whole.ids.isNotEmpty(), whole.works.any { work -> work.place != null }, whole.works != report(everything.copy(notes = false)).works,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun choose(change: ReportChoice.() -> ReportChoice) {
        _choice.value = _choice.value.change().also { saved[CHOICE] = it.pack() }
        _problem.value = null
    }

    /** [use] dostaje gotowy plik i mówi, czy telefon miał go czym otworzyć. */
    fun make(use: (Uri) -> Boolean) {
        if (_busy.value) return
        _busy.value = true
        _problem.value = null
        viewModelScope.launch {
            val file = repository.car.first()?.let { car ->
                val entries = repository.allEntries.first().filter { it.carId == car.id }
                val reminders = repository.allReminders.first().filter { it.carId == car.id }
                val categories = repository.categories.first()
                write(withContext(Dispatchers.Default) { saleReport(car, entries, categories, reminders, choice.value, today()) })
            }
            _busy.value = false
            _problem.value = if (file == null) "Nie udało się zapisać raportu. Sprawdź, czy w telefonie jest wolne miejsce." else if (use(file)) null else "Telefon nie ma aplikacji do plików PDF. Użyj „Wyślij PDF” i zapisz raport na Dysku."
        }
    }

    private companion object {
        const val CHOICE = "choice"
        fun ReportChoice.pack() = booleanArrayOf(works, costs, fuel, amounts, ids, places, notes)
        fun unpack(on: BooleanArray) = ReportChoice(on[0], on[1], on[2], on[3], on[4], on[5], on[6])
    }
}

/** Wybór, co kupujący ma zobaczyć. Za każdym razem zaczyna się od tego, co można pokazać każdemu. */
@Composable
fun ReportScreen(car: CarLine?, model: ReportViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val choice by model.choice.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val problem by model.problem.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(App.colors.background)) {
        CarBar(car)
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            ScreenTitle("Raport do sprzedaży", onBack)
            val has = state ?: return@Column Waiting()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN)) {
                Note("Plik PDF dla kupującego: co i kiedy było robione, przebieg w czasie i koszty jazdy.")
                Column(Modifier.padding(top = 8.dp)) {
                    SectionTitle("W raporcie")
                    SwitchRow("Serwis, opony i przeglądy", if (has.works == 0) "Nie ma jeszcze takich wpisów" else plural(has.works, "wpis", "wpisy", "wpisów") + " z datą i przebiegiem", choice.works && has.works > 0, has.works > 0) { on -> model.choose { copy(works = on) } }
                    SwitchRow("Koszty jazdy", "Tabele i wykresy, bez zakupu auta", choice.costs && has.costs, has.costs) { on -> model.choose { copy(costs = on) } }
                    SwitchRow("Spalanie", if (has.refuels == 0) "Potrzebne są dwa tankowania do pełna" else "Z ostatniego roku: " + plural(has.refuels, "tankowanie", "tankowania", "tankowań"), choice.fuel && has.refuels > 0, has.refuels > 0) { on -> model.choose { copy(fuel = on) } }
                    val works = choice.works && has.works > 0
                    SwitchRow("Kwoty przy naprawach", "Przy każdej pracy; sumy lat są w kosztach jazdy", choice.amounts && works, works) { on -> model.choose { copy(amounts = on) } }
                }
                Column(Modifier.padding(top = 14.dp)) {
                    SectionTitle("Tylko gdy chcesz")
                    SwitchRow("Rejestracja i VIN", if (has.ids) "Kupujący sprawdzi nimi historię auta" else "Najpierw wpisz je w „Danych auta”", choice.ids && has.ids, has.ids) { on -> model.choose { copy(ids = on) } }
                    val (places, notes) = (choice.works && has.places) to (choice.works && has.notes)
                    SwitchRow("Warsztaty i miejsca", "Gdzie była robiona naprawa", choice.places && places, places) { on -> model.choose { copy(places = on) } }
                    SwitchRow("Notatki przy wpisach", "Na przykład, co dokładnie naprawiono", choice.notes && notes, notes) { on -> model.choose { copy(notes = on) } }
                }
                Box(Modifier.padding(top = 14.dp, bottom = 8.dp)) { Note("Cena zakupu, kredyt i raty nigdy nie trafiają do raportu.") }
            }
            Column(Modifier.padding(start = MARGIN, end = MARGIN, top = 10.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
                problem?.let { Note(it, App.colors.danger) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Zobacz", { model.make { context.open(viewReport(it)) } }, Modifier.weight(1f), primary = false, enabled = !busy, minHeight = 62.dp)
                    PillButton(if (busy) "Tworzę plik…" else "Wyślij PDF", { model.make { context.open(sendReport(it)) } }, Modifier.weight(2f), enabled = !busy, minHeight = 62.dp)
                }
            }
        }
    }
}
