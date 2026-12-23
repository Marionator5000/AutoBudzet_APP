package pl.autobudzet.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.entryOrder

enum class AppTab(val label: String, val icon: ImageVector) {
    HISTORY("Historia", AppIcons.Rows), STATS("Statystyki", AppIcons.Chart), REMINDERS("Terminy", AppIcons.Clock), MORE("Więcej", AppIcons.Dots)
}

/** Pasek na górze: które auto i jaki ma ostatni znany przebieg. */
data class CarLine(val name: String, val km: Int)

fun carLine(car: Car, entries: List<Entry>): CarLine =
    CarLine(car.name, entries.filter { it.odometerKm != null }.maxWithOrNull(entryOrder)?.odometerKm ?: car.startOdometerKm)

class CarLineViewModel(repository: EntryRepository) : ViewModel() {
    val state: StateFlow<CarLine?> = combine(repository.car, repository.entries) { car, entries -> car?.let { carLine(it, entries) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** To, co robią wspólne części czterech zakładek. */
class TabActions(val car: CarLine?, val onCar: () -> Unit, val onTab: (AppTab) -> Unit, val onAdd: (QuickAdd) -> Unit)

private val plusSize = 72.dp

/** Tyle koła z plusem wystaje nad menu. */
private val plusAbove = 30.dp

/** Odstęp na końcu przewijanych ekranów, żeby koło nie zasłaniało ostatniego wiersza. */
val PLUS_SPACE = 44.dp

/** Rama głównych ekranów: auto u góry, a menu i koło z plusem na dole, zawsze w tych samych miejscach. */
@Composable
fun TabScaffold(tab: AppTab, actions: TabActions, above: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize()) {
                CarBar(actions.car, actions.onCar)
                Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    Box(Modifier.weight(1f).fillMaxWidth(), content = content)
                    above()
                }
            }
            if (open) {
                BackHandler { open = false }
                // Przyciemnia ekran; dotknięcie obok dymku go zamyka
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Zamknij") { open = false },
                )
                AddBubble(Modifier.align(Alignment.BottomCenter).padding(bottom = plusAbove + 6.dp)) {
                    open = false
                    actions.onAdd(it)
                }
            }
        }
        BottomBar(tab, actions.onTab, open) { open = !open }
    }
}

@Composable
private fun CarBar(car: CarLine?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(App.colors.surface).clickable(onClickLabel = "Dane auta", onClick = onClick)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 38.dp).padding(horizontal = 20.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Car, contentDescription = null, Modifier.size(20.dp), App.colors.ink)
        Text(
            car?.name.orEmpty(), Modifier.weight(1f), color = App.colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (car != null) Text("${Numbers.km(car.km)} km", color = App.colors.secondary, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun BottomBar(tab: AppTab, onTab: (AppTab) -> Unit, open: Boolean, onPlus: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(App.colors.surface), Alignment.TopCenter) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 8.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTab.entries.forEachIndexed { i, item ->
                // Miejsce na koło w środku
                if (i == AppTab.entries.size / 2) Box(Modifier.width(plusSize + 4.dp))
                val color = if (item == tab) App.colors.accentInk else App.colors.secondary
                Column(
                    Modifier.weight(1f).selectable(item == tab, role = Role.Tab) { onTab(item) }.heightIn(min = 68.dp).padding(vertical = 8.dp),
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(item.icon, contentDescription = null, Modifier.size(26.dp), color)
                    Text(
                        item.label, color = color, autoSize = TextAutoSize.StepBased(9.sp, 12.sp, 0.5.sp),
                        fontWeight = if (item == tab) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
        PlusButton(open, onPlus)
    }
}

@Composable
private fun PlusButton(open: Boolean, onClick: () -> Unit) {
    FloatingActionButton(onClick, Modifier.offset(y = -plusAbove).size(plusSize), CircleShape, App.colors.accent, Color.White) {
        Icon(if (open) AppIcons.Cross else AppIcons.Plus, if (open) "Zamknij" else "Dodaj wpis", Modifier.size(34.dp))
    }
}
