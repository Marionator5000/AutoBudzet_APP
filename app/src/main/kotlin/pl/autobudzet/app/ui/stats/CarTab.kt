package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.Fact
import pl.autobudzet.app.ui.theme.FontUpTo
import pl.autobudzet.app.ui.theme.LinePlot
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.NumberLine
import pl.autobudzet.app.ui.theme.PlotLine
import pl.autobudzet.app.ui.theme.Window
import pl.autobudzet.app.ui.theme.chartQuiet
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.CarLife
import pl.autobudzet.core.ChartPoint
import pl.autobudzet.core.Dates
import pl.autobudzet.core.LaterCost
import pl.autobudzet.core.Loss
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Period
import pl.autobudzet.core.YearCost
import pl.autobudzet.core.chartScale
import pl.autobudzet.core.plural

/** Grosze na podziałce kosztu kilometra: co dziesięć. */
private const val TEN_GR = 10L
private const val ZLOTY = 100L

/** Szerokości kolumn tabeli lat; najdłuższy nagłówek to „Przejechane”. */
private val COLUMNS = listOf(0.5f, 1.2f, 1f, 1.1f)

/** Od zakupu do dziś, więc bez wybierania okresu. */
@Composable
internal fun CarTab(state: StatsUiState, model: StatsViewModel) {
    if (state.several) return CarsLife(state)
    val life = state.life ?: return Note("Nie ma jeszcze wpisów tego auta.")
    val now = life.nowPerKm
    Hero(now?.let { Numbers.money(it.totalGr) }, "zł") {
        val driven = life.km?.let { "Od ${if (life.priceKnown) "zakupu" else "pierwszego wpisu"} ${monthOf(life.from)} przejechane ${Numbers.km(it)} km." }
        Note(
            when {
                now == null -> "Za mało kilometrów, żeby policzyć, ile kosztuje jeden."
                life.priceKnown -> "Tyle kosztuje kilometr razem z kosztem auta. $driven"
                else -> "Tyle kosztuje kilometr samej jazdy. $driven"
            },
        )
        life.runningFrom?.let { Note("Koszty jazdy są zapisane dopiero od ${Dates.long(it)}, więc jazda liczy się od tego dnia.") }
        if (life.startDoubt) Note("Przy zakupie licznik ma tu ${Numbers.km(life.startKm)} km. Jeśli było inaczej, popraw „Przebieg na początku” w „Danych auta”, bo od niego zależy koszt kilometra.")
        if (!life.priceKnown) Note("Podaj cenę zakupu: „Więcej” → „Zakup auta i raty” → „Uzupełnij zakup”, a policzę też koszt auta.")
    }
    val month = Figure("${if (life.priceKnown) "Razem" else "Jazda"} na miesiąc", life.perMonthGr?.let(Numbers::zloty), "zł")
    val day = Figure("${if (life.priceKnown) "Razem" else "Jazda"} na dzień", life.perDayGr?.let(Numbers::zloty), "zł")
    if (life.priceKnown) {
        Tiles(Figure("Sama jazda na kilometr", now?.let { Numbers.money(it.runningGr) }, "zł"), Figure("Samo auto na kilometr", now?.let { Numbers.money(it.carGr) }, "zł"), month, day)
    } else {
        Tiles(month, day)
    }
    if (life.perKm.size > 1) KmCosts(state, life)
    if (life.later.isNotEmpty()) Later(life.later, life.wholeYear)
    if (life.years.size > 1) Years(life.years, life.priceKnown)
    if (life.spent.size > 1 && life.spentNow.totalGr > 0) SpentSoFar(life)
    val loss = life.loss
    if (loss != null) Lost(loss, model) else if (life.priceKnown && !state.former) Section("Ile auto straciło") {
        WorthRow(null, model)
        Note("Podaj, za ile można je dziś sprzedać, a policzę stratę i koszt kilometra po odjęciu tej kwoty.")
    }
}

/** „w styczniu 2024” */
private fun monthOf(date: LocalDate) = "${Dates.monthIn(YearMonth.from(date))} ${date.year}"

