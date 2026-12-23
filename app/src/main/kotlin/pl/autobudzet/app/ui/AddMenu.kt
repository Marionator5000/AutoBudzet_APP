package pl.autobudzet.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.app.ui.theme.AppTabs

/** Trzy przyciski w dymku nad kołem z plusem. */
enum class QuickAdd(val label: String) { CAR_WASH("Myjnia"), REFUEL("Tankowanie"), OTHER("Pozostałe") }

private val buttonSize = 76.dp
private val buttonMargin = 10.dp

/** Rama głównych ekranów: zakładki u góry i koło z plusem na dole, zawsze w tych samych miejscach. */
@Composable
fun TabScaffold(tab: AppTab, onTab: (AppTab) -> Unit, onAdd: (QuickAdd) -> Unit, above: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(App.colors.background)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            AppTabs(tab, onTab, Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), content = content)
            above()
            Spacer(Modifier.height(buttonSize + buttonMargin * 2))
        }
        if (open) {
            BackHandler { open = false }
            // Przyciemnia ekran; dotknięcie obok dymku go zamyka
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Zamknij") { open = false },
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (open) {
                AddBubble {
                    open = false
                    onAdd(it)
                }
            }
            FloatingActionButton({ open = !open }, Modifier.padding(vertical = buttonMargin).size(buttonSize), CircleShape, App.colors.accent, Color.White) {
                Icon(if (open) AppIcons.Cross else AppIcons.Plus, if (open) "Zamknij" else "Dodaj wpis", Modifier.size(36.dp))
            }
        }
    }
}

@Composable
private fun AddBubble(onPick: (QuickAdd) -> Unit) {
    Column(
        Modifier.width(270.dp).clip(RoundedCornerShape(26.dp)).background(App.colors.bubble).padding(vertical = 10.dp),
    ) {
        BubbleRow(QuickAdd.CAR_WASH, AppIcons.Drop, App.colors.secondary, onPick)
        BubbleRow(QuickAdd.REFUEL, AppIcons.Pump, App.colors.accent, onPick)
        BubbleRow(QuickAdd.OTHER, AppIcons.Grid, App.colors.ink, onPick)
    }
    val color = App.colors.bubble
    Canvas(Modifier.size(28.dp, 14.dp)) {
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }, color)
    }
}

@Composable
private fun BubbleRow(item: QuickAdd, icon: ImageVector, circle: Color, onPick: (QuickAdd) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onPick(item) }.heightIn(min = 72.dp).padding(horizontal = 22.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).background(circle, CircleShape), Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(27.dp), if (circle == App.colors.accent) Color.White else App.colors.background)
        }
        Text(item.label, color = App.colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}
