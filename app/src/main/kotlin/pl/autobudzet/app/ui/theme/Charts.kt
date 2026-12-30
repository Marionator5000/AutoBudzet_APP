package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import pl.autobudzet.core.ChartPoint
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Period
import pl.autobudzet.core.chartScale

/** Wysokość samego wykresu, bez nazw miesięcy pod nim; na całym ekranie jest większa. */
val LocalPlotHeight = compositionLocalOf { 158.dp }

private const val MOST_ACTIONS = 24

/** Odstęp punktów od brzegów wykresu, żeby skrajne się mieściły. */
private val lineSide = 12.dp

/** Kolory aut na wykresach, po kolei; przy większej liczbie aut zaczynają się od nowa. */
val carColors: List<Color> = listOf(Color(0xFFD01F3C), Color(0xFF0B5F96), Color(0xFFB06F00), Color(0xFF1F6B36), Color(0xFF5B3A93))

/** Słupek, którego nie wybrano, i linia, która jest tylko do porównania. */
val chartQuiet = Color(0xFF8F80A6)

/** Część słupka poza tym, o czym jest wykres. */
val chartRest = Color(0xFFCFC6DA)

class BarPart(val color: Color, val value: Long)

/** [parts] stoją jedna na drugiej, pierwsza na dole. */
class MonthBar(val month: YearMonth, val parts: List<BarPart>) {
    val total: Long get() = parts.sumOf { it.value }
}

/**
 * Słupek na każdy miesiąc, z podziałką z boku i linią średniej. Dotknięcie gdziekolwiek nad miesiącem albo pod nim go wybiera.
 * [unit] to najmniejszy odstęp podziałki. Z [band] wybrany miesiąc ma jaśniejsze tło, bo kolory słupków znaczą już coś innego.
 */
@Composable
fun MonthChart(
    bars: List<MonthBar>, name: String, unit: Long, format: (Long) -> String, selected: YearMonth?, onSelect: (YearMonth) -> Unit,
    average: Long? = null, band: Boolean = false, valueText: (Long) -> String = format,
) {
    val style = ChartText.current()
    val density = LocalDensity.current
    val scale = chartScale(0, maxOf(bars.maxOf { it.total }, average ?: 0), unit)
    val left = style.left(scale.map(format), density)
    val severalYears = bars.first().month.year != bars.last().month.year
    val select by rememberUpdatedState(onSelect)
    val description = "$name: " + bars.joinToString { "${Dates.month(it.month)} ${valueText(it.total)}" }
    val line = style.line
    val plotHeight = LocalPlotHeight.current
    Canvas(
        Modifier.fillMaxWidth().height(line * (if (severalYears) 2.5f else 1.5f) + plotHeight + 8.dp)
            .semantics {
                contentDescription = description
                // Android przyjmuje ich najwyżej 31 i przy większej liczbie zamyka aplikację
                if (bars.size <= MOST_ACTIONS) customActions = bars.map { CustomAccessibilityAction(Dates.month(it.month)) { select(it.month); true } }
            }
            .pointerInput(bars, left) {
                detectTapGestures { at ->
                    val slot = (size.width - left.toPx()) / bars.size
                    if (at.x >= left.toPx() - 8.dp.toPx()) select(bars[((at.x - left.toPx()) / slot).toInt().coerceIn(bars.indices)].month)
                }
            },
    ) {
        val axis = axis(style, scale, format, left, plotHeight)
        val slot = (size.width - left.toPx()) / bars.size
        val width = minOf(maxOf(slot * 0.68f, slot - 8.dp.toPx()), 34.dp.toPx())
        fun middle(i: Int) = left.toPx() + slot * (i + 0.5f)
        if (band) bars.indexOfFirst { it.month == selected }.takeIf { it >= 0 }?.let { i ->
            drawRoundRect(App.colors.surface, Offset(middle(i) - slot / 2, axis.top - line.toPx() / 2), Size(slot, size.height - axis.top + line.toPx() / 2), CornerRadius(6.dp.toPx()))
        }
        axis.grid()
        bars.forEachIndexed { i, bar ->
            var bottom = axis.base
            val shown = bar.parts.filter { it.value > 0 }
            var sum = 0L
            shown.forEachIndexed { k, part ->
                sum += part.value
                val top = minOf(axis.y(sum), bottom - 2.dp.toPx())
                // Zaokrąglona jest tylko góra całego słupka, a między częściami jest przerwa
                if (k == shown.lastIndex) column(middle(i) - width / 2, bottom, width, bottom - top, part.color)
                else drawRect(part.color, Offset(middle(i) - width / 2, top), Size(width, bottom - top))
                bottom = top - if (bottom - top > 4.dp.toPx()) 2.dp.toPx() else 0f
            }
        }
        average?.let { dashes(left.toPx(), size.width, axis.y(it)) }
        months(style, bars.map { it.month }, slot, axis.base + 6.dp.toPx(), selected) { i -> middle(i) }
    }
}