@Composable
private fun KmCosts(state: StatsUiState, life: CarLife) {
    val points = life.perKm
    val (touched, touch) = rememberPick("auto ${state.carId} ${points.size}")
    val picked = touched?.toInt()
    val red = App.colors.accent
    val shown = picked?.let(points::getOrNull) ?: points.last()
    val cost = "${Numbers.money(shown.totalGr)} zł"
    ChartSection(
        "Koszt kilometra w czasie", { Side("zł") }, legend = if (!life.priceKnown) null else ({ Legend(red to "razem z autem", chartQuiet to "sama jazda") }), picked = "${Dates.month(YearMonth.from(shown.date))}: $cost",
        below = {
            Picked(Dates.month(YearMonth.from(shown.date)), cost, if (life.priceKnown) "auto ${Numbers.money(shown.carGr)} zł, jazda ${Numbers.money(shown.runningGr)} zł" else null)
            if (life.shortened) Note("Na początku kilometr kosztował dużo więcej, bo auto dopiero zaczynało jeździć. Dlatego wykres zaczyna się ${monthOf(points.first().date)}.")
        },
    ) {
        val last = listOf(points.lastIndex)
        val scale = chartScale(0, points.maxOf { it.totalGr }, TEN_GR)
        // Gdy linie są blisko siebie, opis dolnej wszedłby na punkt górnej
        val apart = points.last().carGr * 5 > scale.last()
        val running = PlotLine(if (life.priceKnown) chartQuiet else red, points.map { ChartPoint(it.date, it.runningGr) }, last, above = apart || !life.priceKnown)
        val lines = if (life.priceKnown) listOf(running, PlotLine(red, points.map { ChartPoint(it.date, it.totalGr) }, last, fill = red.copy(alpha = 0.08f), above = true)) else listOf(running)
        val axis: (Long) -> String = if (scale.all { it % ZLOTY == 0L }) Numbers::zloty else Numbers::money
        val description = "Koszt kilometra w czasie: ${monthOf(points.first().date)} ${Numbers.money(points.first().totalGr)} zł, teraz ${Numbers.money(points.last().totalGr)} zł"
        LinePlot(lines, description, Period(points.first().date, points.last().date), scale, Numbers::money, picked = picked, onPick = { touch(it.toString()) }, axisFormat = axis)
    }
}

@Composable
private fun Later(later: List<LaterCost>, wholeYear: Boolean) {
    Section("Ile będzie kosztować kilometr") {
        Column {
            later.forEach { ListRow("Za ${if (it.years == 1) "rok" else plural(it.years, "rok", "lata", "lat")}", "przy około ${Numbers.km(it.odometerKm)} km na liczniku", "${Numbers.money(it.perKmGr)} zł") }
        }
        Note("Przy takiej jeździe i takich kosztach jak ${if (wholeYear) "przez ostatni rok" else "dotąd"}.")
    }
}

/** Tabela, więc przy dużej czcionce rośnie tylko trochę: cztery kolumny muszą się zmieścić obok siebie. */
@Composable
private fun Years(years: List<YearCost>, priceKnown: Boolean) {
    Section("Rok po roku", if (priceKnown) ({ Side("bez kosztu auta") }) else null) {
        FontUpTo(1.15f) {
            Column {
                YearRow(listOf("Rok", "Przejechane", "Jazda", "Za kilometr"), heading = true)
                HorizontalDivider(color = App.colors.line)
                years.forEach { year ->
                    val cells = listOf("${year.year}", year.km?.let { "${Numbers.km(it)} km" } ?: "–", "${Numbers.zloty(year.runningGr)} zł", year.perKmGr?.let { "${Numbers.money(it)} zł" } ?: "–")
                    YearRow(cells, heading = false, Modifier.clearAndSetSemantics { contentDescription = "${cells[0]}: przejechane ${cells[1]}, jazda ${cells[2]}, za kilometr ${cells[3]}" })
                    HorizontalDivider(color = App.colors.line)
                }
            }
        }
    }
}

@Composable
private fun YearRow(cells: List<String>, heading: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = if (heading) 26.dp else 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        cells.forEachIndexed { i, cell ->
            val bold = !heading && (i == 0 || i == cells.lastIndex)
            Text(
                cell, Modifier.weight(COLUMNS[i]), color = if (heading) App.colors.secondary else App.colors.ink, fontSize = if (heading) 15.sp else 17.sp, lineHeight = if (heading) 20.sp else 21.sp,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, softWrap = false,
            )
        }
    }
}

