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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.days
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.CategorySuggester
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Mileage
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.ReminderStatus
import pl.autobudzet.core.currentMileage
import pl.autobudzet.core.plural
import pl.autobudzet.core.sortReminders
import pl.autobudzet.core.status
import pl.autobudzet.core.whenText

/** [formerSince] jest wypełnione przy dawnym aucie, o którym aplikacja już nie przypomina. */
data class RemindersUiState(val mileage: Mileage?, val list: List<ReminderStatus>, val formerSince: LocalDate? = null)

class RemindersViewModel(repository: EntryRepository, today: () -> LocalDate = LocalDate::now) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<RemindersUiState?> = combine(repository.current, repository.reminders, days(today)) { current, reminders, day ->
        val (car, entries) = current ?: return@combine null
        val mileage = currentMileage(car, entries, day)
        RemindersUiState(mileage, sortReminders(reminders.map { it.status(mileage, day) }), car.former?.since)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** [onOpen] z null otwiera nowy termin; [onDone] załatwia wskazany i proponuje wpis w historii. */
@Composable
fun RemindersScreen(state: RemindersUiState?, actions: TabActions, onOpen: (Long?) -> Unit, onDone: (Long) -> Unit) {
    var finishing by rememberSaveable { mutableStateOf<Long?>(null) }
    TabScaffold(AppTab.REMINDERS, actions) {
        if (state == null) Waiting()
        if (state != null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = MARGIN, bottom = PLUS_SPACE)) {
                state.formerSince?.let {
                    Text(
                        "To dawne auto, od ${Dates.full(it)}. O jego terminach już nie przypominam.", Modifier.padding(bottom = 16.dp),
                        color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp,
                    )
                }
                val nearest = state.list.firstOrNull()
                if (nearest == null) {
                    Text(
                        "Nie ma jeszcze terminów. Dodaj przegląd, ubezpieczenie albo wymianę oleju, a telefon przypomni o nich na czas.",
                        color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp,
                    )
                } else {
                    if (state.formerSince == null) NotificationsOff(Modifier.padding(bottom = 14.dp))
                    Nearest(nearest, { onOpen(nearest.reminder.id) }) { finishing = nearest.reminder.id }
                    state.list.drop(1).forEach { ReminderRow(it) { onOpen(it.reminder.id) } }
                }
                PillButton("Dodaj termin", { onOpen(null) }, Modifier.padding(top = 14.dp), primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
                state.mileage?.let {
                    val label = if (it.perDay == null) "Ostatni przebieg" else "Przewidywany przebieg"
                    Text("$label: ${Numbers.km(it.km)} km", Modifier.padding(top = 16.dp), color = App.colors.secondary, fontSize = 15.sp)
                }
            }
        }
    }
    state?.list?.find { it.reminder.id == finishing }?.reminder?.let { reminder ->
        val next = if (reminder.repeatMonths != null || reminder.repeatKm != null) "Termin przesunie się na następny." else "Ten termin się nie powtarza, więc zniknie z listy."
        Question("${reminder.name}: zrobione?", next, "Zrobione", "Wróć", onYes = { finishing = null; onDone(reminder.id) }) { finishing = null }
    }
}

/** Najbliższy termin: ile zostało, dużą liczbą, a pod spodem czego dotyczy. */
@Composable
private fun Nearest(status: ReminderStatus, onOpen: () -> Unit, onDone: () -> Unit) {
    val near = status.stage != ReminderStage.NONE
    Text("Najbliższy termin", color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    left(status)?.let { BigNumber(it, Modifier.padding(top = 10.dp), color = if (near) App.colors.accentInk else App.colors.ink) }
    Column(
        Modifier.padding(top = 14.dp, bottom = 8.dp).fillMaxWidth().clip(AppShape).background(App.colors.card).clickable(onClick = onOpen).padding(CARD_PADDING),
        Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ReminderIcon(status.reminder.name)
            NameAndDate(status, Modifier.weight(1f))
        }
        PillButton("Zrobione", onDone, Modifier.fillMaxWidth(), primary = false, minHeight = 52.dp)
    }
}

@Composable
private fun ReminderRow(status: ReminderStatus, onClick: () -> Unit) {
    val near = status.stage != ReminderStage.NONE
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 67.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        ReminderIcon(status.reminder.name)
        NameAndDate(status, Modifier.weight(1f))
        left(status)?.let {
            Text(it, color = if (near) App.colors.accentInk else App.colors.ink, fontSize = 17.sp, fontWeight = if (near) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
    HorizontalDivider(color = App.colors.line)
}

@Composable
private fun NameAndDate(status: ReminderStatus, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Text(status.reminder.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
        Text(details(status), color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
    }
}

private val suggester by lazy { CategorySuggester(BuiltInCategories.all, emptyList()) }

/** Termin nie ma kategorii, więc ikonę dobiera z nazwy, tak jak podpowiedź przy wydatku. */
@Composable
private fun ReminderIcon(name: String) {
    val category = remember(name) {
        val id = ReminderTemplate.entries.find { it.label == name }?.categoryId
        BuiltInCategories.all.find { it.id == id } ?: suggester.suggest(name).firstOrNull()?.category
    }
    CategoryIcon(category)
}

/** „3.12.2027 lub 98 790 km”, a dla samego przebiegu także „za 5 680 km”. */
private fun details(status: ReminderStatus): String {
    val left = status.kmLeft?.takeIf { it > 0 && status.reminder.date == null && status.daysLeft != null }
    return status.reminder.whenText() + left?.let { ", za ${Numbers.km(it)} km" }.orEmpty()
}

/** „za 12 dni”, „dziś”, „3 dni po terminie”; null, gdy nie ma żadnego odczytu licznika. */
private fun left(status: ReminderStatus): String? {
    val days = status.daysLeft
    val km = status.kmLeft
    return when {
        days != null && days < 0 -> "${plural(-days, "dzień", "dni", "dni")} po terminie"
        km != null && km < 0 -> "${Numbers.km(-km)} km po terminie"
        days == 0 -> "dziś"
        days == 1 && !status.estimated -> "jutro"
        days != null -> "za ${if (status.estimated) "ok. " else ""}${plural(days, "dzień", "dni", "dni")}"
        km != null -> "za ${Numbers.km(km)} km"
        else -> null
    }
}