/** Słupek z zaokrągloną górą, stojący na linii zera. */
private fun DrawScope.column(left: Float, base: Float, width: Float, height: Float, color: Color) {
    val corner = CornerRadius(minOf(4.dp.toPx(), width / 2, height))
    drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, base - height, left + width, base), corner, corner)) }, color)
}

/** [dots] to numery punktów z kółkiem i liczbą, w kolejności ważności: gdy opis wszedłby na wcześniejszy, odpada. Z [labels] wyłączonym zostają same kółka. [fill] wypełnia miejsce pod linią aż do poprzedniej, a pod pierwszą do zera; obie muszą mieć te same daty. [above]: opis zawsze nad punktem albo pod nim, gdy z drugiej strony jest inna linia; puste znaczy, że miejsce wybiera wykres. */
class PlotLine(val color: Color, val points: List<ChartPoint>, val dots: List<Int>, val labels: Boolean = true, val fill: Color? = null, val above: Boolean? = null)

/** Kropka na linii w kolorze tego, co się wtedy stało; [name] czyta TalkBack. */
class PlotMark(val color: Color, val point: ChartPoint, val name: String)

/** Pomiary rozłożone według dat, z podziałką z boku i linią średniej. Dotknięcie wybiera najbliższy punkt ostatniej linii, a gdy są [marks], najbliższą z tych kropek, a gdy kilka leży w jednym miejscu, po kolei każdą. [axisFormat] jest do podziałki, gdy ma być krótsza niż opis punktu. */
@Composable
fun LinePlot(
    lines: List<PlotLine>, description: String, period: Period, scale: List<Long>, format: (Long) -> String,
    average: Long? = null, picked: Int? = null, onPick: ((Int) -> Unit)? = null, axisFormat: (Long) -> String = format, marks: List<PlotMark> = emptyList(),
) {
    val style = ChartText.current()
    val density = LocalDensity.current
    val plotHeight = LocalPlotHeight.current
    val left = style.left(scale.map(axisFormat), density)
    val pick by rememberUpdatedState(onPick)
    val chosen by rememberUpdatedState(picked)
    val main = lines.last()
    val touchable = marks.map { it.point }.ifEmpty { main.points }
    val months = generateSequence(YearMonth.from(period.from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(period.to) }.toList()
    val severalYears = months.first().year != months.last().year
    val days = ChronoUnit.DAYS.between(period.from, period.to).coerceAtLeast(1)
    fun share(date: LocalDate) = (ChronoUnit.DAYS.between(period.from, date).toFloat() / days).coerceIn(0f, 1f)
    val line = style.line
    Canvas(
        Modifier.fillMaxWidth().height(line * (if (severalYears) 2.5f else 1.5f) + plotHeight + 8.dp)
            .semantics {
                contentDescription = description
                if (onPick != null && marks.isNotEmpty()) customActions = marks.indices.toList().takeLast(MOST_ACTIONS).map { i -> CustomAccessibilityAction(marks[i].name) { pick?.invoke(i); true } }
            }
            .then(if (onPick == null) Modifier else Modifier.pointerInput(lines, marks, left) {
                detectTapGestures { at ->
                    val from = (left + lineSide).toPx()
                    val room = size.width - from - lineSide.toPx()
                    val away = touchable.map { abs(from + room * share(it.date) - at.x) }
                    val near = touchable.indices.filter { away[it] <= away.min() + 1 }
                    pick?.invoke(near[(near.indexOf(chosen) + 1) % near.size])
                }
            }),
    ) {
        val axis = axis(style, scale, axisFormat, left, plotHeight)
        val from = (left + lineSide).toPx()
        val room = size.width - from - lineSide.toPx()
        fun spot(point: ChartPoint) = Offset(from + room * share(point.date), axis.y(point.value))
        axis.grid()
        average?.let { dashes(left.toPx(), size.width, axis.y(it)) }
        picked?.let { touchable.getOrNull(it) }?.let { point -> spot(point).x.let { x -> drawLine(App.colors.secondary, Offset(x, axis.top), Offset(x, axis.base), 1.dp.toPx()) } }
        lines.forEachIndexed { i, plot ->
            if (plot.fill != null) {
                val top = plot.points.map(::spot)
                val bottom = lines.getOrNull(i - 1)?.points?.map(::spot) ?: listOf(Offset(top.first().x, axis.base), Offset(top.last().x, axis.base))
                drawPath(Path().apply { (top + bottom.asReversed()).forEachIndexed { k, at -> if (k == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) }; close() }, plot.fill)
            }
        }
        lines.forEach { plot ->
            val path = Path().apply { plot.points.map(::spot).forEachIndexed { i, spot -> if (i == 0) moveTo(spot.x, spot.y) else lineTo(spot.x, spot.y) } }
            drawPath(path, plot.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val taken = mutableListOf<Rect>()
        lines.asReversed().forEach { plot ->
            val order = (if (plot === main) listOfNotNull(picked?.takeIf { marks.isEmpty() && it in plot.points.indices }) + plot.dots else plot.dots).distinct()
            for (i in order) {
                val at = spot(plot.points[i])
                if (plot.labels) {
                    val text = style.measurer.measure(format(plot.points[i].value), style.value, softWrap = false, maxLines = 1)
                    val x = (at.x - text.size.width / 2f).coerceIn(left.toPx(), size.width - text.size.width)
                    val y = if (plot.above?.not() ?: plot.below(i)) at.y + 7.dp.toPx() else at.y - text.size.height - 7.dp.toPx()
                    val place = Rect(x - 3.dp.toPx(), y, x + text.size.width + 3.dp.toPx(), y + text.size.height)
                    if (taken.any { it.overlaps(place) }) continue
                    taken += place
                    // Biała obwódka: opis czyta się także tam, gdzie przecina go linia
                    drawText(text, App.colors.background, Offset(x, y), drawStyle = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                    drawText(text, App.colors.ink, Offset(x, y), drawStyle = Fill)
                }
                drawCircle(App.colors.background, 7.dp.toPx(), at)
                drawCircle(plot.color, 5.dp.toPx(), at)
            }
        }
        // Wybrana na wierzchu
        marks.withIndex().sortedBy { it.index == picked }.forEach { (i, mark) ->
            val on = i == picked
            drawCircle(App.colors.background, (if (on) 9.dp else 6.5.dp).toPx(), spot(mark.point))
            drawCircle(mark.color, (if (on) 7.dp else 5.dp).toPx(), spot(mark.point))
        }
        if (months.size > 1) {
            months(style, months, size.width / months.size - left.toPx() / months.size, axis.base + 6.dp.toPx(), null) { i ->
                val month = Period(maxOf(period.from, months[i].atDay(1)), minOf(period.to, months[i].atEndOfMonth()))
                from + room * (share(month.from) + share(month.to)) / 2
            }
        } else {
            // W jednym miesiącu jego nazwa nic by nie mówiła
            setOf(0, main.points.lastIndex).forEach { i -> text(style, Dates.short(main.points[i].date), spot(main.points[i]).x, axis.base + 6.dp.toPx(), style.axis) }
        }
    }
}

/** W dołku linia idzie w górę z obu stron, więc opis nad punktem by na nią wszedł. */
private fun PlotLine.below(i: Int): Boolean {
    val here = points[i].value
    val sides = listOfNotNull(points.getOrNull(i - 1)?.value, points.getOrNull(i + 1)?.value)
    return sides.isNotEmpty() && sides.all { it >= here } && sides.any { it > here }
}

private class Axis(val top: Float, val base: Float, private val scale: List<Long>, val grid: () -> Unit) {
    fun y(value: Long): Float = base - (base - top) * (value - scale.first()) / (scale.last() - scale.first())
}

private fun DrawScope.axis(style: ChartText, scale: List<Long>, format: (Long) -> String, left: Dp, plotHeight: Dp): Axis {
    val top = style.line.toPx() / 2 + 2.dp.toPx()
    lateinit var axis: Axis
    axis = Axis(top, top + plotHeight.toPx(), scale) {
        scale.forEach { tick ->
            val y = axis.y(tick)
            drawLine(App.colors.line, Offset(left.toPx(), y), Offset(size.width, y), 1.dp.toPx())
            val text = style.measurer.measure(format(tick), style.axis, softWrap = false, maxLines = 1)
            drawText(text, topLeft = Offset(left.toPx() - 8.dp.toPx() - text.size.width, y - text.size.height / 2f))
        }
    }
    return axis
}

private fun DrawScope.dashes(from: Float, to: Float, y: Float) =
    drawLine(App.colors.ink, Offset(from, y), Offset(to, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))

/** Nazwy miesięcy; gdy się nie mieszczą, co drugi, co trzeci i tak dalej, a przy kilku latach pod pierwszym i pod styczniem jest rok. */
private fun DrawScope.months(style: ChartText, months: List<YearMonth>, slot: Float, y: Float, selected: YearMonth?, middle: (Int) -> Float) {
    val widest = months.maxOf { style.measurer.measure(Dates.monthShort(it), style.axis).size.width } + 3.dp.toPx()
    val step = listOf(1, 2, 3, 6, 12).first { slot * it >= widest || it == 12 }
    val severalYears = months.first().year != months.last().year
    // Przy wielu latach mieści się rok pod co drugim albo co piątym styczniu
    val yearWidth = style.measurer.measure("2026", style.axis).size.width + 6.dp.toPx()
    val years = listOf(1, 2, 5, 10).first { slot * 12 * it >= yearWidth || it == 10 }
    val firstYearFits = (13 - months.first().monthValue) * slot >= yearWidth
    months.forEachIndexed { i, month ->
        val on = month == selected
        if ((month.monthValue - 1) % step == 0 && (selected == null || on || step == 1 || abs(months.indexOf(selected) - i) * slot >= widest * 1.15f) || on) {
            text(style, Dates.monthShort(month), middle(i), y, if (on) style.picked else style.axis)
        }
        if (severalYears && (i == 0 && firstYearFits || month.monthValue == 1 && month.year % years == 0)) text(style, month.year.toString(), middle(i), y + style.line.toPx(), style.axis)
    }
}

/** Napis wyśrodkowany na [x], dosunięty do krawędzi, gdy by za nią wystawał. */
private fun DrawScope.text(style: ChartText, text: String, x: Float, y: Float, look: TextStyle) {
    val measured = style.measurer.measure(text, look, softWrap = false, maxLines = 1)
    val left = (x - measured.size.width / 2f).coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
    drawText(measured, topLeft = Offset(left, y))
}

/** [line] to miejsce na jeden wiersz opisu, rosnące razem z czcionką telefonu. */
private class ChartText(val measurer: TextMeasurer, val line: Dp, val value: TextStyle, val axis: TextStyle, val picked: TextStyle) {
    /** Miejsce na najdłuższą liczbę podziałki. */
    fun left(labels: List<String>, density: Density): Dp = with(density) { labels.maxOf { measurer.measure(it, axis).size.width }.toDp() } + 8.dp

    companion object {
        @Composable
        fun current() = ChartText(
            rememberTextMeasurer(cacheSize = 64),
            with(LocalDensity.current) { 17.sp.toDp() },
            TextStyle(color = App.colors.ink, fontFamily = Inter, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            TextStyle(color = App.colors.secondary, fontFamily = Inter, fontSize = 13.sp),
            TextStyle(color = App.colors.ink, fontFamily = Inter, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}
