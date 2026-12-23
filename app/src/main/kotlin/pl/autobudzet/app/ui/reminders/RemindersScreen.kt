package pl.autobudzet.app.ui.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.QuickAdd
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.core.Mileage
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.ReminderStatus
import pl.autobudzet.core.estimateMileage
import pl.autobudzet.core.sortReminders
import pl.autobudzet.core.status
import pl.autobudzet.core.whenText
import java.time.LocalDate

data class RemindersUiState(val mileage: Mileage?, val list: List<ReminderStatus>)

class RemindersViewModel(repository: EntryRepository, today: () -> LocalDate = LocalDate::now) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<RemindersUiState?> = combine(repository.entries, repository.reminders) { entries, reminders ->
        val mileage = estimateMileage(entries, today())
        RemindersUiState(mileage, sortReminders(reminders.map { it.status(mileage, today()) }))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** [onOpen] z null otwiera nowy termin. */
@Composable
fun RemindersScreen(state: RemindersUiState?, onAdd: (QuickAdd) -> Unit, onTab: (AppTab) -> Unit, onOpen: (Long?) -> Unit) {
    TabScaffold(AppTab.REMINDERS, onTab, onAdd) {
        if (state != null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
                state.mileage?.let {
                    val label = if (it.perDay == null) "Ostatni przebieg" else "Przewidywany przebieg"
                    Text("$label: ${Numbers.km(it.km)} km", Modifier.padding(bottom = 14.dp), color = App.colors.secondary, fontSize = 16.sp)
                }
                if (state.list.isEmpty()) {
                    Text(
                        "Nie ma jeszcze terminów. Dodaj przegląd, ubezpieczenie albo wymianę oleju, a telefon przypomni o nich na czas.",
                        color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp,
                    )
                }
                if (state.list.isNotEmpty()) NotificationsOff(Modifier.padding(bottom = 14.dp))
                state.list.forEach { ReminderRow(it) { onOpen(it.reminder.id) } }
                PillButton("Dodaj termin", { onOpen(null) }, Modifier.padding(top = 20.dp), primary = false, minHeight = 52.dp, icon = AppIcons.Plus)
            }
        }
    }
}

@Composable
private fun ReminderRow(status: ReminderStatus, onClick: () -> Unit) {
    val near = status.stage != ReminderStage.NONE
    val ink = if (near) Color.White else App.colors.ink
    val shape = RoundedCornerShape(20.dp)
    val frame = if (near) Modifier.padding(vertical = 4.dp).clip(shape).background(App.colors.accent) else Modifier
    Row(
        frame.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = if (near) 16.dp else 0.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(status.reminder.name, color = ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(details(status), color = if (near) Color.White else App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
        }
        val (number, unit) = left(status) ?: return@Row
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                number, Modifier.alignByBaseline(), color = ink, fontSize = if (near) 38.sp else 28.sp, letterSpacing = (-0.03).em, fontWeight = FontWeight.Light,
            )
            if (unit.isNotEmpty()) Text(unit, Modifier.alignByBaseline(), color = ink, fontSize = 14.sp)
        }
    }
    if (!near) HorizontalDivider(color = App.colors.line)
}

/** „3.12.2027 lub 98 790 km”, a dla samego przebiegu także „za 5 680 km”. */
private fun details(status: ReminderStatus): String {
    val left = status.kmLeft?.takeIf { it > 0 && status.reminder.date == null }
    return status.reminder.whenText() + left?.let { ", za ${Numbers.km(it)} km" }.orEmpty()
}

/** Duża liczba i jej jednostka; null, gdy nie ma żadnego odczytu licznika. */
private fun left(status: ReminderStatus): Pair<String, String>? {
    val days = status.daysLeft
    val km = status.kmLeft
    return when {
        days != null && days < 0 -> "${-days}" to "${dayWord(-days)} po terminie"
        km != null && km < 0 -> Numbers.km(-km) to "km po terminie"
        days == 0 -> "dziś" to ""
        days != null -> (if (status.estimated) "ok. $days" else "$days") to dayWord(days)
        km != null -> Numbers.km(km) to "km"
        else -> null
    }
}

private fun dayWord(days: Int) = if (days == 1) "dzień" else "dni"
