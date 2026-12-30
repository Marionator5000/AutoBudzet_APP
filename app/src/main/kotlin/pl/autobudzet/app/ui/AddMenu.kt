package pl.autobudzet.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.FontUpTo
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.core.BuiltInCategories

/** Przyciski w półkolu nad kołem z plusem, od lewej; [degrees] to miejsce na łuku, od prawej strony. */
enum class QuickAdd(val label: String, val icon: ImageVector, val mainId: Long, val degrees: Double) {
    CAR_WASH("Myjnia", AppIcons.Drop, BuiltInCategories.UPKEEP, 152.0),
    REFUEL("Tankowanie", AppIcons.Pump, BuiltInCategories.FUEL, 111.0),
    PARKING("Parking", AppIcons.Parking, BuiltInCategories.ROADS, 69.0),
    OTHER("Pozostałe", AppIcons.Grid, BuiltInCategories.OTHER, 28.0),
}

/** Promień białego tła; na bokach wychodzi trochę poza ekran. */
private val back = 224.dp

/** Promień łuku, na którym leżą środki ikon. */
private val arc = 172.dp

/** Na takiej szerokości wszystko się mieści; na węższym ekranie przyciski są bliżej siebie. */
private val fits = 400.dp
private val iconSize = 64.dp
private val labelSize = 24.dp

/** Białe półkole ze środkiem w kole z plusem, czyli [below] poniżej dolnego brzegu. Na wąskim ekranie jest mniejsze. */
@Composable
fun AddArc(below: Dp, modifier: Modifier, onPick: (QuickAdd) -> Unit) {
    val color = App.colors.background
    BoxWithConstraints(modifier.fillMaxWidth(), Alignment.BottomCenter) {
        val scale = minOf(1f, maxWidth / fits)
        val radius = back * scale
        Canvas(Modifier.fillMaxWidth().height(radius - below).clipToBounds()) { drawCircle(color, radius.toPx(), Offset(size.width / 2, size.height + below.toPx())) }
        QuickAdd.entries.forEach { item ->
            val angle = Math.toRadians(item.degrees)
            val x = arc * scale * cos(angle).toFloat()
            val y = arc * scale * sin(angle).toFloat() - below
            // Na łuku leży środek ikony, a podpis jest pod nią
            Column(
                Modifier.offset(x, -(y - iconSize / 2 - labelSize)).clip(AppShape).clickable(role = Role.Button) { onPick(item) }.size(76.dp, iconSize + labelSize),
                Arrangement.Top, Alignment.CenterHorizontally,
            ) {
                RoundIcon(item.icon, CategoryLook.of(item.mainId), iconSize)
                // Na łuku nie ma miejsca na większe litery
                FontUpTo(1.3f) {
                    Text(item.label, color = App.colors.ink, autoSize = TextAutoSize.StepBased(10.sp, 13.sp, 0.5.sp), lineHeight = 1.2.em, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
