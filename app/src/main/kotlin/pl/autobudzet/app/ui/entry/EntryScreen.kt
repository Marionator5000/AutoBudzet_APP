package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.ui.theme.Pills
import pl.autobudzet.app.ui.theme.Question
import java.time.LocalDate

enum class EntryKind(val label: String) { REFUEL("Tankowanie"), EXPENSE("Wydatek"), SERVICE("Serwis") }

/**
 * Każdy rodzaj ma własny formularz, więc przełączanie niczego nie gubi.
 * Nowy wpis ([onDelete] puste) albo poprawianie istniejącego; rodzaju istniejącego wpisu nie da się zmienić.
 */
@Composable
fun EntryScreen(
    startKind: EntryKind,
    model: @Composable (EntryKind) -> FormViewModel<*>,
    onLeave: () -> Unit,
    onDelete: (() -> Unit)?,
    today: LocalDate = LocalDate.now(),
) {
    var kind by rememberSaveable { mutableStateOf(startKind) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val isNew = onDelete == null
    val title = if (isNew) "Nowy wpis" else kind.label
    val askDelete = if (isNew) null else ({ deleting = true })
    val header = @Composable {
        if (isNew) Pills(EntryKind.entries, kind, EntryKind::label, { kind = it }, Modifier.padding(start = 12.dp, top = 6.dp, end = 12.dp))
    }

    @Composable
    fun form(ready: Boolean, changed: Boolean, problem: String?, save: EntrySaveState, onSave: () -> Unit, fields: @Composable () -> Unit) {
        LaunchedEffect(save) { if (save == EntrySaveState.Saved) onLeave() }
        val message = if (save == EntrySaveState.Failed) SAVE_FAILED else problem
        FormScaffold(title, changed, message, blocked = !ready || problem != null, onLeave, onSave, askDelete, header) { if (ready) fields() }
    }

    when (val model = model(kind)) {
        is RefuelViewModel -> {
            val state by model.state.collectAsStateWithLifecycle()
            form(state.ready, state.changed, state.problem, state.save, model::save) { RefuelFields(state, today, model) }
        }
        is ExpenseViewModel -> {
            val state by model.state.collectAsStateWithLifecycle()
            form(state.ready, state.changed, state.problem, state.save, model::save) { ExpenseFields(state, today, model) }
        }
        is ServiceViewModel -> {
            val state by model.state.collectAsStateWithLifecycle()
            form(state.ready, state.changed, state.problem, state.save, model::save) { ServiceFields(state, today, model) }
        }
    }
    if (deleting && onDelete != null) {
        Question("Usunąć ten wpis?", "Zaraz po usunięciu możesz to jeszcze cofnąć.", "Usuń", "Anuluj", onYes = { deleting = false; onDelete() }) { deleting = false }
    }
}
