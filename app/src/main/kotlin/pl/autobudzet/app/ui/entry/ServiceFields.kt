package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.ValueBox
import java.time.LocalDate

@Composable
fun ServiceFields(state: ServiceUiState, today: LocalDate, on: ServiceInput) {
    val form = state.form
    FieldBox("Przebieg, km", form.odometer, on::setOdometer, keyboard = KeyboardType.Number, big = true)
    OdometerNote(state.odometerHint, state.odometerNotice)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField("Data", LocalDate.parse(form.date), today, on::setDate, Modifier.weight(1f))
        ValueBox("Kwota, zł", state.total, Modifier.weight(1f))
    }
    SectionTitle("Co zrobiono")
    form.items.forEachIndexed { i, item ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FieldBox("Pozycja ${i + 1}", item.name, { on.setItem(i, it, item.amount) }, Modifier.weight(1.5f), placeholder = "np. olej")
            FieldBox(
                "Kwota ${i + 1}, zł", item.amount, { on.setItem(i, item.name, it) }, Modifier.weight(1f), KeyboardType.Decimal,
                error = item.amount.isNotBlank() && item.amountGr == null,
            )
            IconButton({ on.removeItem(i) }) { Icon(AppIcons.Close, "Usuń pozycję ${i + 1}", tint = App.colors.secondary) }
        }
    }
    ItemSuggestions(state.suggestions, on::pickItem)
    PillButton("Inna pozycja", on::addItem, primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
    FieldBox("Warsztat", form.workshop, on::setWorkshop, placeholder = "opcjonalnie", last = true)
}

/** Kilka najczęstszych pozycji; reszta gotowej listy po dotknięciu „Więcej…”. */
@Composable
private fun ItemSuggestions(names: List<String>, onPick: (String) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (all) names else names.take(6)).forEach { name -> Chip(name, selected = false) { onPick(name) } }
        if (!all && names.size > 6) Chip("Więcej…", selected = false) { all = true }
    }
}