@Composable
private fun SpentSoFar(life: CarLife) {
    val now = life.spentNow
    val blue = CategoryLook.of(BuiltInCategories.PURCHASE).ink
    val red = App.colors.accent
    val parts = "auto ${Numbers.zloty(now.carGr)} zł" to "jazda ${Numbers.zloty(now.runningGr)} zł"
    ChartSection(
        "Wydane od ${if (life.priceKnown) "zakupu" else "początku"}", { Side("razem ${Numbers.zloty(now.totalGr)} zł") }, legend = if (!life.priceKnown) null else ({ Legend(blue to parts.first, red to parts.second) }),
        below = { if (life.owedGr > 0) Note("Tylko to, co już zapłacone. Do spłaty zostało jeszcze ${Numbers.zloty(life.owedGr)} zł.") },
    ) {
        val last = listOf(life.spent.lastIndex)
        val total = PlotLine(red, life.spent.map { ChartPoint(it.date, it.totalGr) }, last, labels = false, fill = red.copy(alpha = 0.14f))
        val lines = if (!life.priceKnown) listOf(total) else listOf(PlotLine(blue, life.spent.map { ChartPoint(it.date, it.carGr) }, emptyList(), fill = blue.copy(alpha = 0.12f)), total)
        val description = "Wydane od początku: ${if (life.priceKnown) "${parts.first}, " else ""}${parts.second}"
        LinePlot(lines, description, Period(life.from, life.to), chartScale(0, now.totalGr, ZLOTY), Numbers::zloty)
    }
}

@Composable
private fun Lost(loss: Loss, model: StatsViewModel) {
    val gained = loss.lossGr < 0
    val name = if (gained) "Zysk" else "Strata"
    Section(if (gained) "Ile auto zyskało" else "Ile auto straciło") {
        Column {
            if (loss.sold) Fact("Sprzedane za", Numbers.zloty(loss.worth.priceGr), "zł") else WorthRow(loss, model)
            Fact("$name od zakupu", Numbers.zloty(abs(loss.lossGr)), "zł")
            loss.perMonthGr?.let { Fact("$name na miesiąc", Numbers.zloty(abs(it)), "zł") }
            loss.perKmGr?.let { Fact("Kilometr po odjęciu ${if (loss.sold) "tej kwoty" else "wartości"}", Numbers.money(it), "zł") }
        }
        if (!loss.sold) Note("Wartość z ${Dates.long(loss.worth.date)}. Dotknij jej, żeby wpisać nową.")
    }
}

/** Jedyna liczba na tej zakładce, którą się wpisuje. */
@Composable
private fun WorthRow(loss: Loss?, model: StatsViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Wpisz wartość", role = Role.Button) { open = true }.heightIn(min = 52.dp).padding(vertical = 6.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Text("Wartość dziś", Modifier.weight(1f), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
            if (loss != null) Text("${Numbers.zloty(loss.worth.priceGr)} zł", color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            else Text("wpisz", color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
            Icon(AppIcons.Pen, contentDescription = null, Modifier.size(20.dp), App.colors.ink)
        }
        HorizontalDivider(color = App.colors.line)
    }
    if (open) WorthWindow(loss?.worth?.priceGr, onSave = { gr, failed -> model.setWorth(gr) { if (it) open = false else failed() } }) { open = false }
}

/** Puste pole przy podanej już wartości ją usuwa. */
@Composable
private fun WorthWindow(beforeGr: Long?, onSave: (Long?, failed: () -> Unit) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(beforeGr?.let { Numbers.money(it).removeSuffix(",00") }.orEmpty()) }
    val focus = remember { FocusRequester() }
    var failed by remember { mutableStateOf(false) }
    val gr = Numbers.parse(text, 2)
    Window("Wartość auta dziś", "Zapisz", enabled = gr != null || text.isBlank() && beforeGr != null, onYes = { failed = false; onSave(gr) { failed = true } }, onNo = onClose) {
        NumberLine("Wartość auta, zł", text, { text = it }, "zł", Modifier.fillMaxWidth(), size = 36, minWidth = 200.dp, error = text.isNotBlank() && gr == null, last = true, focus = focus)
        if (failed) Note(SAVE_FAILED, App.colors.danger)
        Note("Wpisz, za ile można je dziś sprzedać. Podpowiedzą to ogłoszenia podobnych aut." + if (beforeGr != null) " Puste pole usuwa wartość." else "")
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Kilka aut: kilometr każdego kosztuje inaczej, więc wykresy są osobno. */
@Composable
private fun CarsLife(state: StatsUiState) {
    val lives = state.cars.mapNotNull { it.life }
    Hero(Numbers.zloty(lives.sumOf { it.spentNow.totalGr }), "zł") { Note("Wydane od zakupu, ${together(state)}") }
    CarRows(state) { car, _ ->
        val life = car.life
        val detail = listOfNotNull(life?.km?.let { "${Numbers.km(it)} km" }, life?.let { "${Numbers.zloty(it.spentNow.totalGr)} zł" }, "bez ceny zakupu".takeIf { life?.priceKnown == false })
        detail to (life?.nowPerKm?.let { "${Numbers.money(it.totalGr)} zł/km" } ?: "–")
    }
    Note("Wykresy i prognoza są po zaznaczeniu jednego auta.")
}
