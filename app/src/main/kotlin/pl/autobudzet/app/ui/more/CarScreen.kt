package pl.autobudzet.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.core.FuelType

/** [onBack] jest puste przy pierwszym uruchomieniu: bez auta nie ma dokąd wrócić. */
@Composable
fun CarScreen(model: CarViewModel, onBack: (() -> Unit)?, onSaved: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onSaved() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    FormScaffold("Dane auta", state.changed && onBack != null, problem, !state.ready || state.problem != null, onBack, model::save) {
        if (!state.ready) return@FormScaffold
        val form = state.form
        FieldBox("Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Moje auto")
        FieldBox("Przebieg, km", form.odometer, { v -> model.change { it.copy(odometer = v) } }, keyboard = KeyboardType.Number, big = true)
        SectionTitle("Paliwo")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FuelType.BENZYNA to "Benzyna", FuelType.DIESEL to "Diesel").forEach { (fuel, name) ->
                val picked = form.fuel == fuel
                Chip(name, picked, Modifier.semantics { selected = picked }) { model.change { it.copy(fuel = fuel) } }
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
    }
}
