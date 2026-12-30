package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BarPart
import pl.autobudzet.app.ui.theme.MonthBar
import pl.autobudzet.app.ui.theme.MonthChart
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.chartQuiet
import pl.autobudzet.core.Dates
import pl.autobudzet.core.FuelStats
import pl.autobudzet.core.LastTank
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Seasons
import pl.autobudzet.core.plural

private const val FEW_REFUELS = 3
private const val ZLOTY = 100L

/** Spalanie na jednej dziesiątej litra: mniejsza różnica znika po zaokrągleniu. */
private fun tenths(mlPer100Km: Long) = (mlPer100Km + 50) / 100

@Composable
internal fun Refuellings(state: StatsUiState, fuel: FuelStats, today: LocalDate) {
    val average = state.stats.mlPer100Km
    Section("Tankowania") {
        val range = state.tankMl?.let { tank -> average?.takeIf { it > 0 }?.let { (tank * 10.0 / it).roundToLong().toInt() * 10 } }
        Tiles(
            Figure("Zwykle co", fuel.daysBetween?.toString(), if (fuel.daysBetween == 1) "dzień" else "dni"), Figure("Średnio na raz", Numbers.consumption(fuel.volumeMl / fuel.count), "l"),
            Figure("Średnio do zapłaty", Numbers.zloty(fuel.amountGr / fuel.count), "zł"), Figure("Pełny bak wystarcza na", range?.let(Numbers::km), "km"),
        )
        if (state.tankMl == null) Note("Podaj w „Danych auta” pojemność baku, a policzę, na ile kilometrów wystarcza.")
        val last = fuel.lastTanksMl
        if (last != null && average != null && today in state.period) {
            val difference = tenths(last) - tenths(average)
            val than = "niż średnio w tym ${if (state.mode == StatsMode.YEAR) "roku" else "okresie"}"
            Picked("Ostatnie 3 baki", "${Numbers.consumption(last)} l/100 km", if (difference == 0L) "tyle co średnio" else "o ${Numbers.consumption(abs(difference) * 100)} l ${if (difference > 0) "więcej" else "mniej"} $than")
        }
    }
}

/** Paliwo w miesiącach, a w okresie, który trwa, także ile wyjdzie w następnym. */
@Composable
internal fun FuelMonths(state: StatsUiState, fuel: FuelStats, today: LocalDate, model: StatsViewModel) {
    val months = fuel.months
    if (months.size < 2) return
    val (touched, touch) = rememberPick("paliwo ${state.label}")
    val selected = state.month ?: touched?.let(YearMonth::parse)?.takeIf { on -> months.any { it.month == on } } ?: months.last { it.amountGr > 0 }.month
    val month = months.find { it.month == selected }
    // Miesiąc, który trwa, i ten, w którym zaczęła się historia, zaniżałyby średnią
    val started = months.first().month > YearMonth.from(state.chartPeriod.from)
    val whole = months.drop(if (started) 1 else 0).filter { it.month < YearMonth.from(today) }
    val average = whole.takeIf { it.size >= 2 }?.let { all -> all.sumOf { it.amountGr } / all.size }
    ChartSection(
        "Paliwo w miesiącach", average?.let { { Average("${Numbers.zloty(it)} zł") } }, picked = month?.let { "${Dates.month(it.month)}: ${Numbers.money(it.amountGr)} zł" },
        below = {
            if (state.month == null && month != null) {
                val km = state.chart.drives.find { it.month == month.month }?.km?.takeIf { it > 0 }
                val detail = if (month.count == 0) listOf("Bez tankowania w tym miesiącu.") else listOfNotNull("${Numbers.consumption(month.volumeMl)} l", plural(month.count, "tankowanie", "tankowania", "tankowań"), km?.let { "${Numbers.km(it)} km" })
                Picked(Dates.month(month.month), "${Numbers.money(month.amountGr)} zł", detail.joinToString())
            }
            val next = fuel.nextMonthGr?.takeIf { state.month == null }?.let { Figure("${Dates.month(YearMonth.from(today).plusMonths(1)).substringBefore(' ')}, około", Numbers.zloty(it), "zł") }
            val daily = fuel.mlPerDay?.takeIf { state.month == null }?.let { Figure("Litry na dzień", Numbers.consumption(it), "l") }
            val tiles = listOfNotNull(next, daily)
            if (tiles.isNotEmpty()) Tiles(*tiles.toTypedArray())
        },
    ) {
        val bars = months.map { MonthBar(it.month, listOf(BarPart(if (it.month == selected) App.colors.accent else chartQuiet, it.amountGr))) }
        MonthChart(bars, "Paliwo w miesiącach", ZLOTY, Numbers::zloty, selected, if (state.month == null) ({ touch(it.toString()) }) else model::showMonth, average) { "${Numbers.zloty(it)} zł" }
    }
}

