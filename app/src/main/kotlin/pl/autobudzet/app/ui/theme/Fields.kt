package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import pl.autobudzet.core.Dates

/**
 * Łączy pole z wartością trzymaną poza ekranem. Wartość wraca z opóźnieniem, więc odpowiedzi na to,
 * co użytkownik już wpisał, są pomijane; inaczej szybkie pisanie gubiłoby cyfry.
 */
@Composable
internal fun rememberTwoWayText(value: String, onChange: (String) -> Unit): TextFieldState {
    // Bez zapamiętywania w samym polu: po obrocie telefonu liczy się tylko wartość, a dwie różne kopie potrafiły zostawić puste pole
    val field = remember { TextFieldState(value) }
    val report by rememberUpdatedState(onChange)
    val sent = remember { ArrayDeque<String>() }
    val fromOutside = remember { mutableListOf(value) }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { text ->
            if (fromOutside.remove(text)) return@collect
            sent += text
            report(text)
        }
    }
    LaunchedEffect(value) {
        if (value in sent) {
            do { val answered = sent.removeFirst() } while (answered != value)
        } else if (value != field.text.toString()) {
            fromOutside.clear()
            fromOutside += value
            field.setTextAndPlaceCursorAtEnd(value)
        }
    }
    return field
}

/** Data w wierszu formularza, wybierana z kalendarza; przyszłych dni nie da się zaznaczyć. */
@Composable
fun DateField(label: String, date: LocalDate, today: LocalDate, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier) =
    DatePick(label, date, date, { it <= today }, { onChange(it!!) }, clearable = false, modifier)

/** Dzień, który już był; na początku pusty. */
@Composable
fun PastDateField(label: String, date: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier) =
    DatePick(label, date, date ?: today, { it <= today }, onChange, clearable = false, modifier)

/** Data, która dopiero nadejdzie; może też zostać pusta. */
@Composable
fun FutureDateField(label: String, date: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier) =
    DatePick(label, date, date ?: today, { true }, onChange, clearable = date != null, modifier)

@Composable
private fun DatePick(
    label: String, date: LocalDate?, shown: LocalDate, allowed: (LocalDate) -> Boolean, onChange: (LocalDate?) -> Unit, clearable: Boolean, modifier: Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val text = date?.let(Dates::full)
    PickRow(label, text, "Zmień datę", modifier) { open = true }
    if (open) DateDialog(date, shown, allowed, if (clearable) DialogButton("Usuń datę") { onChange(null) } else null, onChange) { open = false }
}

/** Wiersz formularza, którego wartość wybiera się w okienku. */
@Composable
private fun PickRow(label: String, text: String?, action: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(AppShape).clickable(onClickLabel = action, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; stateDescription = text ?: "nie wybrano" }.heightIn(min = 48.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
        Text(
            text ?: "wybierz", Modifier.widthIn(min = 112.dp).underline().padding(start = 4.dp, end = 4.dp, bottom = 5.dp), color = if (text == null) App.colors.hint else App.colors.ink,
            fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.03).em, textAlign = TextAlign.End, maxLines = 1, softWrap = false,
        )
    }
}

/** Godzina w wierszu formularza; zawsze jakaś jest. */
@Composable
fun TimeField(label: String, time: LocalTime, onChange: (LocalTime) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickRow(label, Dates.time(time), "Zmień godzinę") { open = true }
    if (open) TimeDialog(time, "O której przypomnieć", clearable = false, { onChange(it!!) }) { open = false }
}

/** Dodatkowy przycisk kalendarza; dostaje zaznaczony dzień. */
internal class DialogButton(val label: String, val onClick: (LocalDate?) -> Unit)

