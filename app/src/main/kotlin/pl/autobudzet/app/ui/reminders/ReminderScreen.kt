package pl.autobudzet.app.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.whenText

/** Nowy termin ([isNew]) albo poprawianie istniejącego. */
@Composable
fun ReminderScreen(
    model: ReminderViewModel,
    isNew: Boolean,
    onLeave: () -> Unit,
    onAddEntry: (DoneReminder) -> Unit,
    /** Załatwia termin od razu po otwarciu; potwierdzenie było już na liście. */
    finish: Boolean = false,
    today: LocalDate = LocalDate.now(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf(false) }
    var finishing by rememberSaveable { mutableStateOf(false) }
    // Zapamiętane, żeby termin nie przeskoczył drugi raz. Po odtworzeniu przez system pytanie o wpis już przepadło, więc ekran się zamyka
    var finished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.ready) {
        if (!finish || !state.ready) return@LaunchedEffect
        if (!finished) {
            finished = true
            model.done()
        } else if (state.done == null) {
            onLeave()
        }
    }
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val problem = if (state.save == EntrySaveState.Failed) SAVE_FAILED else state.problem
    val askDelete = if (isNew) null else ({ deleting = true })
    FormScaffold(
        if (isNew) "Nowy termin" else "Termin", state.changed, problem, !state.ready || state.problem != null, doubt = null, onLeave, model::save, askDelete,
    ) {
        if (!state.ready) return@FormScaffold Waiting()
        val form = state.form
        if (isNew) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReminderTemplate.entries.forEach { template ->
                    val picked = form.template == template
                    Chip(template.label, picked, Modifier.semantics { selected = picked }) { model.pick(template) }
                }
            }
        } else {
            // Niezapisane poprawki zgubiłyby się po przestawieniu terminu
            PillButton("Zrobione", { finishing = true }, Modifier.fillMaxWidth(), primary = false, enabled = !state.changed, minHeight = 56.dp)
        }
        if (form.template == ReminderTemplate.OWN) FieldBox("Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Gaśnica")
        SectionTitle("Kiedy")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FutureDateField("Data", form.date?.let(LocalDate::parse), today, model::setDate, Modifier.weight(1f))
            FieldBox("Przebieg, km", form.odometer, { v -> model.change { it.copy(odometer = v) } }, Modifier.weight(1f), KeyboardType.Number)
        }
        FieldNote("Wystarczy jedno. Gdy są oba, liczy się to, co nastąpi pierwsze." + state.mileage?.let { " $it." }.orEmpty(), warning = null)
        SectionTitle("Powtarzaj co")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox("Miesięcy", form.months, { v -> model.change { it.copy(months = v) } }, Modifier.weight(1f), KeyboardType.Number, placeholder = "–")
            FieldBox("Kilometrów", form.km, { v -> model.change { it.copy(km = v) } }, Modifier.weight(1f), KeyboardType.Number, placeholder = "–", last = true)
        }
        FieldNote("Przypomnę 7 dni albo 300 km wcześniej i drugi raz w dniu terminu, o 9:00.", warning = null)
    }
    if (deleting) {
        Question("Usunąć ten termin?", "Wpisy w historii zostaną.", "Usuń", "Anuluj", onYes = { deleting = false; model.delete() }) { deleting = false }
    }
    if (finishing) {
        val repeats = state.form.months.isNotBlank() || state.form.km.isNotBlank()
        Question(
            "${state.form.name}: zrobione?", if (repeats) "Termin przesunie się na następny." else "Ten termin się nie powtarza, więc zniknie z listy.", "Zrobione", "Wróć",
            onYes = { finishing = false; model.done() },
        ) { finishing = false }
    }
    state.done?.let { done ->
        val what = done.next?.let { "Następny termin: ${it.whenText()}." } ?: "Ten termin się nie powtarza, więc zniknął z listy."
        Question("Dodać wpis do historii?", what, "Dodaj wpis", "Nie teraz", onYes = { onAddEntry(done) }, onNo = onLeave)
    }
}