@Composable
internal fun LastTankScales(state: StatsUiState, last: LastTank) {
    if (last == LastTank()) return
    Section("Ostatni bak na tle ${if (state.mode == StatsMode.YEAR) "roku" else "okresu"}") {
        last.mlPer100Km?.takeIf { tenths(it.low) != tenths(it.high) }?.let { Scale("Spalanie", it, "l/100 km", Numbers::consumption, "Po lewej najlepszy bak, po prawej najgorszy.") }
        last.grPerKm?.let { Scale("Paliwo na kilometr", it, "zł", Numbers::money) }
        last.priceMilli?.let { Scale("Cena litra", it, "zł", { milli -> Numbers.price((milli + 5) / 10 * 10) }) }
    }
}

@Composable
internal fun FullTanks(fuel: FuelStats) {
    if (fuel.count < FEW_REFUELS) return
    val shape = RoundedCornerShape(7.dp)
    Section("Tankowania do pełna", { Side("${fuel.fullCount} z ${fuel.count}") }) {
        Box(Modifier.fillMaxWidth().height(14.dp).background(App.colors.line, shape)) { Box(Modifier.fillMaxWidth(fuel.fullCount.toFloat() / fuel.count).height(14.dp).background(cheaper, shape)) }
        Note("Spalanie liczy się tylko między tankowaniami do pełna, więc im ich więcej, tym dokładniejszy wynik.")
    }
}

@Composable
internal fun SeasonBars(seasons: Seasons) {
    Section("Latem i zimą") {
        val most = maxOf(seasons.summerMl, seasons.winterMl)
        SeasonBar("Latem", "kwiecień–wrzesień", seasons.summerMl, most, summerColor)
        SeasonBar("Zimą", "październik–marzec", seasons.winterMl, most, winterColor)
        val colder = seasons.winterMl >= seasons.summerMl
        Note(if (tenths(seasons.summerMl) == tenths(seasons.winterMl)) "Latem i zimą auto pali tyle samo." else "${if (colder) "Zimą" else "Latem"} paliwo kosztowało przez to ${Numbers.zloty(seasons.extraGr)} zł więcej.")
    }
}

@Composable
private fun SeasonBar(name: String, months: String, mlPer100Km: Long, most: Long, color: Color) {
    val shape = RoundedCornerShape(4.dp)
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(
                buildAnnotatedString { append("$name "); withStyle(SpanStyle(color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Normal)) { append(months) } },
                Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
            )
            Text("${Numbers.consumption(mlPer100Km)} l/100 km", color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(App.colors.surface, shape)) { Box(Modifier.fillMaxWidth(mlPer100Km.toFloat() / most).height(8.dp).background(color, shape)) }
    }
}

@Composable
internal fun FuelRows(state: StatsUiState, fuel: FuelStats) {
    // Rok jest już na górze ekranu, chyba że zakres obejmuje kilka lat
    fun day(date: LocalDate) = if (state.period.from.year == state.period.to.year) Dates.dayMonth(date) else Dates.long(date)
    val records = fuel.records
    fun at(refuel: Refuel) = listOfNotNull(day(refuel.date), refuel.station?.takeIf { it.isNotBlank() }).joinToString()
    fun price(milli: Long) = "${Numbers.price((milli + 5) / 10 * 10)} zł"
    val differ = records.best != null && Numbers.consumption(records.best!!.mlPer100Km) != Numbers.consumption(records.worst!!.mlPer100Km)
    val rows = listOfNotNull(
        records.best?.takeIf { differ }?.let { Triple("Najoszczędniejszy bak", "${day(it.endDate)}, ${Numbers.km(it.km)} km", "${Numbers.consumption(it.mlPer100Km)} l/100 km") },
        records.worst?.takeIf { differ }?.let { Triple("Najmniej oszczędny bak", "${day(it.endDate)}, ${Numbers.km(it.km)} km", "${Numbers.consumption(it.mlPer100Km)} l/100 km") },
        records.cheapest?.takeIf { it.priceMilli != records.dearest!!.priceMilli }?.let { Triple("Najtańszy litr", at(it), price(it.priceMilli)) },
        records.dearest?.takeIf { it.priceMilli != records.cheapest!!.priceMilli }?.let { Triple("Najdroższy litr", at(it), price(it.priceMilli)) },
        records.biggest?.let { Triple("Największe tankowanie", "${day(it.date)}, ${Numbers.money(it.amountGr)} zł", "${Numbers.litres(it.volumeMl)} l") },
        fuel.co2PerKm?.let { Triple("CO₂ ze spalonego paliwa", "około $it g na kilometr", "${Numbers.km((fuel.co2Grams / 1000).toInt())} kg") },
    ).ifEmpty { return }
    Section("Rekordy") { Column { rows.forEach { (title, detail, value) -> ListRow(title, detail, value) } } }
}