/** Kalendarz z przyciskiem [extra] obok „Anuluj”. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(
    date: LocalDate?, shown: LocalDate, allowed: (LocalDate) -> Boolean, extra: DialogButton?, onPick: (LocalDate) -> Unit, onClose: () -> Unit,
) {
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date?.utcMillis(), initialDisplayedMonthMillis = shown.utcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = allowed(day(utcTimeMillis))
            override fun isSelectableYear(year: Int) = allowed(LocalDate.of(year, 1, 1))
        },
    )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({
                picker.selectedDateMillis?.let { onPick(day(it)) }
                onClose()
            }) { Text("Wybierz", color = App.colors.accent) }
        },
        dismissButton = {
            // Bez wiersza okno rysuje oba przyciski w tym samym miejscu
            Row {
                if (extra != null) TextButton({ onClose(); extra.onClick(picker.selectedDateMillis?.let(::day)) }) { Text(extra.label, color = App.colors.ink) }
                TextButton(onClose) { Text("Anuluj", color = App.colors.ink) }
            }
        },
    ) { DatePicker(picker, showModeToggle = false) }
}

/** Tarcza zegara; [onPick] z pustą wartością usuwa godzinę, gdy można ją usunąć ([clearable]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(time: LocalTime?, title: String, clearable: Boolean, onPick: (LocalTime?) -> Unit, onClose: () -> Unit) {
    val shown = time ?: LocalTime.now()
    val picker = rememberTimePickerState(shown.hour, shown.minute, is24Hour = true)
    TimePickerDialog(
        onDismissRequest = onClose, title = { Text(title, color = App.colors.secondary) },
        confirmButton = { TextButton({ onPick(LocalTime.of(picker.hour, picker.minute)); onClose() }) { Text("Wybierz", color = App.colors.accent) } },
        dismissButton = { TextButton(onClose) { Text("Anuluj", color = App.colors.ink) } },
        containerColor = App.colors.background,
    ) {
        TimePicker(
            picker,
            colors = TimePickerDefaults.colors(
                clockDialColor = App.colors.card, timeSelectorSelectedContainerColor = App.colors.bar, timeSelectorSelectedContentColor = App.colors.ink,
                timeSelectorContainerColor = App.colors.card, timeSelectorContentColor = App.colors.ink,
            ),
        )
        // Obok „Anuluj” i „Wybierz” już by się nie zmieścił
        if (clearable && time != null) TextButton({ onPick(null); onClose() }) { Text("Usuń godzinę", color = App.colors.ink) }
    }
}

private fun LocalDate.utcMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

private fun day(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 52.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp), Arrangement.spacedBy(2.dp)) {
            Text(label, color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        }
        CheckMark(checked, 26.dp)
    }
}

/** Przełącznik z objaśnieniem. Wyłączony ([enabled]) mówi w [detail], dlaczego nie ma czego włączyć. */
@Composable
fun SwitchRow(label: String, detail: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().toggleable(checked, enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp).padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(label, color = if (enabled) App.colors.ink else App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                Text(detail, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
            }
            val off = App.colors.line
            Switch(
                checked, onCheckedChange = null, enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = App.colors.accent, uncheckedThumbColor = chartQuiet, uncheckedTrackColor = App.colors.background, uncheckedBorderColor = chartQuiet,
                    disabledUncheckedThumbColor = off, disabledUncheckedTrackColor = App.colors.background, disabledUncheckedBorderColor = off,
                ),
            )
        }
        HorizontalDivider(color = App.colors.line)
    }
}

/** Okienko z dwoma przyciskami: po lewej wyjście bez zmian, po prawej czynność. [danger] jest dla usuwania. */
@Composable
fun Window(
    title: String, yes: String, no: String = "Wróć", danger: Boolean = false, enabled: Boolean = true, onYes: () -> Unit, onNo: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onNo, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.imePadding().padding(horizontal = 16.dp).widthIn(max = 480.dp).fillMaxWidth().background(App.colors.background, AppShape).semantics { paneTitle = title }.padding(20.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                PillButton(no, onNo, Modifier.weight(1f), primary = false, minHeight = 48.dp)
                PillButton(yes, onYes, Modifier.weight(1f), enabled = enabled, minHeight = 48.dp, color = if (danger) App.colors.danger else App.colors.accent)
            }
        }
    }
}

/** Pytanie z dwiema odpowiedziami. */
@Composable
fun Question(title: String, text: String, yes: String, no: String = "Wróć", danger: Boolean = false, onYes: () -> Unit, onNo: () -> Unit) =
    Window(title, yes, no, danger, onYes = onYes, onNo = onNo) { Text(text, color = App.colors.secondary, fontSize = 17.sp, lineHeight = 23.sp) }

/** Pytanie o nazwę; pustej nie da się zatwierdzić. */
@Composable
fun NameQuestion(title: String, label: String, start: String, yes: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    Window(title, yes, enabled = name.isNotBlank(), onYes = { onDone(name.trim()) }, onNo = onCancel) { TextLine(label, name, { name = it }, last = true) }
}
