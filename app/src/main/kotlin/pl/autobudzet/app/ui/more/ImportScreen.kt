package pl.autobudzet.app.ui.more

import android.database.SQLException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.open
import pl.autobudzet.core.Category
import pl.autobudzet.core.CsvFormat
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.History
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.planImport
import pl.autobudzet.core.plural

sealed interface ImportState {
    data object Choose : ImportState
    data class Working(val text: String) : ImportState

    /** Plik jest dobry, ale nic jeszcze nie zapisano. Daty są puste, gdy wszystkie wpisy już są. */
    data class Preview(
        val plan: ImportPlan, val categories: List<Category>,
        /** Plik sprzed podziału na dwa poziomy. */
        val oldCategories: Boolean,
        /** Są już jakieś wpisy, więc jest stan, do którego można wrócić. */
        val canUndo: Boolean,
        val totalGr: Long = plan.add.sumOf { it.amountGr },
        val from: LocalDate? = plan.add.minOfOrNull { it.date }, val to: LocalDate? = plan.add.maxOfOrNull { it.date },
        /** Ile wpisów dojdzie do którego auta; puste, gdy auto jest jedno. */
        val perCar: List<Pair<String, Int>> = emptyList(),
    ) : ImportState

    data class Problems(val list: List<String>) : ImportState
    data class Done(val count: Int, val times: Int) : ImportState
}

/** [putAside] zapisuje obecny stan wskazanych aut w telefonie, żeby import dało się cofnąć. */
class ImportViewModel(
    private val repository: EntryRepository,
    private val putAside: suspend (Set<Long>) -> Unit,
    /** Po wczytaniu starego pliku warto zaproponować dokładniejsze kategorie; dostaje stały numer auta. */
    private val onOldCategories: (String) -> Unit = {},
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    private val _state = MutableStateFlow<ImportState>(ImportState.Choose)
    val state: StateFlow<ImportState> = _state

    fun open(read: suspend () -> ByteArray?) {
        _state.value = ImportState.Working("Czytam plik…")
        viewModelScope.launch { _state.value = check(read()) }
    }

    private suspend fun check(bytes: ByteArray?): ImportState {
        if (bytes == null) return problem("Nie udało się odczytać pliku.")
        if (bytes.size > MAX_CSV_BYTES) return problem("Plik jest za duży.")
        val car = repository.car.first() ?: return problem("Dodaj najpierw auto.")
        val cars = repository.cars.first()
        val entries = repository.allEntries.first()
        val categories = repository.categories.first()
        return withContext(Dispatchers.Default) {
            val result = CsvFormat.read(bytes, cars, car, today())
            when {
                result.problems.isNotEmpty() -> ImportState.Problems(result.problems)
                result.rows.isEmpty() -> problem("W pliku nie ma żadnych wpisów.")
                else -> {
                    val plan = planImport(result.rows, entries, categories)
                    val added = plan.add.groupingBy { it.carId }.eachCount()
                    ImportState.Preview(
                        plan, categories + plan.newCategories, result.oldCategories, canUndo = entries.any { it.carId in added },
                        perCar = if (cars.size > 1) cars.mapNotNull { c -> added[c.id]?.let { c.name to it } } else emptyList(),
                    )
                }
            }
        }
    }

    fun confirm() {
        val preview = _state.value as? ImportState.Preview ?: return
        val plan = preview.plan
        if (plan.add.isEmpty() && plan.times.isEmpty()) return
        _state.value = ImportState.Working("Zapisuję…")
        viewModelScope.launch {
            _state.value = try {
                val timed = repository.allEntries.first().filter { it.id in plan.times }
                putAside((plan.add + timed).map { it.carId }.toSet())
                repository.addAll(plan)
                // Stary plik nie zna nazw aut, więc wszystko trafiło do wybranego
                if (preview.oldCategories && plan.add.isNotEmpty()) repository.car.first()?.let { onOldCategories(it.uid) }
                ImportState.Done(plan.add.size, plan.times.size)
            } catch (_: IOException) {
                problem("Za mało miejsca w telefonie.")
            } catch (_: SQLException) {
                problem("Nie udało się dodać wpisów. Twoje wpisy się nie zmieniły.")
            }
        }
    }

    fun noFiles() {
        _state.value = problem(NO_FILES)
    }

    private fun problem(text: String) = ImportState.Problems(listOf(text))
}

