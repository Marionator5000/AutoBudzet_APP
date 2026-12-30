package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.DateDialog
import pl.autobudzet.app.ui.theme.DialogButton
import pl.autobudzet.app.ui.theme.TimeDialog
import pl.autobudzet.core.Dates

/** Strzałka na pasku dnia; bez [onClick] jest wyszarzona. */
internal class DayArrow(val label: String, val onClick: (() -> Unit)?)

/** Zwykle dzień i godzina ([dayText]), a po bokach strzałki. Taki sam pasek jest w podglądzie i w formularzach. */
@Composable
internal fun DayBar(text: String, back: DayArrow, forward: DayArrow, middle: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth().background(App.colors.card, AppShape), verticalAlignment = Alignment.CenterVertically) {
        Arrow(AppIcons.Back, back)
        Box(Modifier.weight(1f).then(middle).heightIn(min = 48.dp), Alignment.Center) {
            Text(text, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
        Arrow(AppIcons.Forward, forward)
    }
}

internal fun dayText(date: LocalDate, time: LocalTime?) = Dates.long(date) + time?.let { ", ${Dates.time(it)}" }.orEmpty()

@Composable
private fun Arrow(icon: ImageVector, arrow: DayArrow) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = App.colors.ink, disabledContentColor = App.colors.bar)
    IconButton({ arrow.onClick?.invoke() }, enabled = arrow.onClick != null, colors = colors) { Icon(icon, arrow.label, Modifier.size(22.dp)) }
}

/**
 * Dzień wpisu w formularzu: strzałki zmieniają go o jeden, a dotknięcie otwiera kalendarz, z którego można przejść do godziny.
 * [time] to GG:MM albo pusty tekst, a bez [onTime] liczy się tylko dzień. Przyszłych dni nie da się wybrać.
 */
@Composable
internal fun DayField(date: LocalDate, time: String, today: LocalDate, onDate: (LocalDate) -> Unit, onTime: ((LocalTime?) -> Unit)? = null) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var timing by rememberSaveable { mutableStateOf(false) }
    val known = time.ifEmpty { null }?.let(LocalTime::parse)
    DayBar(
        dayText(date, known), DayArrow("Dzień wcześniej") { onDate(date.minusDays(1)) }, DayArrow("Dzień później", { onDate(date.plusDays(1)) }.takeIf { date < today }),
        Modifier.clip(AppShape).clickable(onClickLabel = if (onTime == null) "Zmień datę" else "Zmień datę albo godzinę", role = Role.Button) { picking = true }
            .semantics { contentDescription = "Data"; stateDescription = dayText(date, known) },
    )
    if (picking) {
        val clock = if (onTime == null) null else DialogButton(if (known == null) "Dodaj godzinę" else "Godzina ${Dates.time(known)}") { picked ->
            if (picked != null && picked != date) onDate(picked)
            timing = true
        }
        DateDialog(date, date, { it <= today }, clock, onDate) { picking = false }
    }
    if (timing && onTime != null) TimeDialog(known, "Godzina wpisu", clearable = true, onTime) { timing = false }
}
