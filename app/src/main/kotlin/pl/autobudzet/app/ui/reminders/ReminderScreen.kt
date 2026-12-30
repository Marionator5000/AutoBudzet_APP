package pl.autobudzet.app.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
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
import java.time.LocalTime
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.NameRow
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.app.ui.theme.TimeField
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.Dates
import pl.autobudzet.core.USUAL_TIME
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
        }
        if (form.template == ReminderTemplate.OWN) NameRow({ ReminderIcon(form.name) }, "Nazwa", form.name, { v -> model.change { it.copy(name = v) } }, placeholder = "np. Gaśnica")
        // Niezapisane poprawki zgubiłyby się po przestawieniu terminu
        if (!isNew) PillButton("Zrobione", { finishing = true }, Modifier.fillMaxWidth(), primary = false, enabled = !state.changed, minHeight = 48.dp, icon = AppIcons.Check)
        SectionTitle("Kiedy")
        val time = form.time.ifEmpty { null }?.let(LocalTime::parse) ?: USUAL_TIME
        FutureDateField("Data", form.date?.let(LocalDate::parse), today, model::setDate)
        TimeField("Godzina", time, model::setTime)
        FieldRow("Przebieg, km", form.odometer, { v -> model.change { it.copy(odometer = v) } }, KeyboardType.Number, placeholder = "bez przebiegu")
        FieldNote("Wystarczy jedno. Gdy są oba, liczy się to, co nastąpi pierwsze." + state.mileage?.let { " $it." }.orEmpty(), warning = null)
        SectionTitle("Powtarzaj co")
        FieldRow("Miesięcy", form.months, { v -> model.change { it.copy(months = v) } }, KeyboardType.Number, placeholder = "bez powtarzania")
        FieldRow("Kilometrów", form.km, { v -> model.change { it.copy(km = v) } }, KeyboardType.Number, placeholder = "bez powtarzania", last = true, grouped = true)
        FieldNote("Przypomnę 7 dni albo 300 km wcześniej i drugi raz w dniu terminu, o ${Dates.time(time)}.", warning = null)
    }
    if (deleting) {
        Question("Usunąć ten termin?", "Wpisy w historii zostaną.", "Usuń", danger = true, onYes = { deleting = false; model.delete() }) { deleting = false }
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
