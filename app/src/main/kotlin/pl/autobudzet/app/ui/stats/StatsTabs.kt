package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.BarPart
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.LinePlot
import pl.autobudzet.app.ui.theme.MonthBar
import pl.autobudzet.app.ui.theme.MonthChart
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.PlotLine
import pl.autobudzet.app.ui.theme.PlotMark
import pl.autobudzet.app.ui.theme.chartQuiet
import pl.autobudzet.app.ui.theme.chartRest
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.ChartPoint
import pl.autobudzet.core.Dates
import pl.autobudzet.core.GroupCost
import pl.autobudzet.core.MonthDrive
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.OdometerHistory
import pl.autobudzet.core.Period
import pl.autobudzet.core.Standing
import pl.autobudzet.core.Stats
import pl.autobudzet.core.WorkKind
import pl.autobudzet.core.YearCompare
import pl.autobudzet.core.chartScale
import pl.autobudzet.core.compared
import pl.autobudzet.core.costPer100Km
import pl.autobudzet.core.labelOrder
import pl.autobudzet.core.lineScale
import pl.autobudzet.core.plural

/** Kwota na podziałce i pod słupkiem: pełne złote. */
private const val ZLOTY = 100L

private const val BIGGEST = 5

/** Od tylu miesięcy jest z czym porównywać. */
private const val FEW_MONTHS = 3

@Composable
internal fun OverviewTab(state: StatsUiState, today: LocalDate, model: StatsViewModel, onOpen: (Long) -> Unit) {
    val stats = state.stats
    Hero(Numbers.money(stats.totalGr), "zł") {
        purchaseNote(state)?.let { Note(it) }
        stats.yearEndGr?.takeIf { !state.several }?.let { Note("Cały rok wyjdzie około ${Numbers.zloty(it)} zł.") }
        comparison(state, today)?.let { (text, more) -> Compared(text, more) }
        if (state.several) Note(together(state))
    }
    if (state.several) {
        CarRows(state) { _, stats ->
            val perKm = if (state.withPurchase && stats.grPerKmWithPurchase != null) "${Numbers.money(stats.grPerKmWithPurchase!!)} zł/km z zakupem" else stats.grPerKm?.let { "${Numbers.money(it)} zł/km" }
            listOfNotNull(stats.mlPer100Km?.let { "${Numbers.consumption(it)} l/100 km" }, perKm, stats.km?.let { "${Numbers.km(it)} km" }) to "${Numbers.money(stats.totalGr)} zł"
        }
    } else {
        // Cały koszt auta jest rozłożony na wszystkie kilometry od zakupu; bez ceny wiadomo tylko, ile za nie zapłacono w tym okresie
        val withCar = state.life?.takeIf { it.priceKnown }?.nowPerKm?.totalGr
        val perKm = Figure("Na kilometr", stats.grPerKm?.let(Numbers::money), "zł", stats.grPerKmWithPurchase?.takeIf { withCar == null || state.month != null }?.let { "z zakupem auta ${Numbers.money(it)} zł" })
        val consumption = Figure("Spalanie", stats.mlPer100Km?.let(Numbers::consumption), "l/100 km")
        val km = Figure("Przejechane", stats.km?.let(Numbers::km), "km")
        if (state.month == null) {
            val average = arrayOf(Figure("Średnio na miesiąc", stats.grPerMonth?.let(Numbers::zloty), "zł"), Figure("Średnio na dzień", stats.grPerDay?.let(Numbers::zloty), "zł"))
            if (withCar == null) Tiles(*average, perKm, km, consumption) else Tiles(*average, perKm, Figure("Na kilometr z autem", Numbers.money(withCar), "zł"), consumption, km)
        } else {
            val fuel = stats.groups.find { it.id == BuiltInCategories.FUEL }?.amountGr ?: 0
            Tiles(km, consumption, perKm, Figure("Paliwo w kosztach", stats.totalGr.takeIf { it > 0 }?.let { percent(fuel, it).removeSuffix("%") }, "%"))
        }
    }
    PurchaseCheck(state, model)
    if (stats.groups.isEmpty()) Nothing(state)
    MonthCosts(state, model)
    if (stats.groups.isNotEmpty()) Shares(stats.groups, stats.totalGr)
    if (state.month == null) stats.standing?.let { Standing(it, stats.hasPurchase) }
    state.compare?.let { YearLines(it, today) }
    if (state.month != null) Biggest(state, onOpen)
}

