package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.Segments
import pl.autobudzet.app.ui.theme.TopTabs
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.app.ui.theme.carColors

internal enum class StatsTab(val label: String) { OVERVIEW("Ogółem"), COSTS("Koszty"), FUEL("Paliwo"), DRIVING("Przebieg"), CAR("Auto") }

/** [onOpen] otwiera podgląd wpisu z listy największych wydatków. */
@Composable
fun StatsScreen(state: StatsUiState?, today: LocalDate, model: StatsViewModel, actions: TabActions, onOpen: (Long) -> Unit = {}) {
    var tab by rememberSaveable { mutableStateOf(StatsTab.OVERVIEW) }
    val tabs = rememberSaveableStateHolder()
    TabScaffold(AppTab.STATS, actions) {
        if (state == null) Waiting()
        if (state != null) {
            Column(Modifier.fillMaxSize()) {
                TopTabs(StatsTab.entries, tab, StatsTab::label) { tab = it }
                // Każda zakładka pamięta, dokąd ją przewinięto i co w niej wybrano
                tabs.SaveableStateProvider(tab) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = 13.dp, bottom = PLUS_SPACE),
                        Arrangement.spacedBy(13.dp),
                    ) {
                        if (state.cars.isNotEmpty()) CarPicks(state.cars, model::toggleCar)
                        // Koszt auta liczy się od zakupu, więc okresu się tam nie wybiera
                        if (tab != StatsTab.CAR) {
                            Segments(StatsMode.entries, state.mode, StatsMode::label, model::setMode)
                            PeriodPicker(state, today, model)
                        }
                        when (tab) {
                            StatsTab.OVERVIEW -> OverviewTab(state, today, model, onOpen)
                            StatsTab.COSTS -> CostsTab(state, model, onOpen)
                            StatsTab.FUEL -> FuelTab(state, today, model)
                            StatsTab.DRIVING -> DrivingTab(state, today, model)
                            StatsTab.CAR -> CarTab(state, model)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodPicker(state: StatsUiState, today: LocalDate, model: StatsViewModel) {
    if (state.mode == StatsMode.RANGE) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            DateField("Od", state.period.from, today, model::setFrom, Modifier.weight(1f))
            DateField("Do", state.period.to, today, model::setTo, Modifier.weight(1f))
        }
    } else {
        Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Arrow(AppIcons.Back, "Poprzedni okres", true, model::previous)
            Text(state.label, Modifier.weight(1f), color = App.colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Arrow(AppIcons.Forward, "Następny okres", state.hasNext, model::next)
        }
    }
}

/** Przycisk jest większy niż miejsce na strzałkę, żeby stała na marginesie, a trafiało się w nią łatwo. */
@Composable
private fun Arrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = App.colors.ink, disabledContentColor = App.colors.line)
    Box(Modifier.size(24.dp, 28.dp), Alignment.Center) { IconButton(onClick, Modifier.requiredSize(48.dp), enabled, colors) { Icon(icon, label, Modifier.size(24.dp)) } }
}

/** Auta do zaznaczenia; kwadrat ma kolor auta z wykresu. */
@Composable
private fun CarPicks(cars: List<StatsCar>, onToggle: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cars.forEachIndexed { i, car ->
            val on = car.stats != null
            val color = carColor(i)
            Row(
                Modifier.clip(AppShape).background(App.colors.surface).toggleable(on, role = Role.Checkbox) { onToggle(car.id) }
                    .heightIn(min = 48.dp).padding(start = 14.dp, end = 18.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(22.dp).then(if (on) Modifier.background(color, RoundedCornerShape(7.dp)) else Modifier.border(2.dp, App.colors.secondary, RoundedCornerShape(7.dp))),
                    Alignment.Center,
                ) { if (on) Icon(AppIcons.Check, contentDescription = null, Modifier.size(18.dp), Color.White) }
                Text(car.name, color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun carColor(index: Int) = carColors[index % carColors.size]
