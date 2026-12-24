package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import pl.autobudzet.core.ChartPoint
import pl.autobudzet.core.Dates
import pl.autobudzet.core.GroupCost
import pl.autobudzet.core.MonthCost
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.chartLabels
import pl.autobudzet.core.plural

private val plotHeight = 104.dp

/** Część słupków należąca do jednego auta. */
class MonthPart(val color: Color, val months: List<MonthCost>)

/** Kolory aut na wykresach, po kolei; przy większej liczbie aut zaczynają się od nowa. */
val carColors: List<Color> = listOf(Color(0xFFD01F3C), Color(0xFF0B5F96), Color(0xFFB06F00), Color(0xFF1F6B36), Color(0xFF5B3AA6))

/** Koszty miesięczne; słupek bieżącego miesiąca jest wyróżniony. Z [parts] słupki dzielą się na auta, w ich kolorach. */
@Composable
fun MonthBars(months: List<MonthCost>, current: YearMonth, parts: List<MonthPart> = emptyList()) {
    val measurer = rememberTextMeasurer()
    val style = ChartText.current()
    val bar = App.colors.bar
    val accent = App.colors.accent
    val amounts = months.map { it.amountGr }
    val severalYears = months.first().month.year != months.last().month.year
    val valueLabels = if (months.size <= 7) months.indices.toSet() else chartLabels(amounts) - amounts.indexOf(amounts.min())
    val description = "Koszty miesięczne: " + months.joinToString { "${Dates.month(it.month)} ${Numbers.zloty(it.amountGr)} zł" }
    val line = style.line()
    Canvas(Modifier.fillMaxWidth().height(line * (if (severalYears) 3 else 2) + plotHeight + 10.dp).semantics { contentDescription = description }) {
        val lineHeight = line.toPx()
        val base = lineHeight + 4.dp.toPx() + plotHeight.toPx()
        val slot = size.width / months.size
        val widest = months.maxOf { measurer.measure(Dates.monthShort(it.month), style.axis).size.width } + 5.dp.toPx()
        val step = listOf(1, 2, 3, 6, 12).first { slot * it >= widest || it == 12 }
        val width = minOf(maxOf(slot - 4.dp.toPx(), slot * 0.6f), 44.dp.toPx())
        val max = amounts.max().coerceAtLeast(1)
        var yearShown = false
        months.forEachIndexed { i, month ->
            val middle = slot * (i + 0.5f)
            val height = plotHeight.toPx() * month.amountGr / max
            if (month.amountGr > 0 && parts.isEmpty()) column(middle - width / 2, base, width, height.coerceAtLeast(2.dp.toPx()), if (month.month == current) accent else bar)
            var bottom = base
            val shown = parts.mapNotNull { part -> part.months.find { it.month == month.month }?.amountGr?.takeIf { it > 0 }?.let { part.color to it } }
            shown.forEachIndexed { k, (color, amount) ->
                val part = plotHeight.toPx() * amount / max
                // Zaokrąglona jest tylko góra całego słupka
                if (k == shown.lastIndex) column(middle - width / 2, bottom, width, part.coerceAtLeast(2.dp.toPx()), color)
                else drawRect(color, Offset(middle - width / 2, bottom - part), Size(width, part))
                bottom -= part
            }
            if (i in valueLabels) label(measurer, Numbers.zloty(month.amountGr), middle, base - height - 4.dp.toPx() - lineHeight, style.value)
            if ((month.month.monthValue - 1) % step == 0) {
                label(measurer, Dates.monthShort(month.month), middle, base + 6.dp.toPx(), style.axis)
                if (severalYears && (!yearShown || month.month.monthValue == 1)) {
                    label(measurer, month.month.year.toString(), middle, base + 6.dp.toPx() + lineHeight, style.axis)
                    yearShown = true
                }
            }
        }
    }
}

/** Słupek z zaokrągloną górą, stojący na linii zera. */
private fun DrawScope.column(left: Float, base: Float, width: Float, height: Float, color: Color) {
    val corner = CornerRadius(minOf(6.dp.toPx(), width / 2, height))
    drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, base - height, left + width, base), corner, corner)) }, color)
}

