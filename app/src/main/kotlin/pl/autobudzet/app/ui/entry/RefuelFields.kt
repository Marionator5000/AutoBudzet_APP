package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.TimeField
import pl.autobudzet.core.RefuelField

/** Pola tankowania. Zmiany zgłasza przez [on]; niczego nie liczy sam. */
@Composable
fun RefuelFields(state: RefuelUiState, today: LocalDate, on: RefuelInput) {
    val form = state.form
    FieldBox("Przebieg, km", form.odometer, on::setOdometer, keyboard = KeyboardType.Number, big = true)
    OdometerNote(state.odometerHint, state.odometerNotice)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField("Data", LocalDate.parse(form.date), today, on::setDate, Modifier.weight(1f))
        TimeField("Godzina", form.time, on::setTime, Modifier.weight(1f))
    }
    NumberField(state, RefuelField.AMOUNT, "Kwota, zł", on, Modifier)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NumberField(state, RefuelField.PRICE, "Cena za litr, zł", on, Modifier.weight(1f))
        NumberField(state, RefuelField.VOLUME, "Litry", on, Modifier.weight(1f))
    }
    FieldNote(state.amountNote, warning = null)
    FieldBox("Stacja", form.station, on::setStation, placeholder = "opcjonalnie", last = true)
    Suggestions(state.stations.filter { it != form.station }.take(3), form.station, on::setStation)
    Column {
        CheckRow("Do pełna", form.full, on::setFull)
        CheckRow("Pominąłem poprzednie tankowanie", form.missedPrevious, on::setMissedPrevious)
    }
    Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(4.dp)) {
        Text("Spalanie, l/100 km", color = App.colors.secondary, fontSize = 14.sp)
        Text(state.consumption, color = App.colors.accentInk, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-0.03).em, fontWeight = FontWeight.Normal)
    }
}

interface RefuelInput {
    fun setDate(date: LocalDate)
    fun setTime(time: LocalTime?)
    fun setOdometer(text: String)
    fun set(field: RefuelField, text: String)
    fun setStation(text: String)
    fun setFull(full: Boolean)
    fun setMissedPrevious(missed: Boolean)
}

@Composable
private fun NumberField(state: RefuelUiState, field: RefuelField, label: String, on: RefuelInput, modifier: Modifier) {
    val text = state.form.text(field)
    val computed = state.computed?.takeIf { it.field == field }?.text
    FieldBox(
        if (computed != null) "$label (policzone)" else label, text, { on.set(field, it) }, modifier,
        keyboard = KeyboardType.Decimal, computed = computed, error = text.isNotBlank() && state.form.value(field) == null,
    )
}
