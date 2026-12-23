package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.LineChart
import pl.autobudzet.app.ui.theme.MonthBars
import pl.autobudzet.app.ui.theme.Segments
import pl.autobudzet.app.ui.theme.ShareBars
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Stats

@Composable
fun StatsScreen(state: StatsUiState?, today: LocalDate, model: StatsViewModel, actions: TabActions) {
    TabScaffold(AppTab.STATS, actions) {
        if (state != null) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = PLUS_SPACE),
                Arrangement.spacedBy(16.dp),
            ) {
                Segments(StatsMode.entries, state.mode, StatsMode::label, model::setMode)
                PeriodPicker(state, today, model)
                Summary(state.stats)
                if (state.stats.hasPurchase) CheckRow("Licz też zakup auta", state.withPurchase, model::setWithPurchase)
                Charts(state.stats, today, state.withPurchase)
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
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Arrow(AppIcons.Back, "Poprzedni okres", true, model::previous)
            Text(state.label, Modifier.weight(1f), color = App.colors.ink, fontSize = 19.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Arrow(AppIcons.Forward, "Następny okres", state.hasNext, model::next)
        }
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = App.colors.ink, disabledContentColor = App.colors.line)
    IconButton(onClick, Modifier.size(52.dp), enabled, colors) { Icon(icon, label, Modifier.size(26.dp)) }
}

@Composable
private fun Summary(stats: Stats) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BigNumber("${Numbers.money(stats.totalGr)} zł")
            // Przy dwóch kosztach kilometra brakuje miejsca na trzecią liczbę
            if (stats.hasPurchase && stats.km != null) Text("${Numbers.km(stats.km!!)} km", color = App.colors.secondary, fontSize = 17.sp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Figure(stats.mlPer100Km?.let(Numbers::consumption), "l/100 km", Modifier.weight(1f))
            if (stats.hasPurchase) {
                Figure(stats.grPerKm?.let(Numbers::money), "zł/km jazda", Modifier.weight(1f))
                Figure(stats.grPerKmWithPurchase?.let(Numbers::money), "zł/km z zakupem", Modifier.weight(1.2f))
            } else {
                Figure(stats.grPerKm?.let(Numbers::money), "zł/km", Modifier.weight(1f))
                Figure(stats.km?.let(Numbers::km), "km", Modifier.weight(1f))
            }
        }
    }
}

/** Liczba z jednostką pod spodem; kreska, gdy danych jest za mało. */
@Composable
private fun Figure(value: String?, unit: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = false) {}, Arrangement.spacedBy(2.dp)) {
        BigNumber(value ?: "–", size = 32)
        Text(unit, color = App.colors.secondary, fontSize = 14.sp)
    }
}

@Composable
private fun Charts(stats: Stats, today: LocalDate, withPurchase: Boolean) {
    if (stats.groups.isEmpty() && stats.prices.isEmpty()) {
        Text(if (stats.hasPurchase && !withPurchase) "Poza zakupem auta nie ma wpisów w tym okresie." else "Brak wpisów w tym okresie.", color = App.colors.secondary, fontSize = 17.sp)
        return
    }
    if (stats.months.size > 1) Section("Koszty miesięczne, zł") { MonthBars(stats.months, YearMonth.from(today)) }
    if (stats.prices.isNotEmpty()) {
        Section("Spalanie, l/100 km") {
            if (stats.consumption.isEmpty()) {
                Text("Za mało danych. Potrzebne są dwa tankowania do pełna.", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)
            } else {
                LineChart("Spalanie", stats.consumption, App.colors.accentInk, Numbers::consumption)
            }
        }
        Section("Cena paliwa, zł/l") { LineChart("Cena paliwa", stats.prices, App.colors.ink, Numbers::price) }
    }
    if (stats.groups.isNotEmpty()) Section("Na co poszły pieniądze") { ShareBars(stats.groups) }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.semantics { heading() }, color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        content()
    }
}
