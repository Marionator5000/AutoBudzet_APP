package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.Landscape
import pl.autobudzet.app.ui.theme.LocalPlotHeight
import pl.autobudzet.app.ui.theme.MARGIN

/** Część z wykresem: ma przycisk, który otwiera go na całym ekranie. [picked] to dotknięta wartość jednym zdaniem, bo [below] zostaje pod małym wykresem. */
@Composable
internal fun ChartSection(
    title: String, side: (@Composable () -> Unit)? = null, legend: (@Composable () -> Unit)? = null, picked: String? = null, below: @Composable ColumnScope.() -> Unit = {}, chart: @Composable () -> Unit,
) {
    var big by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                SectionName(title)
                side?.invoke()
            }
            // Przycisk jest większy niż znak, żeby łatwo w niego trafić, a nagłówek nie urósł
            Box(Modifier.size(22.dp), Alignment.Center) {
                IconButton({ big = true }, Modifier.requiredSize(48.dp)) { Icon(AppIcons.Enlarge, "Powiększ wykres: $title", Modifier.size(22.dp), App.colors.ink) }
            }
        }
        legend?.invoke()
        chart()
        below()
    }
    if (big) BigChart(title, side, legend, picked, chart) { big = false }
}

@Composable
private fun BigChart(title: String, side: (@Composable () -> Unit)?, legend: (@Composable () -> Unit)?, picked: String?, chart: @Composable () -> Unit, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Landscape()
        Column(
            Modifier.fillMaxSize().background(App.colors.background).semantics { paneTitle = title }.safeDrawingPadding().padding(start = MARGIN, end = MARGIN, top = 6.dp, bottom = 10.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), Arrangement.spacedBy(18.dp), Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.semantics { heading() }, color = App.colors.ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
                    if (picked != null) Text(picked, color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    side?.invoke()
                    legend?.invoke()
                }
                IconButton(onClose, Modifier.size(48.dp)) { Icon(AppIcons.Close, "Zamknij", tint = App.colors.ink) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Pod wykresem są jeszcze nazwy miesięcy i lat
                val names = with(LocalDensity.current) { 17.sp.toDp() } * 2.5f + 8.dp
                CompositionLocalProvider(LocalPlotHeight provides (maxHeight - names).coerceAtLeast(110.dp)) { chart() }
            }
        }
    }
}
