package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.Waiting

@Composable
fun LoanScreen(model: LoanViewModel, today: LocalDate = LocalDate.now(), onLeave: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    FormScaffold(if (state.isNew) "Raty" else "Zmień raty", state.changed, problem, !state.ready || state.problem != null, doubt = null, onLeave, model::save) {
        if (!state.ready) return@FormScaffold Waiting()
        val form = state.form
        FieldBox("Kwota raty, zł", form.amount, { v -> model.change { it.copy(amount = v) } }, keyboard = KeyboardType.Decimal, big = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FutureDateField(
                if (form.added == 0) "Pierwsza rata" else "Następna rata", form.date?.let(LocalDate::parse), today,
                { date -> model.change { it.copy(date = date?.toString()) } }, Modifier.weight(1f),
            )
            FieldBox("Liczba rat", form.count, { v -> model.change { it.copy(count = v) } }, Modifier.weight(1f), KeyboardType.Number, last = true)
        }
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
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
                Figure(summary.money, summary.moneyLabel, Modifier.weight(1f))
                Figure(summary.lastDate, "ostatnia rata", Modifier.weight(1f))
            }
            summary.notes.forEach { Text(it, Modifier.padding(top = 6.dp), color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp) }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        BigNumber(value, size = 28)
        Text(label, color = App.colors.secondary, fontSize = 14.sp)
    }
}
