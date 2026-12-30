package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.AmountLine
import pl.autobudzet.app.ui.entry.AmountRow
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.Fact
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Numbers

@Composable
fun LoanScreen(model: LoanViewModel, today: LocalDate = LocalDate.now(), onLeave: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    FormScaffold(if (state.isNew) "Raty" else "Zmień raty", state.changed, problem, !state.ready || state.problem != null, doubt = null, onLeave, model::save) {
        if (!state.ready) return@FormScaffold Waiting()
        val form = state.form
        AmountRow({ CategoryIcon(BuiltInCategories.PURCHASE, null) }, "Kwota raty") {
            AmountLine(form.amount, { v -> model.change { it.copy(amount = v) } }, it, remember { FocusRequester() }, error = form.amount.isNotBlank() && Numbers.parse(form.amount, 2) == null, label = "Kwota raty, zł")
        }
        FutureDateField(if (form.added == 0) "Pierwsza rata" else "Następna rata", form.date?.let(LocalDate::parse), today, { date -> model.change { it.copy(date = date?.toString()) } })
        FieldRow("Liczba rat", form.count, { v -> model.change { it.copy(count = v) } }, KeyboardType.Number, last = true)
        if (state.asks) {
            SectionTitle("Skąd inna liczba rat?")
            Choice(
                "Poprawiam pomyłkę", "Tyle rat było od początku. Odsetki w dodanych już ratach policzę od nowa, także poprawione ręcznie.", state.corrects,
                { model.change { it.copy(correction = true) } },
            )
            Choice(
                "Zmienił ją bank albo nadpłata", "Dodane już raty zostają takie, jakie są, a nowa liczba dotyczy następnych.", !state.corrects,
                { model.change { it.copy(correction = false) } },
            )
        }
        state.summary?.let { summary ->
            Column {
                Fact(summary.moneyLabel, summary.money, "zł")
                Fact("Ostatnia rata", summary.lastDate)
            }
            summary.notes.forEach { Note(it) }
        }
    }
}
