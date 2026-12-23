package pl.autobudzet.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.core.BuiltInCategories

/** Trzy przyciski w dymku nad kołem z plusem. */
enum class QuickAdd(val label: String) { CAR_WASH("Myjnia"), REFUEL("Tankowanie"), OTHER("Pozostałe") }

@Composable
fun AddBubble(modifier: Modifier, onPick: (QuickAdd) -> Unit) {
    val color = App.colors.background
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.width(270.dp).clip(RoundedCornerShape(26.dp)).background(color).padding(vertical = 10.dp)) {
            BubbleRow(QuickAdd.CAR_WASH, AppIcons.Drop, BuiltInCategories.UPKEEP, onPick)
            BubbleRow(QuickAdd.REFUEL, AppIcons.Pump, BuiltInCategories.FUEL, onPick)
            BubbleRow(QuickAdd.OTHER, AppIcons.Grid, BuiltInCategories.OTHER, onPick)
        }
        Canvas(Modifier.size(28.dp, 14.dp)) {
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }, color)
        }
    }
}

@Composable
private fun BubbleRow(item: QuickAdd, icon: ImageVector, mainId: Long, onPick: (QuickAdd) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onPick(item) }.heightIn(min = 72.dp).padding(horizontal = 22.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
    ) {
        RoundIcon(icon, CategoryLook.of(mainId), 50.dp)
        Text(item.label, color = App.colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}
