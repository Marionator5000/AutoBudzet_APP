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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.LineChart
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.MonthBars
import pl.autobudzet.app.ui.theme.MonthPart
import pl.autobudzet.app.ui.theme.Segments
import pl.autobudzet.app.ui.theme.ShareBars
import pl.autobudzet.app.ui.theme.carColors
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Stats
import pl.autobudzet.core.plural

@Composable
fun StatsScreen(state: StatsUiState?, today: LocalDate, model: StatsViewModel, actions: TabActions) {
    TabScaffold(AppTab.STATS, actions) {
        if (state != null) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = PLUS_SPACE),
                Arrangement.spacedBy(13.dp),
            ) {
                if (state.cars.isNotEmpty()) CarPicks(state.cars, model::toggleCar)
                Segments(StatsMode.entries, state.mode, StatsMode::label, model::setMode)
                PeriodPicker(state, today, model)
                if (state.several) {
                    Together(state)
                } else {
                    Summary(state.stats)
                }
                if (state.stats.hasPurchase) CheckRow("Licz też zakup auta", state.withPurchase, model::setWithPurchase)
                Charts(state, today)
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
            Text(state.label, Modifier.weight(1f), color = App.colors.ink, fontSize = 19.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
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

@Composable
private fun Summary(stats: Stats) {
    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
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
        BigNumber(value ?: "–", size = 34)
        Text(unit, color = App.colors.secondary, fontSize = 14.sp)
    }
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

private fun carColor(index: Int) = carColors[index % carColors.size]

/** Suma, a pod nią każde auto osobno: wspólne spalanie nic by nie mówiło. */
@Composable
private fun Together(state: StatsUiState) {
    Column {
        BigNumber("${Numbers.money(state.stats.totalGr)} zł")
        Text("${plural(state.cars.count { it.stats != null }, "auto", "auta", "aut")} razem", Modifier.padding(top = 4.dp, bottom = 8.dp), color = App.colors.secondary, fontSize = 17.sp)
        state.cars.forEachIndexed { i, car ->
            val stats = car.stats ?: return@forEachIndexed
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(carColor(i), CircleShape))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(car.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    val details = listOfNotNull(
                        stats.mlPer100Km?.let { "${Numbers.consumption(it)} l/100 km" }, if (state.withPurchase && stats.grPerKmWithPurchase != null) "${Numbers.money(stats.grPerKmWithPurchase!!)} zł/km z zakupem" else stats.grPerKm?.let { "${Numbers.money(it)} zł/km" },
                        stats.km?.let { "${Numbers.km(it)} km" },
                    ).joinToString(" · ").ifEmpty { "za mało danych o przebiegu" }
                    Text(details, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 19.sp)
                }
                Text(Numbers.money(stats.totalGr), color = App.colors.ink, fontSize = 20.sp, letterSpacing = (-0.02).em)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
}

@Composable
private fun Charts(state: StatsUiState, today: LocalDate) {
    val stats = state.stats
    val withPurchase = state.withPurchase
    if (stats.groups.isEmpty() && stats.prices.isEmpty()) {
        Text(if (stats.hasPurchase && !withPurchase) "Poza zakupem auta nie ma wpisów w tym okresie." else "Brak wpisów w tym okresie.", color = App.colors.secondary, fontSize = 17.sp)
        return
    }
    if (stats.months.size > 1) Section("Koszty miesięczne, zł") {
        val parts = if (state.several) state.cars.mapIndexedNotNull { i, car -> car.stats?.let { MonthPart(carColor(i), it.months) } } else emptyList()
        MonthBars(stats.months, YearMonth.from(today), parts)
    }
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
