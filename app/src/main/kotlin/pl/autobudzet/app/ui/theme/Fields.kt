package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import pl.autobudzet.core.Dates

/** Pole z opisem w środku. [big] jest dla najważniejszej liczby formularza. */
@Composable
fun FieldBox(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    placeholder: String = "",
    /** Wartość policzona przez aplikację, pokazana w pustym polu; wpisanie czegokolwiek ją zastępuje. */
    computed: String? = null,
    big: Boolean = false,
    error: Boolean = false,
    last: Boolean = false,
) {
    val style = fieldText(big)
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    BasicTextField(
        rememberTwoWayText(value, onChange), modifier.semantics { contentDescription = label; if (error) error("Popraw to pole") },
        textStyle = style, cursorBrush = SolidColor(App.colors.accentInk), lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences, keyboardType = keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        interactionSource = touches,
        decorator = { input ->
            FieldFrame(label, big, marked = error || focused) {
                if (value.isEmpty()) {
                    if (computed != null) Text(computed, style = style) else Text(placeholder, style = fieldText(false), color = App.colors.secondary)
                }
                input()
            }
        },
    )
}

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

/** Data wybierana z kalendarza; przyszłych dni nie da się zaznaczyć. */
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
    Box(
        modifier.clip(AppShape).clickable(onClickLabel = "Zmień datę", role = Role.Button) { open = true }
            .semantics { contentDescription = label; stateDescription = text ?: "nie wybrano" },
    ) {
        FieldFrame(label, big = false, marked = false) {
            Text(
                text ?: "wybierz", style = fieldText(false), color = if (text == null) App.colors.secondary else App.colors.ink,
                autoSize = TextAutoSize.StepBased(11.sp, 22.sp, 1.sp), maxLines = 1, softWrap = false,
            )
        }
    }
    if (open) DateDialog(date, shown, allowed, if (clearable) DialogButton("Usuń datę") { onChange(null) } else null, onChange) { open = false }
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
            }) { Text("Wybierz", color = App.colors.accentInk) }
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

/** Tarcza zegara; [onPick] z pustą wartością usuwa godzinę. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(time: LocalTime?, onPick: (LocalTime?) -> Unit, onClose: () -> Unit) {
    val shown = time ?: LocalTime.now()
    val picker = rememberTimePickerState(shown.hour, shown.minute, is24Hour = true)
    TimePickerDialog(
        onDismissRequest = onClose, title = { Text("Godzina wpisu", color = App.colors.secondary) },
        confirmButton = { TextButton({ onPick(LocalTime.of(picker.hour, picker.minute)); onClose() }) { Text("Wybierz", color = App.colors.accentInk) } },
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
        if (time != null) TextButton({ onPick(null); onClose() }) { Text("Usuń godzinę", color = App.colors.ink) }
    }
}

/** Wartość policzona przez aplikację, w tym samym wyglądzie co pole, ale bez wpisywania. */
@Composable
fun ValueBox(label: String, value: String, modifier: Modifier = Modifier) {
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = label; stateDescription = value }) {
        FieldFrame(label, big = false, marked = false) { Text(value, style = fieldText(false), maxLines = 1) }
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
            Text(label, color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
        }
        CheckMark(checked, 26.dp)
    }
}

/** Pytanie z dwiema odpowiedziami. */
@Composable
fun Question(title: String, text: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        confirmButton = { TextButton(onYes) { Text(yes, color = App.colors.accentInk, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onNo) { Text(no, color = App.colors.ink) } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

/** Pytanie o nazwę; pustej nie da się zatwierdzić. */
@Composable
fun NameQuestion(title: String, label: String, start: String, yes: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = {
            TextButton({ onDone(name.trim()) }, enabled = name.isNotBlank()) {
                Text(yes, color = if (name.isBlank()) App.colors.secondary else App.colors.accentInk, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onCancel) { Text("Anuluj", color = App.colors.ink) } },
        title = { Text(title) },
        text = { FieldBox(label, name, { name = it }, last = true) },
    )
}

/** [marked]: pole, w którym się pisze, albo z błędem. */
@Composable
private fun FieldFrame(label: String, big: Boolean, marked: Boolean, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape)
            .border(2.5.dp, if (marked) App.colors.accentInk else Color.Transparent, AppShape)
            .heightIn(min = if (big) 86.dp else 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        // W dwóch wierszach tylko tam, gdzie w jednym ginęłaby jednostka
        Text(label, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Box { content() }
    }
}

@Composable
private fun fieldText(big: Boolean) = TextStyle(
    color = App.colors.ink, fontFamily = Inter, fontWeight = FontWeight.Normal, letterSpacing = (-0.02).em,
    fontSize = if (big) 38.sp else 22.sp, lineHeight = if (big) 44.sp else 28.sp,
)
