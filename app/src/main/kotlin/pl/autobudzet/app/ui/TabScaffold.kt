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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.FontUpTo
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.core.Car
import pl.autobudzet.core.Numbers

enum class AppTab(val label: String, val icon: ImageVector) {
    HISTORY("Historia", AppIcons.Rows), STATS("Statystyki", AppIcons.Chart), REMINDERS("Terminy", AppIcons.Clock), MORE("Więcej", AppIcons.Dots)
}

/** To, co robią wspólne części czterech zakładek. [onCar] dostaje numer wybranego auta. */
class TabActions(
    val cars: CarLines, val onCar: (Long) -> Unit, val onTab: (AppTab) -> Unit, val onAdd: (QuickAdd) -> Unit,
)

private val plusSize = 72.dp

/** Tyle koła z plusem wystaje nad menu. */
private val plusAbove = 17.dp

/** Odstęp na końcu przewijanych ekranów, żeby koło nie zasłaniało ostatniego wiersza. */
val PLUS_SPACE = 32.dp

/** Rama głównych ekranów: auto u góry, a menu i koło z plusem na dole, zawsze w tych samych miejscach. */
@Composable
fun TabScaffold(tab: AppTab, actions: TabActions, above: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var carsOpen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize()) {
                CarBar(actions.cars.current, carsOpen) { carsOpen = !carsOpen }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
                        above()
                    }
                    if (carsOpen) {
                        Shade { carsOpen = false }
                        CarPanel(actions.cars, onPick = { carsOpen = false; actions.onCar(it) })
                    }
                }
            }
            if (open) {
                Shade { open = false }
                AddArc(below = plusSize / 2 - plusAbove, Modifier.align(Alignment.BottomCenter)) {
                    open = false
                    actions.onAdd(it)
                }
            }
        }
        BottomBar(tab, { carsOpen = false; actions.onTab(it) }, open) {
            open = !open
            carsOpen = false
        }
    }
}

/** Przyciemnia ekran; dotknięcie obok albo „wstecz” zamyka to, co jest nad nim. */
@Composable
private fun Shade(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Zamknij", onClick = onClose),
    )
}

/** Auto, o którym jest ekran. Z [onClick] otwiera listę aut. */
@Composable
internal fun CarBar(car: CarLine?, open: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().background(App.colors.surface).then(if (onClick == null) Modifier else Modifier.clickable(onClickLabel = if (open) "Zamknij listę aut" else "Zmień auto", onClick = onClick))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 38.dp).padding(horizontal = MARGIN),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Car, contentDescription = null, Modifier.size(20.dp), App.colors.ink)
        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(
                car?.name.orEmpty(), Modifier.weight(1f, fill = false), color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onClick != null) Icon(AppIcons.Forward, contentDescription = null, Modifier.size(15.dp).rotate(if (open) -90f else 90f), App.colors.secondary)
        }
        if (car != null) Text(if (car.former) "dawne auto" else "${Numbers.km(car.km)} km", color = App.colors.secondary, fontSize = 15.sp, maxLines = 1)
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
                val color = if (item == tab) App.colors.accent else App.colors.secondary
                Column(
                    Modifier.weight(1f).selectable(item == tab, role = Role.Tab) { onTab(item) }.heightIn(min = 75.dp).padding(top = 4.dp, bottom = 7.dp),
                    Arrangement.spacedBy(1.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(item.icon, contentDescription = null, Modifier.size(26.dp), color)
                    FontUpTo(1.5f) {
                        Text(
                            item.label, color = color, autoSize = TextAutoSize.StepBased(9.sp, 11.sp, 0.5.sp),
                            fontWeight = if (item == tab) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
                        )
                    }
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