/** Kolejne pomiary połączone linią, w równych odstępach. Opisane są tylko niektóre punkty, patrz [chartLabels]. */
@Composable
fun LineChart(name: String, points: List<ChartPoint>, color: Color, format: (Long) -> String) {
    val measurer = rememberTextMeasurer()
    val style = ChartText.current()
    val background = App.colors.background
    val values = points.map { it.value }
    val low = values.min()
    val high = values.max()
    val labels = chartLabels(values)
    val summary = if (points.size == 1) format(low) else "od ${format(low)} do ${format(high)}, ostatni ${format(values.last())}"
    val description = "$name: ${plural(points.size, "pomiar", "pomiary", "pomiarów")}, $summary"
    val line = style.line()
    Canvas(Modifier.fillMaxWidth().height(line * 3 + plotHeight * 0.75f + 20.dp).semantics { contentDescription = description }) {
        val lineHeight = line.toPx()
        val side = 20.dp.toPx()
        val top = lineHeight + 8.dp.toPx()
        val plot = plotHeight.toPx() * 0.75f
        val spots = points.mapIndexed { i, point ->
            val x = if (points.size == 1) size.width / 2 else side + (size.width - 2 * side) * i / (points.size - 1)
            val share = if (high == low) 0.5f else (high - point.value).toFloat() / (high - low)
            Offset(x, top + plot * share)
        }
        val path = Path().apply { spots.forEachIndexed { i, spot -> if (i == 0) moveTo(spot.x, spot.y) else lineTo(spot.x, spot.y) } }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        spots.forEachIndexed { i, spot ->
            if (i !in labels) return@forEachIndexed
            val radius = if (i == spots.lastIndex) 6.dp else 4.dp
            drawCircle(background, radius.toPx() + 2.dp.toPx(), spot)
            drawCircle(color, radius.toPx(), spot)
        }
        labels.forEach { i ->
            // W dołku linia idzie w górę z obu stron, więc opis nad punktem by na nią wszedł
            val valley = i in 1..<values.lastIndex && values[i - 1] >= values[i] && values[i + 1] >= values[i] && values[i] < high
            label(measurer, format(values[i]), spots[i].x, spots[i].y + if (valley) 7.dp.toPx() else -lineHeight - 7.dp.toPx(), style.value)
            label(measurer, Dates.short(points[i].date), spots[i].x, size.height - lineHeight, style.axis)
        }
    }
}

/** Udział kategorii w kosztach; długość paska jest liczona względem największej. Dotknięcie rozwija podkategorie. */
@Composable
fun ShareBars(groups: List<GroupCost>) {
    val shape = RoundedCornerShape(4.dp)
    val max = groups.maxOf { it.amountGr }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    Column {
        groups.forEach { group ->
            val on = group.id == open
            val expandable = if (group.parts.isEmpty()) Modifier else {
                Modifier.clickable(role = Role.Button) { open = if (on) null else group.id }.semantics { stateDescription = if (on) "rozwinięta" else "zwinięta" }
            }
            Row(expandable.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                CategoryIcon(group.id, null, 40.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Text(group.name, Modifier.weight(1f, fill = false), color = App.colors.ink, fontSize = 15.sp, lineHeight = 19.sp)
                        if (group.parts.isNotEmpty()) Icon(AppIcons.Forward, contentDescription = null, Modifier.size(14.dp).rotate(if (on) 90f else 0f), App.colors.secondary)
                    }
                    Amount(group.amountGr, FontWeight.SemiBold, App.colors.ink)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(App.colors.surface, shape)) {
                    Box(Modifier.fillMaxWidth(group.amountGr.toFloat() / max).height(8.dp).background(CategoryLook.of(group.id).ink, shape))
                }
                }
            }
            if (on) {
                Column(Modifier.padding(start = 52.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                    group.parts.forEach { part ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                            Text(part.name, Modifier.weight(1f), color = App.colors.secondary, fontSize = 15.sp)
                            Amount(part.amountGr, FontWeight.Normal, App.colors.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Amount(gr: Long, weight: FontWeight, color: Color) =
    Text("${Numbers.money(gr)} zł", color = color, fontSize = 15.sp, fontWeight = weight, maxLines = 1, softWrap = false)

private class ChartText(val value: TextStyle, val axis: TextStyle) {
    /** Miejsce na jeden wiersz opisu, rosnące razem z czcionką telefonu. */
    @Composable
    fun line() = with(LocalDensity.current) { 17.sp.toDp() }

    companion object {
        @Composable
        fun current() = ChartText(
            TextStyle(color = App.colors.ink, fontFamily = Lexend, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            TextStyle(color = App.colors.secondary, fontFamily = Lexend, fontSize = 12.sp),
        )
    }
}

/** Napis wyśrodkowany na [x], dosunięty do krawędzi, gdy by za nią wystawał. */
private fun DrawScope.label(measurer: TextMeasurer, text: String, x: Float, y: Float, style: TextStyle) {
    val measured = measurer.measure(text, style, softWrap = false, maxLines = 1)
    val left = (x - measured.size.width / 2f).coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
    drawText(measured, topLeft = Offset(left, y.coerceAtLeast(0f)))
}
