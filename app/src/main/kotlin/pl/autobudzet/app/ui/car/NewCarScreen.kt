package pl.autobudzet.app.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.core.FuelType

@Composable
fun NewCarScreen(model: NewCarViewModel, today: LocalDate = LocalDate.now(), onBack: () -> Unit, onSaved: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onSaved() }
    val form = state.form
    val step = form.step
    BackHandler(step > 1) { model.back() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    // Każdy krok zaczyna się od góry
    key(step) {
        FormScaffold(
            listOf("Nowe auto", "Przebieg", "Zakup", REVIEW_TITLE)[step - 1], changed = step == 1 && state.changed, problem, !state.ready || state.problem != null, doubt = null,
            onBack = { if (step > 1) model.back() else onBack() }, onSave = model::next, saveLabel = label(step, state.paid),
            header = { if (step < NewCarViewModel.REVIEW) Progress(step) },
        ) {
            if (!state.ready) return@FormScaffold
            when (step) {
                1 -> WhichCar(form, model)
                2 -> Mileage(form, model)
                NewCarViewModel.REVIEW -> PaidReview(state.paid, state.nextGr, state.nextDate, unrecognised = emptyList()) { change -> model.changePurchase { it.with(change, state.paid.last().number) } }
                else -> PurchaseFields(form.purchase, KnownPurchase(today), PurchaseKind.entries, today, model::changePurchase)
            }
        }
    }
}

private fun label(step: Int, paid: List<PaidRow>) = when {
    step < NewCarViewModel.STEPS -> "Dalej"
    step == NewCarViewModel.STEPS && paid.isNotEmpty() -> "Dalej: sprawdź raty"
    else -> reviewLabel(paid, "Zapisz auto")
}

@Composable
private fun WhichCar(form: NewCarForm, model: NewCarViewModel) {
    FieldBox("Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Moje auto")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldBox("Marka", form.make, { v -> model.change { it.copy(make = v) } }, Modifier.weight(1f), placeholder = "opcjonalnie")
        FieldBox("Model", form.model, { v -> model.change { it.copy(model = v) } }, Modifier.weight(1f), placeholder = "opcjonalnie")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldBox("Rok", form.year, { v -> model.change { it.copy(year = v) } }, Modifier.weight(1f), KeyboardType.Number, placeholder = "opcjonalnie")
        FieldBox("Rejestracja", form.plate, { v -> model.change { it.copy(plate = v) } }, Modifier.weight(1f), placeholder = "opcjonalnie", last = true)
    }
    SectionTitle("Paliwo")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(FuelType.BENZYNA, FuelType.DIESEL).forEach { fuel ->
            val picked = form.fuel == fuel
            Chip(fuel.label, picked, Modifier.semantics { selected = picked }) { model.change { it.copy(fuel = fuel) } }
        }
    }
}

@Composable
private fun Mileage(form: NewCarForm, model: NewCarViewModel) {
    FieldBox("Na początku, przy zakupie, km", form.start, { v -> model.change { it.copy(start = v) } }, keyboard = KeyboardType.Number, big = true)
    FieldBox("Teraz, km", form.now, { v -> model.change { it.copy(now = v) } }, keyboard = KeyboardType.Number, placeholder = "opcjonalnie", big = true, last = true)
    Note("Od pierwszego liczy się, ile auto przejechało od zakupu, a od drugiego terminy i podpowiedzi. Gdy auto jest nowe, wystarczy pierwszy.")
}

@Composable
private fun Progress(step: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 12.dp).semantics { contentDescription = "Krok $step z ${NewCarViewModel.STEPS}" },
        Arrangement.spacedBy(6.dp),
    ) {
        repeat(NewCarViewModel.STEPS) { i -> Box(Modifier.weight(1f).height(6.dp).background(if (i < step) App.colors.accent else App.colors.bar, CircleShape)) }
    }
}