@Composable
fun ImportScreen(model: ImportViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.open { resolver.readCsv(uri) }
    }
    // Menedżery plików różnie nazywają typ CSV, więc wybór nie jest zawężony
    val pick = { if (!picker.open(arrayOf("*/*"))) model.noFiles() }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Wczytaj z pliku CSV", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN, vertical = 8.dp), Arrangement.spacedBy(14.dp),
        ) {
            when (val now = state) {
                ImportState.Choose -> {
                    Message("Wybierz plik zapisany przez AutoBudżet. Zanim cokolwiek dodam, pokażę, co jest w środku.")
                    PillButton("Wybierz plik", pick, Modifier.fillMaxWidth())
                }
                is ImportState.Working -> Message(now.text)
                is ImportState.Preview -> Preview(now, model::confirm, pick)
                is ImportState.Problems -> {
                    Message(if (now.list.size == 1) now.list.single() else "W pliku są błędy, więc niczego nie dodałem.")
                    if (now.list.size > 1) Text(now.list.take(SHOWN).joinToString("\n"), color = App.colors.ink, fontSize = 17.sp, lineHeight = 23.sp)
                    if (now.list.size > SHOWN) Message("i jeszcze ${now.list.size - SHOWN}")
                    PillButton("Wybierz inny plik", pick, Modifier.fillMaxWidth(), primary = false)
                }
                is ImportState.Done -> {
                    val done = listOfNotNull(
                        "Dodano ${entries(now.count)}.".takeIf { now.count > 0 }, "Uzupełniono godzinę w ${inEntries(now.times)}.".takeIf { now.times > 0 },
                    )
                    Message("Gotowe. ${done.joinToString(" ")}")
                    PillButton("Przejdź do historii", onDone, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private const val SHOWN = 20

@Composable
private fun Preview(preview: ImportState.Preview, onConfirm: () -> Unit, onPick: () -> Unit) {
    val plan = preview.plan
    val hours = "Uzupełnię godzinę w ${inEntries(plan.times.size)}, które już są w aplikacji."
    if (plan.add.isEmpty()) {
        Message("Wszystkie wpisy z tego pliku już są w aplikacji.")
        if (plan.times.isNotEmpty()) {
            Message(hours)
            PillButton("Uzupełnij godziny", onConfirm, Modifier.fillMaxWidth())
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BigNumber("${Numbers.money(preview.totalGr)} zł", size = 52)
            Message("Razem ${entries(plan.add.size)}, od ${Dates.full(preview.from!!)} do ${Dates.full(preview.to!!)}.")
        }
        if (preview.perCar.isNotEmpty()) Message(preview.perCar.joinToString(", ", postfix = ".") { (name, count) -> "$name: ${entries(count)}" })
        if (plan.times.isNotEmpty()) Message(hours)
        if (plan.newCategories.isNotEmpty()) Message("Nowe podkategorie: ${plan.newCategories.joinToString { it.name }}.")
        PillButton("Dodaj ${entries(plan.add.size)}", onConfirm, Modifier.fillMaxWidth())
        if (preview.canUndo) Message("Obecny stan odłożę w telefonie. Wrócisz do niego przez „Więcej” → „Odtwórz”.")
    }
    PillButton("Wybierz inny plik", onPick, Modifier.fillMaxWidth(), primary = false)
    if (plan.similar.isNotEmpty()) {
        Rows("Sprawdź przed dodaniem. Podobne wpisy już są, z tą samą datą i kwotą, ale z innym przebiegiem lub kategorią:", plan.similar, preview.categories)
    }
    if (plan.skipped.isNotEmpty()) Rows("Pominę ${entries(plan.skipped.size)}, bo już są w aplikacji:", plan.skipped, preview.categories)
}

@Composable
private fun Rows(title: String, rows: List<Entry>, categories: List<Category>) {
    Message(title)
    Text(rows.take(SHOWN).joinToString("\n") { describe(it, categories) }, color = App.colors.ink, fontSize = 17.sp, lineHeight = 23.sp)
    if (rows.size > SHOWN) Message("i jeszcze ${rows.size - SHOWN}")
}

/** „21.12.2026, Tankowanie, 268,13 zł” */
private fun describe(entry: Entry, categories: List<Category>) =
    "${Dates.full(entry.date)}, ${History.title(entry, categories.associateBy { it.id })}, ${Numbers.money(entry.amountGr)} zł"

private fun entries(count: Int) = plural(count, "wpis", "wpisy", "wpisów")

private fun inEntries(count: Int) = plural(count, "wpisie", "wpisach", "wpisach")

@Composable
private fun Message(text: String) = Text(text, color = App.colors.secondary, fontSize = 17.sp, lineHeight = 23.sp)
