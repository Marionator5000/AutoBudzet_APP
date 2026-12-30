package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.NameRow
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.plural

@Composable
fun CarScreen(model: CarViewModel, onBack: () -> Unit, onSaved: () -> Unit, onDeleted: () -> Unit, onPart: () -> Unit, onCost: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val fate by model.fate.collectAsStateWithLifecycle()
    LaunchedEffect(fate) { if (fate == CarFate.Deleted) onDeleted() }
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onSaved() }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val busy = fate == CarFate.Working || fate == CarFate.Deleted
    // Tuż nad „Zapisz”, bo kosz jest na górze, a koniec ekranu bywa poza widokiem
    val problem = if (busy) "Chwila…" else (fate as? CarFate.Failed)?.reason ?: if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    FormScaffold("Dane auta", state.changed, problem, !state.ready || busy || state.problem != null, doubt = null, onBack, model::save, onDelete = { deleting = true }.takeIf { state.ready && !busy }) {
        if (!state.ready) return@FormScaffold Waiting()
        val form = state.form
        NameRow({ RoundIcon(AppIcons.Car, CategoryLook.of(null)) }, "Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Moje auto")
        FieldRow("Przebieg na początku, km", form.odometer, { v -> model.change { it.copy(odometer = v) } }, KeyboardType.Number)
        form.nowDate?.let { date ->
            FieldRow("Przebieg z ${Dates.full(LocalDate.parse(date))}, km", form.now, { v -> model.change { it.copy(now = v) } }, KeyboardType.Number)
        }
        FieldRow("Pojemność baku, l", form.tank, { v -> model.change { it.copy(tank = v) } }, KeyboardType.Decimal)
        SectionTitle("Paliwo")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FuelType.BENZYNA, FuelType.DIESEL).forEach { fuel ->
                val picked = form.fuel == fuel
                Chip(fuel.label, picked, Modifier.semantics { selected = picked }) { model.change { it.copy(fuel = fuel) } }
            }
        }
        SectionTitle("Więcej o aucie")
        FieldRow("Marka", form.make, { v -> model.change { it.copy(make = v) } })
        FieldRow("Model", form.model, { v -> model.change { it.copy(model = v) } })
        FieldRow("Rok", form.year, { v -> model.change { it.copy(year = v) } }, KeyboardType.Number)
        FieldRow("Rejestracja", form.plate, { v -> model.change { it.copy(plate = v) } })
        FieldRow("VIN", form.vin, { v -> model.change { it.copy(vin = v) } }, last = true)
        CarEnd(state, fate, model, onPart, onCost, deleting) { deleting = false }
    }
}

/** Rozstanie z autem: dawne zachowuje historię, a usunięte znika z telefonu. */
@Composable
private fun CarEnd(state: CarUiState, fate: CarFate, model: CarViewModel, onPart: () -> Unit, onCost: () -> Unit, deleting: Boolean, onAsked: () -> Unit) {
    val contents by produceState(CarContents(), deleting, state.former) { value = model.contents() }
    val busy = fate == CarFate.Working || fate == CarFate.Deleted
    val former = state.former
    SectionTitle(if (former == null) "Rozstanie z autem" else "Dawne auto")
    if (former == null) {
        PillButton("Nie mam już tego auta", onPart, Modifier.fillMaxWidth(), primary = false, enabled = !busy, minHeight = 48.dp)
        FieldNote("Na przykład po sprzedaży. Historia, statystyki i kopie zostaną, a przypomnienia ustaną.", warning = null)
    } else {
        FormerCard(former, !busy, onPart, onCost)
        PillButton("Mam je znowu", model::makeOwned, Modifier.fillMaxWidth(), primary = false, enabled = !busy, minHeight = 48.dp)
        val price = if (former.saleGr != null) "Cena sprzedaży zniknie, a auto" else "Auto"
        FieldNote("$price wróci na górę listy." + if (contents.paidOff) " Wpis o spłacie kredytu zostanie w historii." else "", warning = null)
    }
    if (deleting) {
        val what = listOfNotNull(
            plural(contents.entries, "wpis", "wpisy", "wpisów").takeIf { contents.entries > 0 }, plural(contents.reminders, "termin", "terminy", "terminów").takeIf { contents.reminders > 0 },
            "raty".takeIf { contents.loan },
        )
        Question(
            "Usunąć auto ${state.name}?",
            (if (what.isEmpty()) "To auto nie ma jeszcze żadnych wpisów. " else "Z telefonu zniknie cała jego historia: ${what.joinToString(", ")}. ") +
                "Obecny stan odłożę w telefonie, a kopie na Dysku zostaną, więc auto wróci przez „Więcej” → „Odtwórz”.",
            "Usuń auto", danger = true, onYes = { onAsked(); model.delete() }, onNo = onAsked,
        )
    }
}

/** Kiedy i za ile auto zmieniło właściciela. */
@Composable
private fun FormerCard(former: Former, enabled: Boolean, onChange: () -> Unit, onCost: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(8.dp)) {
        val sale = former.saleGr
        Text("${if (sale != null) "Sprzedane" else "Nie mam go od"} ${Dates.full(former.since)}", color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        if (sale != null) BigNumber("${Numbers.money(sale)} zł", size = 36)
        former.km?.let { Text("Przebieg ${Numbers.km(it)} km", color = App.colors.secondary, fontSize = 15.sp) }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
            PillButton("Podsumowanie", onCost, Modifier.weight(1.2f), enabled = enabled, minHeight = 48.dp)
            PillButton("Popraw", onChange, Modifier.weight(1f), primary = false, enabled = enabled, minHeight = 48.dp)
        }
    }
}
