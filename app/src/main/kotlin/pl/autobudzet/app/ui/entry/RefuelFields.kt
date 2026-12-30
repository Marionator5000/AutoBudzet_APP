package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.NumberLine
import pl.autobudzet.app.ui.theme.NumberRow
import pl.autobudzet.app.ui.theme.TextLine
import pl.autobudzet.app.ui.theme.Tick
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.RefuelField

/** Pola tankowania. Zmiany zgłasza przez [on]; niczego nie liczy sam. [amount] to pole kwoty, od którego zaczyna się pisanie. */
@Composable
fun RefuelFields(state: RefuelUiState, today: LocalDate, on: RefuelInput, amount: FocusRequester = remember { FocusRequester() }) {
    val form = state.form
    val computed = state.computed?.field
    val mileage = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(FIELD_GAP)) {
        DayField(LocalDate.parse(form.date), form.time, today, on::setDate, on::setTime)
        Column {
            AmountRow({ CategoryIcon(BuiltInCategories.FUEL, null) }) { Number(state, RefuelField.AMOUNT, "Kwota, zł", "zł", on, it, amount, big = true) }
            if (computed == RefuelField.AMOUNT) {
                Text("Kwota policzona z ceny i litrów", Modifier.fillMaxWidth(), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.End)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            // Litry liczą się same, więc „Dalej” je omija
            Labelled(if (computed == RefuelField.PRICE) "Cena za litr (policzona)" else "Cena za litr") {
                Number(state, RefuelField.PRICE, "Cena za litr, zł", "zł", on, it, hint = state.lastPrice, next = mileage.takeIf { computed == RefuelField.VOLUME })
            }
            Labelled(if (computed == RefuelField.VOLUME) "Litry (policzone)" else "Ilość paliwa") { Number(state, RefuelField.VOLUME, "Litry", "l", on, it) }
        }
        FieldNote(state.amountNote, warning = null)
        state.voiceDoubt?.let { Doubt(it) }
        MileageRow(form.odometer, on::setOdometer, state.odometerNotice, mileage)
        TankCard(state.volumeMl, state.tankMl, status = { Tick("Do pełna", form.full, on::setFull, strong = true) })
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextLine("Stacja", form.station, on::setStation, last = true)
            Column {
                Suggestions(state.stations.filter { it != form.station }.take(3), form.station, on::setStation)
                Tick("Pominięto poprzednie tankowanie", form.missedPrevious, on::setMissedPrevious)
            }
        }
    }
}

/** Bursztynowy pasek: coś się nie zgadza i trzeba spojrzeć. */
@Composable
private fun Doubt(text: String) {
    val look = CategoryLook.of(BuiltInCategories.ROADS)
    Row(Modifier.fillMaxWidth().background(look.back, AppShape).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(AppIcons.Alert, contentDescription = null, Modifier.size(22.dp), look.ink)
        Text(text, color = look.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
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

/** Odstęp między polami wpisu. */
internal val FIELD_GAP = 13.dp

/** Znak kategorii, a po prawej kwota; [label] tylko tam, gdzie z ekranu nie wynika, co to za kwota. */
@Composable
internal fun AmountRow(icon: @Composable () -> Unit, label: String? = null, amount: @Composable (Modifier) -> Unit) {
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(4.dp)) {
        if (label != null) Text(label, Modifier.fillMaxWidth(), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.End)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            icon()
            amount(Modifier.weight(1f))
        }
    }
}

/** Kwota całego wpisu, największa liczba formularza. */
@Composable
internal fun AmountLine(value: String, onChange: (String) -> Unit, modifier: Modifier, focus: FocusRequester, error: Boolean, label: String = "Kwota, zł", computed: String? = null, last: Boolean = false) =
    NumberLine(label, value, onChange, "zł", modifier, size = 52, minWidth = 200.dp, bigUnit = true, computed = computed, error = error, last = last, focus = focus)

/** Przebieg, a pod nim ostrzeżenie, gdy wygląda na pomyłkę. */
@Composable
internal fun MileageRow(value: String, onChange: (String) -> Unit, notice: OdometerNotice?, focus: FocusRequester = remember { FocusRequester() }) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberRow("Przebieg") {
            NumberLine(
                "Przebieg, km", value, onChange, "km", it, keyboard = KeyboardType.Number,
                error = notice?.suspicious == true, problem = null, focus = focus,
            )
        }
        FieldNote(hint = null, notice?.takeIf { it.suspicious }?.text)
    }
}

@Composable
private fun RowScope.Labelled(label: String, field: @Composable (Modifier) -> Unit) {
    Column(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
        Text(label, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        field(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Number(
    state: RefuelUiState, field: RefuelField, label: String, unit: String, on: RefuelInput, modifier: Modifier, focus: FocusRequester = remember { FocusRequester() },
    big: Boolean = false, hint: String? = null, next: FocusRequester? = null,
) {
    val text = state.form.text(field)
    val computed = state.computed?.takeIf { it.field == field }?.text
    val name = if (computed != null) "$label (policzone)" else label
    val error = text.isNotBlank() && state.form.value(field) == null
    if (big) AmountLine(text, { on.set(field, it) }, modifier, focus, error, name, computed) else NumberLine(
        name, text, { on.set(field, it) }, unit, modifier, size = 36, minWidth = 92.dp, centered = true, computed = computed, hint = hint, error = error, focus = focus, next = next,
    )
}