/** Historia zawsze liczy zakup auta, więc tu trzeba powiedzieć, czy jest w sumie, i podać tę samą kwotę co tam. */
private fun purchaseNote(state: StatsUiState): String? = state.stats.run {
    if (purchaseGr == 0L) null else (if (state.withPurchase) "w tym zakup auta ${Numbers.money(purchaseGr)} zł" else "bez zakupu auta; razem z nim ${Numbers.money(totalGr + purchaseGr)} zł")
}

/** Zdanie pod sumą; druga wartość mówi, czy wydano więcej, a pusta, że nie ma czego chwalić ani ganić. */
private fun comparison(state: StatsUiState, today: LocalDate): Pair<String, Boolean?>? {
    val total = state.stats.totalGr
    state.compare?.let {
        val text = compared(it.nowGr, it.beforeGr, "w ${until(it, today)}") ?: return null
        return text.replaceFirstChar(Char::uppercase) to (it.nowGr > it.beforeGr).takeIf { _ -> it.nowGr != it.beforeGr }
    }
    val usual = state.chart.grPerMonth?.takeIf { state.month != null && state.chart.months.size >= FEW_MONTHS && total > 0 } ?: return null
    val difference = "${Numbers.zloty(abs(total - usual))} zł"
    return when {
        abs(total - usual) < ZLOTY -> "Tyle co zwykle w miesiącu" to null
        total > usual -> "$difference więcej niż zwykle w miesiącu" to true
        // Miesiąc, który trwa, zawsze zaczyna się od „mniej”
        today in state.period -> "Zwykle w miesiącu wychodzi ${Numbers.zloty(usual)} zł" to null
        else -> "$difference mniej niż zwykle w miesiącu" to false
    }
}

/** „2025”, „2025 do tego dnia” albo, gdy auta już nie ma, „2025 do 20 maja”. */
private fun until(compare: YearCompare, today: LocalDate): String {
    val end = compare.now.last().date
    return "${compare.year - 1}" + when (end) {
        LocalDate.of(compare.year, 12, 31) -> ""
        today -> " do tego dnia"
        else -> " do ${Dates.dayMonth(end)}"
    }
}

internal fun together(state: StatsUiState) = "${plural(state.cars.count { it.stats != null }, "auto", "auta", "aut")} razem"

@Composable
private fun PurchaseCheck(state: StatsUiState, model: StatsViewModel) {
    if (state.stats.hasPurchase) CheckRow("Licz też zakup auta", state.withPurchase, model::setWithPurchase)
}

@Composable
private fun Nothing(state: StatsUiState) =
    Note(if (state.stats.hasPurchase && !state.withPurchase) "Poza zakupem auta nie ma wpisów w tym okresie." else "Brak wpisów w tym okresie.")

