package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.scan.Scan
import pl.autobudzet.app.ui.scan.ScanScreen
import pl.autobudzet.app.ui.scan.TextCamera
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.ReceiptReader

enum class EntryKind(val label: String) { REFUEL("Tankowanie"), EXPENSE("Wydatek") }

/** Nowy wpis ([onDelete] puste) albo zapisany, bez aparatu i podpowiedzi; rodzaj wybiera się przed otwarciem. */
@Composable
fun EntryScreen(
    kind: EntryKind, model: FormViewModel<*>, camera: TextCamera, onLeave: () -> Unit, onDelete: (() -> Unit)?, today: LocalDate = LocalDate.now(),
    /** Nowy wydatek zaczyna się od listy prac z faktury. */
    jobs: Boolean = false,
) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var listing by rememberSaveable { mutableStateOf(jobs) }
    var scan by remember { mutableStateOf<Scan?>(null) }
    // Zostaje także wtedy, gdy formularz ustępuje miejsca liście kategorii
    val scroll = rememberScrollState()
    // Nowy wpis zaczyna się od kwoty, z klawiaturą; tylko raz, a nie po powrocie z aparatu albo listy kategorii
    val amount = remember { FocusRequester() }
    var started by rememberSaveable { mutableStateOf(onDelete != null) }
    val unsaved by model.unsaved.collectAsStateWithLifecycle()

    @Composable
    fun form(ready: Boolean, problem: String?, notice: OdometerNotice?, save: EntrySaveState, onSave: () -> Unit, onScan: () -> Unit, title: String = kind.label, fields: @Composable () -> Unit) {
        LaunchedEffect(save) { if (save == EntrySaveState.Saved) onLeave() }
        val message = if (save == EntrySaveState.Failed) SAVE_FAILED else problem
        FormScaffold(title, unsaved, message, !ready || problem != null, notice?.takeIf { it.suspicious }?.text, onLeave, onSave, onDelete?.let { { deleting = true } }, onScan.takeIf { ready && onDelete == null }, scroll) {
            if (!ready) return@FormScaffold
            fields()
            LaunchedEffect(Unit) {
                if (!started) amount.requestFocus()
                started = true
            }
        }
    }

    when (model) {
        is RefuelViewModel -> {
            val state by model.state.collectAsStateWithLifecycle()
            val reading = scan
            if (reading != null) {
                ScanScreen(reading, camera, state.lastKm) { scan = null }
            } else {
                val start = {
                    val receipts = ReceiptReader(today, state.stations)
                    scan = Scan(state.lastKm, receipts, onKm = { model.fill(it, null) }, onReceipt = { model.fill(null, it) }, onEnd = { scan = null })
                }
                form(state.ready, state.problem, state.odometerNotice, state.save, model::save, start) { RefuelFields(state, today, model, amount) }
            }
        }
        is ExpenseViewModel -> {
            val state by model.state.collectAsStateWithLifecycle()
            val reading = scan
            if (reading != null) {
                ScanScreen(reading, camera, state.lastKm) { scan = null }
            } else if (listing) {
                if (!state.ready) return
                // Kto niczego jeszcze nie zaznaczył, wraca tam, skąd przyszedł
                val back = { if (state.form.items.all { it.isBlank }) onLeave() else listing = false }
                JobsPicker(state.form.items, state.categories, state.suggester, back) { model.setJobs(it); listing = false }
            } else if (picking) {
                val close = { picking = false }
                CategoryPicker(
                    state.categories, state.suggester, state.form.items[state.form.open].categoryId, onPick = { id, text -> model.setCategory(id, text); close() },
                    onAdd = { name, parent -> model.addCategory(name, parent); close() }, onBack = close,
                )
            } else {
                val start = {
                    scan = Scan(state.lastKm, receipts = null, onKm = { model.setOdometer(it.toString()) }, onReceipt = {}, onEnd = { scan = null })
                }
                form(state.ready, state.problem, state.odometerNotice, state.save, model::save, start, state.installment ?: state.title) { ExpenseFields(state, today, model, amount, onJobs = { listing = true }) { picking = true } }
            }
        }
    }
    if (deleting && onDelete != null) {
        Question("Usunąć ten wpis?", "Zaraz po usunięciu możesz to jeszcze cofnąć.", "Usuń", "Anuluj", onYes = { deleting = false; onDelete() }) { deleting = false }
    }
}
