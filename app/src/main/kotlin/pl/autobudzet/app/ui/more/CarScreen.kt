package pl.autobudzet.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.Dates
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.plural

@Composable
fun CarScreen(model: CarViewModel, onBack: () -> Unit, onSaved: () -> Unit, onDeleted: () -> Unit, today: LocalDate = LocalDate.now()) {
    val state by model.state.collectAsStateWithLifecycle()
    val fate by model.fate.collectAsStateWithLifecycle()
    LaunchedEffect(fate) { if (fate == CarFate.Deleted) onDeleted() }
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onSaved() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    FormScaffold("Dane auta", state.changed, problem, !state.ready || state.problem != null, doubt = null, onBack, model::save) {
        if (!state.ready) return@FormScaffold
        val form = state.form
        FieldBox("Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Moje auto")
        FieldBox("Przebieg na początku, km", form.odometer, { v -> model.change { it.copy(odometer = v) } }, keyboard = KeyboardType.Number, big = true)
        form.nowDate?.let { date ->
            FieldBox("Przebieg z ${Dates.full(LocalDate.parse(date))}, km", form.now, { v -> model.change { it.copy(now = v) } }, keyboard = KeyboardType.Number)
        }
        SectionTitle("Paliwo")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FuelType.BENZYNA, FuelType.DIESEL).forEach { fuel ->
                val picked = form.fuel == fuel
                Chip(fuel.label, picked, Modifier.semantics { selected = picked }) { model.change { it.copy(fuel = fuel) } }
            }
        }
        SectionTitle("Opcjonalnie, można uzupełnić później")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox("Marka", form.make, { v -> model.change { it.copy(make = v) } }, Modifier.weight(1f))
            FieldBox("Model", form.model, { v -> model.change { it.copy(model = v) } }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox("Rok", form.year, { v -> model.change { it.copy(year = v) } }, Modifier.weight(1f), KeyboardType.Number)
            FieldBox("Rejestracja", form.plate, { v -> model.change { it.copy(plate = v) } }, Modifier.weight(1f))
        }
        FieldBox("VIN", form.vin, { v -> model.change { it.copy(vin = v) } })
        FieldBox("Pojemność baku, l", form.tank, { v -> model.change { it.copy(tank = v) } }, keyboard = KeyboardType.Decimal, last = true)
        CarEnd(state, fate, model, today)
    }
}

private enum class Asking { FORMER, DELETE }

/** Rozstanie z autem: dawne zachowuje historię, a usunięte znika z telefonu. */
@Composable
private fun CarEnd(state: CarUiState, fate: CarFate, model: CarViewModel, today: LocalDate) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    val contents by produceState(CarContents(), asking) { value = model.contents() }
    val busy = fate == CarFate.Working || fate == CarFate.Deleted
    SectionTitle(state.formerSince?.let { "Dawne auto, od ${Dates.full(it)}" } ?: "Rozstanie z autem")
    if (state.formerSince == null) {
        PillButton("Nie mam już tego auta", { asking = Asking.FORMER }, Modifier.fillMaxWidth(), primary = false, enabled = !busy, minHeight = 52.dp)
        FieldNote("Na przykład po sprzedaży. Historia, statystyki i kopie zostaną, a przypomnienia ustaną.", warning = null)
    } else {
        PillButton("Mam je znowu", model::makeOwned, Modifier.fillMaxWidth(), primary = false, enabled = !busy, minHeight = 52.dp)
    }
    PillButton(if (busy) "Chwila…" else "Usuń auto", { asking = Asking.DELETE }, Modifier.fillMaxWidth(), primary = false, enabled = !busy, minHeight = 52.dp)
    FieldNote("Znika z telefonu razem z całą historią. Dobre dla auta dodanego przez pomyłkę.", (fate as? CarFate.Failed)?.reason)
    when (asking) {
        Asking.FORMER -> FormerQuestion(contents.repaying, today, onNo = { asking = null }) { since, repaying -> asking = null; model.makeFormer(since, repaying) }
        Asking.DELETE -> {
            val what = listOfNotNull(
                plural(contents.entries, "wpis", "wpisy", "wpisów").takeIf { contents.entries > 0 }, plural(contents.reminders, "termin", "terminy", "terminów").takeIf { contents.reminders > 0 },
                "raty".takeIf { contents.loan },
            )
            Question(
                "Usunąć auto ${state.name}?",
                (if (what.isEmpty()) "To auto nie ma jeszcze żadnych wpisów. " else "Z telefonu zniknie cała jego historia: ${what.joinToString(", ")}. ") +
                    "Obecny stan odłożę w telefonie, a kopie na Dysku zostaną, więc auto wróci przez „Więcej” → „Odtwórz”.",
                "Usuń auto", "Wróć", onYes = { asking = null; model.delete() },
            ) { asking = null }
        }
        null -> Unit
    }
}

/** Od kiedy auta nie ma, a gdy trwają raty, także czy dalej są spłacane. */
@Composable
private fun FormerQuestion(repaying: Boolean, today: LocalDate, onNo: () -> Unit, onYes: (LocalDate, Boolean) -> Unit) {
    var since by rememberSaveable { mutableStateOf(today.toString()) }
    var still by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onNo,
        confirmButton = { TextButton({ onYes(LocalDate.parse(since), repaying && still) }) { Text("Zapisz", color = App.colors.accentInk, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onNo) { Text("Wróć", color = App.colors.ink) } },
        title = { Text("Nie mam już tego auta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DateField("Od kiedy", LocalDate.parse(since), today, { since = it.toString() }, Modifier.fillMaxWidth())
                if (repaying) CheckRow("Nadal spłacam raty", still, { still = it })
                Text((if (repaying && !still) "Raty przestaną dochodzić, ale ich plan zostanie. " else "") + "Auto przejdzie na liście do dawnych. Możesz to cofnąć w tym samym miejscu.")
            }
        },
    )
}