/** Każde auto osobno: wspólne spalanie nic by nie mówiło. [line] daje szczegóły i kwotę. */
@Composable
internal fun CarRows(state: StatsUiState, line: (StatsCar, Stats) -> Pair<List<String>, String>) {
    Column {
        state.cars.forEachIndexed { i, car ->
            val (details, value) = line(car, car.stats ?: return@forEachIndexed)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(carColor(i), CircleShape))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(car.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    Text(details.joinToString(" · ").ifEmpty { "za mało danych o przebiegu" }, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
                }
                Text(value, color = App.colors.ink, fontSize = 22.sp, letterSpacing = (-0.02).em, maxLines = 1, softWrap = false)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
}

/** Słupki podzielone na zaznaczone auta, w ich kolorach. */
private fun carBars(state: StatsUiState, months: List<YearMonth>, value: (Stats, YearMonth) -> Long): List<MonthBar> =
    months.map { month -> MonthBar(month, state.cars.mapIndexedNotNull { i, car -> car.chart?.let { BarPart(carColor(i), value(it, month)) } }) }

private fun costOf(stats: Stats, month: YearMonth, groupId: Long? = null): Long =
    stats.months.find { it.month == month }?.let { found -> if (groupId == null) found.amountGr else found.groups.find { it.id == groupId }?.amountGr } ?: 0

/** Co dotknięto na wykresie. Wybór ma przy sobie [place], z którego jest, więc po zmianie okresu znika, także gdy zmieniono go na innej zakładce. */
@Composable
internal fun rememberPick(place: String): Pair<String?, (String) -> Unit> {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    return picked?.takeIf { it.substringBefore('|') == place }?.substringAfter('|') to { picked = "$place|$it" }
}

@Composable
private fun rememberMonth(state: StatsUiState): Pair<YearMonth?, (YearMonth) -> Unit> {
    val (picked, pick) = rememberPick(state.label)
    return picked?.let(YearMonth::parse) to { pick(it.toString()) }
}

private val StatsUiState.monthsTitle get() = if (month == null) "Koszty w miesiącach" else "Na tle innych miesięcy"

@Composable
private fun MonthCosts(state: StatsUiState, model: StatsViewModel) {
    val months = state.chart.months
    if (months.size < 2 || months.none { it.amountGr > 0 }) return
    val (touched, touch) = rememberMonth(state)
    val selected = state.month ?: touched?.takeIf { on -> months.any { it.month == on } } ?: months.last { it.amountGr > 0 }.month
    val month = months.find { it.month == selected }
    ChartSection(
        state.monthsTitle, state.chart.grPerMonth?.let { { Average("${Numbers.zloty(it)} zł") } },
        legend = if (!state.several) null else ({ Legend(*state.cars.mapIndexedNotNull { i, car -> car.stats?.let { carColor(i) to car.name } }.toTypedArray()) }),
        picked = month?.let { "${Dates.month(it.month)}: ${Numbers.money(it.amountGr)} zł" },
        below = {
            if (state.month == null && month != null) {
                val detail = if (state.several) state.cars.mapNotNull { car -> car.chart?.let { car.name to costOf(it, month.month) } } else month.groups.map { shortName(it) to it.amountGr }
                Picked(Dates.month(month.month), "${Numbers.money(month.amountGr)} zł", detail.filter { it.second > 0 }.joinToString { (name, gr) -> "$name ${Numbers.zloty(gr)} zł" }.ifEmpty { "Bez kosztów w tym miesiącu." })
            }
        },
    ) {
        val bars = if (state.several) carBars(state, months.map { it.month }) { stats, month -> costOf(stats, month) }
        else months.map { MonthBar(it.month, listOf(BarPart(if (it.month == selected) App.colors.accent else chartQuiet, it.amountGr))) }
        MonthChart(bars, state.monthsTitle, ZLOTY, Numbers::zloty, selected, if (state.month == null) touch else model::showMonth, state.chart.grPerMonth, band = state.several) { "${Numbers.zloty(it)} zł" }
    }
}

/** Dotknięcie kategorii rozwija jej podkategorie. */
@Composable
private fun Shares(groups: List<GroupCost>, totalGr: Long) {
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    Section("Na co poszły pieniądze") {
        if (groups.size > 1) SplitBar(groups)
        Column {
            groups.forEach { group ->
                val on = group.id == open
                val expandable = if (group.parts.isEmpty()) Modifier else {
                    Modifier.clickable(role = Role.Button) { open = if (on) null else group.id }.semantics { stateDescription = if (on) "rozwinięta" else "zwinięta" }
                }
                GroupRow(group.name, group.id, "${Numbers.zloty(group.amountGr)} zł", group.amountGr, groups.first().amountGr, percent(group.amountGr, totalGr), expandable) {
                    if (group.parts.isNotEmpty()) Icon(AppIcons.Forward, contentDescription = null, Modifier.size(14.dp).rotate(if (on) 90f else 0f), App.colors.secondary)
                }
                if (on) Parts(group.parts)
            }
        }
    }
}

@Composable
private fun YearLines(compare: YearCompare, today: LocalDate) {
    val texts = "${compare.year}: ${Numbers.zloty(compare.nowGr)} zł" to "${until(compare, today)}: ${Numbers.zloty(compare.beforeGr)} zł"
    ChartSection("Rok do roku", { Side("suma od stycznia") }, legend = { Legend(App.colors.accent to texts.first, chartQuiet to texts.second) }) {
        val lines = listOf(
            PlotLine(chartQuiet, compare.before.map { it.copy(date = it.date.plusYears(1)) }, listOf(compare.before.lastIndex), labels = false),
            PlotLine(App.colors.accent, compare.now, listOf(compare.now.lastIndex), labels = false),
        )
        LinePlot(lines, "Rok do roku: ${texts.first}, ${texts.second}", Period.year(compare.year), chartScale(0, maxOf(compare.now.last().value, compare.before.last().value), ZLOTY), Numbers::zloty)
    }
}

/** Ile auto kosztuje, gdy stoi, a ile dokłada jazda. */
@Composable
private fun Standing(standing: Standing, hasPurchase: Boolean) {
    Section("Jazda i samo posiadanie", if (hasPurchase) ({ Side("bez zakupu auta") }) else null) {
        val (driving, fixed) = App.colors.accent to chartQuiet
        SplitBar(driving to standing.drivingGr, fixed to standing.fixedGr)
        Legend(driving to "jazda ${Numbers.zloty(standing.drivingGr)} zł", fixed to "posiadanie ${Numbers.zloty(standing.fixedGr)} zł")
        Note("Nawet gdy auto stoi, kosztuje ${Numbers.zloty(standing.fixedPerMonthGr)} zł miesięcznie: tyle wychodzi za ubezpieczenie i formalności. Każde 100 km to do tego ${Numbers.zloty(standing.drivingPer100KmGr)} zł.")
    }
}

/** Paliwo w skali roku jest zawsze takie samo, więc zasłoniłoby resztę; w jednym miesiącu już nie. */
@Composable
private fun Biggest(state: StatsUiState, onOpen: (Long) -> Unit) {
    val withFuel = state.month != null
    val costs = state.stats.costs.filter { withFuel || !it.refuel }.take(BIGGEST)
    if (costs.isEmpty()) return
    Section("Największe wydatki", if (withFuel) null else ({ Side("bez paliwa") })) {
        Column {
            costs.forEach { cost ->
                val car = state.cars.find { it.id == cost.carId }?.name?.takeIf { state.several }
                ListRow(cost.title, listOfNotNull(Dates.long(cost.date), cost.place, car).joinToString(", "), "${Numbers.money(cost.amountGr)} zł") { onOpen(cost.entryId) }
            }
        }
    }
}

@Composable
internal fun CostsTab(state: StatsUiState, model: StatsViewModel, onOpen: (Long) -> Unit) {
    val stats = state.stats
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    PurchaseCheck(state, model)
    if (stats.groups.isEmpty()) {
        Hero(Numbers.money(0), "zł") { Nothing(state) }
    } else Section("Podział kosztów", { Side(if (state.several) together(state) else state.label) }) {
        Ring(stats.groups, stats.totalGr, Modifier.align(Alignment.CenterHorizontally))
        Column { stats.groups.forEach { group -> ShareRow(group, stats.totalGr, stats.days, group.id == picked) { picked = if (group.id == picked) null else group.id } } }
        Note("Dotknij kategorii, żeby zobaczyć, co się na nią złożyło, i jej koszty w miesiącach.")
    }
    // W pustym miesiącu zostaje tło innych, bo po jego słupku właśnie tu się przeszło
    (stats.groups + state.chart.groups).ifEmpty { null }?.let { groups -> CategoryMonths(state, model, groups.find { it.id == picked } ?: groups.first()) }
    stats.km?.takeIf { it >= 100 }?.let { PerDistance(stats, it) }
    Biggest(state, onOpen)
}

/** Jedna kategoria na tle wszystkich kosztów miesiąca. */
@Composable
private fun CategoryMonths(state: StatsUiState, model: StatsViewModel, group: GroupCost) {
    val months = state.chart.months
    if (months.size < 2) return
    val (touched, touch) = rememberMonth(state)
    val selected = state.month ?: touched
    val color = CategoryLook.of(group.id).ink
    val title = if (state.month == null) "W miesiącach, zł" else "Na tle innych miesięcy, zł"
    val month = months.find { it.month == selected }
    val cost = month?.let { "${Numbers.money(costOf(state.chart, it.month, group.id))} zł" }
    ChartSection(
        title, legend = { Legend(color to group.name, chartRest to "pozostałe") }, picked = month?.let { "${Dates.month(it.month)}: $cost" },
        below = { if (state.month == null && month != null) Picked(Dates.month(month.month), cost!!, "z ${Numbers.money(month.amountGr)} zł wszystkich kosztów w tym miesiącu") },
    ) {
        val bars = months.map { one -> costOf(state.chart, one.month, group.id).let { MonthBar(one.month, listOf(BarPart(color, it), BarPart(chartRest, one.amountGr - it))) } }
        MonthChart(bars, title, ZLOTY, Numbers::zloty, selected, if (state.month == null) touch else model::showMonth, band = true) { "${Numbers.zloty(it)} zł" }
    }
}

/** Mniejsze kategorie są razem, żeby wiersze dawały całą sumę. */
@Composable
private fun PerDistance(stats: Stats, km: Int) {
    val few = 4
    val alone = if (stats.groups.size <= few + 1) stats.groups else stats.groups.take(few)
    val rest = stats.groups.drop(alone.size).sumOf { it.amountGr }
    Section("Ile kosztuje 100 km", { Side("razem ${Numbers.money(costPer100Km(stats.totalGr, km))} zł") }) {
        Column {
            alone.forEach { GroupRow(it.name, it.id, "${Numbers.money(costPer100Km(it.amountGr, km))} zł", it.amountGr, alone.first().amountGr, null) }
            if (rest > 0) GroupRow("Pozostałe", BuiltInCategories.OTHER, "${Numbers.money(costPer100Km(rest, km))} zł", rest, alone.first().amountGr, null)
        }
    }
}

@Composable
internal fun FuelTab(state: StatsUiState, today: LocalDate, model: StatsViewModel) {
    if (state.several) return CarsFuel(state, model)
    val stats = state.stats
    val fuel = stats.fuel
    Hero(stats.mlPer100Km?.let(Numbers::consumption), "l/100 km") {
        when {
            fuel == null -> Note("Brak tankowań w tym okresie.")
            stats.consumption.isEmpty() -> Note("Za mało danych. Potrzebne są dwa tankowania do pełna.")
            else -> extremes(stats.consumption)?.let { Note(it) }
        }
    }
    if (fuel != null) {
        Tiles(
            Figure("Wydane na paliwo", Numbers.zloty(fuel.amountGr), "zł"), Figure("Zatankowane ${plural(fuel.count, "raz", "razy", "razy")}", Numbers.zloty(fuel.volumeMl / 10), "l"),
            Figure("Paliwo na 100 km", fuel.grPer100Km?.let(Numbers::money), "zł"), Figure("Między tankowaniami", fuel.kmBetween?.let(Numbers::km), "km"),
        )
    }
    val chart = state.chart
    chart.fuel?.let { FuelMonths(state, it, today, model) }
    if (chart.consumption.isNotEmpty()) FuelChart(state, "Spalanie", "l/100 km", chart.consumption, chart.mlPer100Km, 100, Numbers::consumption, emphasis = true)
    if (chart.prices.isNotEmpty()) FuelChart(state, "Cena litra", "zł", chart.prices, chart.fuel?.priceMilli, 10, { Numbers.price((it + 5) / 10 * 10) }, emphasis = false)
    if (state.month == null && fuel != null) {
        LastTankScales(state, fuel.last)
        Refuellings(state, fuel, today)
        FullTanks(fuel)
        fuel.seasons?.let { SeasonBars(it) }
    }
    chart.fuel?.stations?.takeIf { it.size > 1 }?.let { stations ->
        Section("Stacje", { Side(if (state.month == null) "średnia cena litra" else "średnio, ${span(chart.months.first().month, chart.months.last().month)}") }) {
            Column {
                stations.take(BIGGEST).forEach { station ->
                    val then = station.mlPer100Km?.let { ", potem spalanie ${Numbers.consumption(it)}" }.orEmpty()
                    ListRow(station.name, plural(station.count, "tankowanie", "tankowania", "tankowań") + then, "${Numbers.price((station.priceMilli + 5) / 10 * 10)} zł")
                }
            }
        }
    }
    if (state.month == null && fuel != null) FuelRows(state, fuel)
}

/** „sty–gru 2026” albo „lut 2026 – sty 2027” */
private fun span(from: YearMonth, to: YearMonth): String =
    if (from.year == to.year) "${Dates.monthShort(from)}–${Dates.monthShort(to)} ${to.year}" else "${Dates.monthShort(from)} ${from.year} – ${Dates.monthShort(to)} ${to.year}"

/** Twarde spacje, żeby liczba nie została sama na końcu wiersza. */
private fun unbroken(words: String) = words.replace(' ', '\u00A0')

private fun extremes(points: List<ChartPoint>): String? {
    val low = points.minBy { it.value }
    val high = points.maxBy { it.value }
    if (Numbers.consumption(low.value) == Numbers.consumption(high.value)) return null
    fun text(point: ChartPoint) = "${Numbers.consumption(point.value)} (${unbroken(if (low.date.year == high.date.year) Dates.dayMonth(point.date) else Dates.long(point.date))})"
    return "Najmniej ${text(low)}, najwięcej ${text(high)}"
}

@Composable
private fun FuelChart(state: StatsUiState, name: String, unit: String, points: List<ChartPoint>, average: Long?, step: Long, format: (Long) -> String, emphasis: Boolean) {
    val (touched, touch) = rememberPick("${state.label} ${points.size}")
    val picked = touched?.toInt()
    val values = points.map { it.value }
    val months = state.chart.months
    val period = Period(maxOf(state.chartPeriod.from, months.first().month.atDay(1)), minOf(state.chartPeriod.to, months.last().month.atEndOfMonth()))
    // Przy jednym miesiącu opisane są jego tankowania, a reszta jest tylko tłem
    val dots = if (state.month == null) labelOrder(values) else points.indices.filter { points[it].date in state.period }
    val range = if (points.size == 1) format(values[0]) else "od ${format(values.min())} do ${format(values.max())}, ostatni ${format(values.last())}"
    val point = picked?.let { points.getOrNull(it) }
    ChartSection(
        "$name, $unit", average?.let { { Average(format(it)) } }, picked = point?.let { "${Dates.long(it.date)}: ${format(it.value)} $unit" },
        below = { if (point != null) Picked(Dates.long(point.date), "${format(point.value)} $unit", null) },
    ) {
        val description = "$name: ${plural(points.size, "pomiar", "pomiary", "pomiarów")}, $range"
        LinePlot(listOf(PlotLine(if (emphasis) App.colors.accent else App.colors.ink, points, dots)), description, period, lineScale(values, step), format, average, picked, onPick = { touch(it.toString()) })
    }
}

@Composable
private fun CarsFuel(state: StatsUiState, model: StatsViewModel) {
    val months = state.chart.months.map { it.month }
    Hero(Numbers.money(state.stats.groups.find { it.id == BuiltInCategories.FUEL }?.amountGr ?: 0), "zł") { Note("Paliwo i ładowanie, ${together(state)}") }
    CarRows(state) { _, stats ->
        val per100 = stats.fuel?.grPer100Km?.let { "${Numbers.money(it)} zł na 100 km" }
        listOfNotNull(stats.mlPer100Km?.let { "${Numbers.consumption(it)} l/100 km" }, per100, stats.fuel?.let { unbroken(plural(it.count, "tankowanie", "tankowania", "tankowań")) }) to
            "${Numbers.money(stats.groups.find { it.id == BuiltInCategories.FUEL }?.amountGr ?: 0)} zł"
    }
    CarsChart(state, model, "Paliwo w miesiącach, zł", ZLOTY, carBars(state, months) { stats, month -> costOf(stats, month, BuiltInCategories.FUEL) }) { "${Numbers.money(it)} zł" }
    Note("Wykresy spalania i cen są po zaznaczeniu jednego auta.")
}

/** Słupki kilku aut z dotkniętym miesiącem pod spodem. */
@Composable
private fun CarsChart(state: StatsUiState, model: StatsViewModel, title: String, unit: Long, bars: List<MonthBar>, value: (Long) -> String) {
    if (bars.size < 2 || bars.none { it.total > 0 }) return
    val (touched, touch) = rememberMonth(state)
    val selected = state.month ?: touched
    val cars = state.cars.mapIndexedNotNull { i, car -> car.stats?.let { carColor(i) to car.name } }
    val bar = bars.find { it.month == selected }
    ChartSection(
        title, legend = { Legend(*cars.toTypedArray()) }, picked = bar?.let { "${Dates.month(it.month)}: ${value(it.total)}" },
        below = {
            if (bar != null) Picked(Dates.month(bar.month), value(bar.total), bar.parts.zip(cars).filter { (part, _) -> part.value > 0 }.joinToString { (part, car) -> "${car.second} ${value(part.value)}" })
        },
    ) {
        MonthChart(bars, title, unit, { Numbers.zloty(it * 100 / unit) }, selected, if (state.month == null) touch else model::showMonth, band = true, valueText = value)
    }
}

@Composable
internal fun DrivingTab(state: StatsUiState, today: LocalDate, model: StatsViewModel) {
    if (state.several) return CarsDriving(state, model)
    val stats = state.stats
    Hero(stats.km?.let(Numbers::km), "km") {
        val pace = listOfNotNull(stats.kmPerDay?.let { "Średnio $it km dziennie." }, stats.yearEndKm?.let { "Do końca roku będzie około ${Numbers.km(it)} km." })
        Note(if (stats.km == null) "Za mało odczytów licznika w tym okresie." else pace.joinToString(" "))
    }
    val drives = state.chart.drives
    if (drives.size > 1 && drives.any { it.km > 0 }) {
        MonthKm(state, model, drives)
        MonthPrices(state, model, drives)
    }
    state.odometer?.let { Odometer(state, it, today) }
    if (state.month == null) Records(stats)
}

@Composable
private fun MonthKm(state: StatsUiState, model: StatsViewModel, drives: List<MonthDrive>) {
    val (touched, touch) = rememberMonth(state)
    val selected = state.month ?: touched?.takeIf { on -> drives.any { it.month == on } } ?: drives.last { it.km > 0 }.month
    val drive = drives.find { it.month == selected }
    ChartSection(
        "Kilometry w miesiącach", state.chart.kmPerMonth?.let { { Average("${Numbers.km(it)} km") } }, picked = drive?.let { "${Dates.month(it.month)}: ${Numbers.km(it.km)} km" },
        below = { if (state.month == null && drive != null) Picked(Dates.month(drive.month), "${Numbers.km(drive.km)} km", dailyOf(drive, drives, state.mode)) },
    ) {
        val bars = drives.map { MonthBar(it.month, listOf(BarPart(if (it.month == selected) App.colors.accent else chartQuiet, it.km.toLong()))) }
        MonthChart(bars, "Kilometry w miesiącach", 1, { Numbers.km(it.toInt()) }, selected, if (state.month == null) touch else model::showMonth, state.chart.kmPerMonth?.toLong()) { "${Numbers.km(it.toInt())} km" }
    }
}

private fun dailyOf(drive: MonthDrive, drives: List<MonthDrive>, mode: StatsMode): String {
    if (!drive.reading) {
        val next = drives.find { it.month > drive.month && it.reading }?.takeIf { it.km > 0 }
        return "Bez odczytu licznika w tym miesiącu." + next?.let { " Kilometry są doliczone ${Dates.monthIn(it.month)}." }.orEmpty()
    }
    if (drive.km == 0) return if (drive.firstReading) "To pierwszy odczyt licznika. Kilometry liczą się od niego." else "Licznik się nie zmienił."
    val most = drives.size >= FEW_MONTHS && !drive.afterGap && drives.none { it.km > drive.km }
    val parts = listOfNotNull(drive.kmPerDay?.let { "$it km dziennie" }, if (most) "najwięcej w tym ${if (mode == StatsMode.YEAR) "roku" else "okresie"}" else null)
    return parts.joinToString().replaceFirstChar(Char::uppercase)
}

@Composable
private fun MonthPrices(state: StatsUiState, model: StatsViewModel, drives: List<MonthDrive>) {
    val counted = drives.filter { it.grPer100Km != null }.ifEmpty { return }
    val (touched, touch) = rememberMonth(state)
    val selected = state.month ?: touched?.takeIf { on -> drives.any { it.month == on } } ?: counted.last().month
    // Na początku są już koszty, a nie ma jeszcze kilometrów, więc średnia z całości wypadłaby ponad wszystkimi słupkami
    val average = state.chart.grPer100Km?.takeIf { drives.first().km > 0 }
    val drive = drives.find { it.month == selected }
    ChartSection(
        "Koszt 100 km, zł", average?.let { { Average("${Numbers.zloty(it)} zł") } }, picked = drive?.let { one -> "${Dates.month(one.month)}: ${one.grPer100Km?.let { "${Numbers.money(it)} zł" } ?: "–"}" },
        below = {
            if (drive != null) {
                val top = drive.top?.takeIf { it.amountGr * 4 >= drive.costGr }?.let { " Poza paliwem najwięcej: ${it.title}, ${Numbers.zloty(it.amountGr)} zł." }.orEmpty()
                val detail = if (drive.grPer100Km == null) "Za mało kilometrów, żeby to policzyć." else "${Numbers.zloty(drive.costGr)} zł na ${Numbers.km(drive.km)} km.$top"
                Picked(Dates.month(drive.month), drive.grPer100Km?.let { "${Numbers.money(it)} zł" } ?: "–", detail)
            }
            if (state.stats.hasPurchase) Note("Bez zakupu auta.")
        },
    ) {
        val bars = drives.map { MonthBar(it.month, listOf(BarPart(if (it.month == selected) App.colors.accent else chartQuiet, it.grPer100Km ?: 0))) }
        MonthChart(bars, "Koszt 100 km", ZLOTY, Numbers::zloty, selected, if (state.month == null) touch else model::showMonth, average) { "${Numbers.zloty(it)} zł" }
    }
}

private val workNames = mapOf(WorkKind.SERVICE to "serwis", WorkKind.INSPECTION to "przegląd", WorkKind.TYRES to "opony")

/** Licznik od pierwszego odczytu, niezależnie od wybranego okresu, z kropkami w dniach, w których coś przy aucie robiono. */
@Composable
private fun Odometer(state: StatsUiState, odometer: OdometerHistory, today: LocalDate) {
    val (first, last) = odometer.readings.first() to odometer.readings.last()
    val events = odometer.events
    val (touched, touch) = rememberPick("licznik ${state.carId} ${events.size}")
    val picked = touched?.toInt()?.takeIf { it in events.indices }
    val event = picked?.let(events::get)
    val kinds = events.map { it.kind }.distinct().sorted()
    val km = event?.let { "${if (it.exact) "" else "około "}${Numbers.km(it.km)} km" }
    ChartSection(
        "Stan licznika", { Side("od początku") }, legend = if (kinds.isEmpty()) null else ({ Dots(*kinds.map { CategoryLook.of(it.mainId).ink to workNames.getValue(it) }.toTypedArray()) }),
        picked = event?.let { "${Dates.long(it.date)}: $km, ${it.title}" },
        below = {
            if (event != null) Picked(Dates.long(event.date), km!!, "${event.title}, ${Numbers.money(event.amountGr)} zł") else if (events.isNotEmpty()) Note("Dotknij kropki, żeby zobaczyć, co wtedy zrobiono.")
            val start = Figure(Dates.long(first.date), Numbers.km(first.km), "km")
            val now = Figure(if (last.date == today) "Dziś" else Dates.long(last.date), Numbers.km(last.km), "km")
            if (odometer.perDay == null) Tiles(start, now) else Tiles(start, now, Figure("Średnio na dzień", Numbers.km(odometer.perDay!!), "km"), Figure("Średnio na rok", odometer.perYear?.let(Numbers::km), "km"))
        },
    ) {
        val points = odometer.readings.map { ChartPoint(it.date, it.km.toLong()) }
        val description = "Stan licznika: od ${Numbers.km(first.km)} do ${Numbers.km(last.km)} km, ${plural(events.size, "praca", "prace", "prac")} przy aucie"
        val red = App.colors.accent
        LinePlot(
            listOf(PlotLine(red, points, emptyList(), fill = red.copy(alpha = 0.07f))), description, Period(first.date, last.date), lineScale(points.map { it.value }, 1), { Numbers.km(it.toInt()) },
            picked = picked, onPick = if (events.isEmpty()) null else ({ touch(it.toString()) }), marks = events.map { PlotMark(CategoryLook.of(it.kind.mainId).ink, ChartPoint(it.date, it.km.toLong()), "${Dates.long(it.date)}, ${it.title}") },
        )
    }
}

@Composable
private fun Records(stats: Stats) {
    val whole = stats.drives.filter { it.whole }
    val paid = whole.filter { it.costGr > 0 }.takeIf { it.size >= FEW_MONTHS }
    val rows = listOfNotNull(
        stats.fuel?.longestTank?.let { Triple("Najdłuższa trasa na jednym baku", Dates.long(it.date), "${Numbers.km(it.value.toInt())} km") },
        stats.drives.takeIf { it.size >= FEW_MONTHS }?.maxByOrNull { it.km }?.takeIf { it.km > 0 && !it.afterGap }?.let { Triple("Najwięcej kilometrów w miesiącu", Dates.month(it.month), "${Numbers.km(it.km)} km") },
        paid?.minBy { it.costGr }?.let { Triple("Najtańszy miesiąc", Dates.month(it.month), "${Numbers.money(it.costGr)} zł") },
        paid?.maxBy { it.costGr }?.let { Triple("Najdroższy miesiąc", Dates.month(it.month), "${Numbers.money(it.costGr)} zł") },
    ).ifEmpty { return }
    Section("Rekordy", if (stats.hasPurchase) ({ Side("bez zakupu auta") }) else null) { Column { rows.forEach { (title, detail, value) -> ListRow(title, detail, value) } } }
}

@Composable
private fun CarsDriving(state: StatsUiState, model: StatsViewModel) {
    val km = state.cars.sumOf { it.stats?.km ?: 0 }
    Hero(km.takeIf { it > 0 }?.let(Numbers::km), "km") { Note(together(state)) }
    CarRows(state) { _, stats ->
        listOfNotNull(stats.kmPerDay?.let { "$it km dziennie" }, stats.grPer100Km?.let { "${Numbers.zloty(it)} zł na 100 km" }) to (stats.km?.let { "${Numbers.km(it)} km" } ?: "–")
    }
    val measured = state.cars.flatMap { car -> car.chart?.drives.orEmpty().map { it.month } }
    val months = if (measured.isEmpty()) emptyList() else generateSequence(measured.min()) { it.plusMonths(1) }.takeWhile { it <= measured.max() }.toList()
    CarsChart(state, model, "Kilometry w miesiącach", 1, carBars(state, months) { stats, month -> stats.drives.find { it.month == month }?.km?.toLong() ?: 0 }) { "${Numbers.km(it.toInt())} km" }
}
