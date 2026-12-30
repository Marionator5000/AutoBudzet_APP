package pl.autobudzet.app.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.core.ChartPoint
import pl.autobudzet.core.CostRow
import pl.autobudzet.core.CostTable
import pl.autobudzet.core.Dates
import pl.autobudzet.core.MonthCost
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.OdometerHistory
import pl.autobudzet.core.Period
import pl.autobudzet.core.ReportFigure
import pl.autobudzet.core.ReportFuel
import pl.autobudzet.core.ReportWork
import pl.autobudzet.core.SaleReport
import pl.autobudzet.core.WorkKind
import pl.autobudzet.core.chartScale
import pl.autobudzet.core.lineScale
import pl.autobudzet.core.plural

/** Kartka A4 w punktach, w których mierzy ją PDF. */
const val PAGE_WIDTH = 595
const val PAGE_HEIGHT = 842

/** Wszystkie wymiary niżej są jak na makiecie, gdzie kartka ma 794 na 1123. */
private const val SCALE = PAGE_WIDTH / 794f
private const val LEFT = 56f
private const val RIGHT = 794f - LEFT
private const val TOP = 52f

/** Niżej jest już tylko stopka. */
private const val BOTTOM = 1046f
private const val FOOTER = 1086f

private const val INK = 0xFF1D1626.toInt()
private const val GREY = 0xFF625A6E.toInt()
private const val LINE = 0xFFE2DBE9.toInt()
private const val ACCENT = 0xFFD01F3C.toInt()
private const val CARD = 0xFFF5F3F8.toInt()
private const val QUIET = 0xFF8F80A6.toInt()

private const val ZLOTY = 100L

/**
 * Rozkłada raport na kartki. Rysunek powstaje w dwóch krokach, bo liczbę stron w stopce zna się dopiero na końcu.
 * [inter] to krój aplikacji; polskie znaki są w nim wszystkie.
 */
class ReportPages(private val report: SaleReport, private val inter: Typeface?) {
    private val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()

    /** Jeden krój na grubość: każdy nowy trafia do pliku osobno, a napisów są setki. */
    private val faces = mutableMapOf<Int, Typeface>()

    /** Miejsce, w którym zaczyna się następna część. */
    private var y = TOP
    val count: Int get() = pages.size

    init {
        newPage()
        first()
        if (report.works.isNotEmpty()) works()
        report.costs?.let { costs(it, report.months) }
        report.fuel?.let(::fuel)
        pages.forEachIndexed { i, page ->
            page += { canvas ->
                canvas.drawLine(LEFT, FOOTER - 21, RIGHT, FOOTER - 21, stroke(LINE, 1f))
                canvas.drawText("Dane wpisane przez właściciela w aplikacji AutoBudżet.", LEFT, FOOTER, text(13, GREY))
                canvas.drawText("Strona ${i + 1} z ${pages.size}", RIGHT, FOOTER, text(13, GREY, align = Paint.Align.RIGHT))
            }
        }
    }

    fun draw(page: Int, canvas: Canvas) {
        canvas.save()
        canvas.scale(SCALE, SCALE)
        pages[page].forEach { it(canvas) }
        canvas.restore()
    }

    private fun newPage() {
        pages += mutableListOf<(Canvas) -> Unit>()
        y = TOP
    }

    /** Następna część zaczyna nową kartkę, gdy na tej nie zmieści się [height]. */
    private fun room(height: Float) {
        if (y + height > BOTTOM) newPage()
    }

    /** Duża część zaczyna się od nowej kartki, chyba że na tej jest jeszcze więcej niż połowa miejsca. */
    private fun section() {
        if (y > TOP + (BOTTOM - TOP) * 0.45f) newPage()
    }

    private fun draw(step: (Canvas) -> Unit) {
        pages.last() += step
    }

    private fun text(size: Int, color: Int = INK, weight: Int = 400, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).also {
        it.typeface = faces.getOrPut(weight) { inter.weighing(weight) }
        it.textSize = size.toFloat()
        it.color = color
        it.textAlign = align
        it.letterSpacing = if (size >= 22) -0.03f else 0f
    }

    private fun Typeface?.weighing(weight: Int): Typeface {
        if (this == null) return if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return Paint().also { it.typeface = this; it.fontVariationSettings = "'wght' $weight" }.typeface
    }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).also {
        it.style = Paint.Style.STROKE
        it.strokeWidth = width
        it.color = color
        it.strokeJoin = Paint.Join.ROUND
        it.strokeCap = Paint.Cap.ROUND
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }

    /** Wiersze, z których każdy mieści się w [width]; słowo dłuższe niż wiersz jest dzielone. */
    private fun wrap(text: String, paint: Paint, width: Float): List<String> {
        val rows = mutableListOf<String>()
        var row = ""
        for (word in text.split(' ', '\n').filter { it.isNotEmpty() }) {
            var rest = word
            val longer = if (row.isEmpty()) rest else "$row $rest"
            if (paint.measureText(longer) <= width) {
                row = longer
                continue
            }
            if (row.isNotEmpty()) rows += row
            while (paint.measureText(rest) > width) {
                val fits = paint.breakText(rest, true, width, null).coerceAtLeast(1)
                rows += rest.take(fits)
                rest = rest.drop(fits)
            }
            row = rest
        }
        return if (row.isEmpty()) rows else rows + row
    }

    /** Największy rozmiar od [size] w dół, przy którym [value] mieści się w [width]. */
    private fun fitting(value: String, size: Int, width: Float, weight: Int = 400): Paint =
        (size downTo 9).asSequence().map { text(it, weight = weight) }.firstOrNull { it.measureText(value) <= width } ?: text(9, weight = weight)

    private fun heading(title: String, side: String? = null) {
        val at = y
        draw { canvas ->
            canvas.drawText(title, LEFT, at + 18, text(18, weight = 600))
            if (side != null) canvas.drawText(side, RIGHT, at + 18, text(13, GREY, align = Paint.Align.RIGHT))
        }
        y += 34
    }

    private fun first() {
        val at = y
        // Bardzo długa nazwa jest mniejsza, żeby nie zabrała połowy kartki
        val size = if (wrap(report.title, text(36, weight = 500), RIGHT - LEFT).size <= 2) 36 else 22
        val step = if (size == 36) 40 else 28
        val name = wrap(report.title, text(size, weight = 500), RIGHT - LEFT)
        draw { canvas ->
            canvas.drawText("Historia auta", LEFT, at + 15, text(15, ACCENT, 600))
            name.forEachIndexed { i, row -> canvas.drawText(row, LEFT, at + 57 + i * step, text(size, weight = 500)) }
            canvas.drawText(Dates.long(report.made), RIGHT, at + 15, text(15, GREY, align = Paint.Align.RIGHT))
        }
        y += 57 + (name.size - 1) * step
        val details = wrap((listOf(report.subtitle) + report.ids).joinToString("  ·  "), text(15), RIGHT - LEFT)
        details.forEach { row ->
            y += 24
            val line = y
            draw { it.drawText(row, LEFT, line, text(15, GREY)) }
        }
        y += 16
        val under = y
        draw { it.drawLine(LEFT, under, RIGHT, under, stroke(ACCENT, 3f).apply { strokeCap = Paint.Cap.BUTT }) }
        y += 26
        tiles(report.figures)
        report.odometer?.let(::odometer)
        if (report.facts.isNotEmpty()) facts(report.facts)
        if (report.summary.isNotEmpty()) {
            room(34f + 74)
            heading("W skrócie", "bez ceny zakupu")
            tiles(report.summary)
        }
    }

    private fun tiles(figures: List<ReportFigure>) {
        if (figures.isEmpty()) return
        val gap = 10f
        val width = (RIGHT - LEFT - gap * 3) / 4
        figures.chunked(4).forEach { row ->
            val at = y
            draw { canvas ->
                row.forEachIndexed { i, figure ->
                    val x = LEFT + i * (width + gap)
                    canvas.drawRoundRect(x, at, x + width, at + 74, 10f, 10f, fill(CARD))
                    canvas.drawText(figure.label, x + 14, at + 26, fitting(figure.label, 13, width - 28).apply { color = GREY })
                    val unit = text(15, GREY)
                    val space = if (figure.unit.isEmpty()) 0f else unit.measureText(" ${figure.unit}")
                    val value = fitting(figure.value, 22, width - 28 - space)
                    canvas.drawText(figure.value, x + 14, at + 54, value)
                    if (figure.unit.isNotEmpty()) canvas.drawText(" ${figure.unit}", x + 14 + value.measureText(figure.value), at + 54, unit)
                }
            }
            y += 84
        }
        y += 16
    }

    private fun odometer(odometer: OdometerHistory) {
        room(400f)
        heading("Przebieg w czasie", "stan licznika w km")
        val kinds = odometer.events.map { it.kind }.distinct().sorted()
        legend(kinds)
        val points = odometer.readings.map { ChartPoint(it.date, it.km.toLong()) }
        val period = Period(points.first().date, points.last().date)
        val chart = Chart(y, 236f, 58f, lineScale(points.map { it.value }, 1), period) { Numbers.km(it.toInt()) }
        draw { canvas ->
            chart.grid(canvas)
            chart.months(canvas)
            val line = Path()
            points.forEachIndexed { i, point -> chart.at(point).let { (x, y) -> if (i == 0) line.moveTo(x, y) else line.lineTo(x, y) } }
            val under = Path(line).apply { lineTo(chart.at(points.last()).first, chart.base); lineTo(chart.at(points.first()).first, chart.base); close() }
            canvas.drawPath(under, fill(ACCENT).apply { alpha = 18 })
            canvas.drawPath(line, stroke(ACCENT, 2.5f))
            odometer.events.forEach { event ->
                val (x, y) = chart.at(ChartPoint(event.date, event.km.toLong()))
                canvas.drawCircle(x, y, 6.5f, fill(Color.WHITE))
                canvas.drawCircle(x, y, 5f, fill(event.kind.color))
            }
        }
        y = chart.bottom + 8
        if (odometer.events.isNotEmpty()) {
            val at = y + 13
            val where = if (report.works.isEmpty()) "" else " Pełna lista jest dalej w raporcie."
            draw { it.drawText("Każda kropka to praca przy aucie.$where", LEFT, at, text(13, GREY)) }
            y += 20
        }
        y += 18
    }

    private val WorkKind.color get() = CategoryLook.of(mainId).ink.toArgb()

    private fun legend(kinds: List<WorkKind>) {
        if (kinds.isEmpty()) return
        val names = mapOf(WorkKind.SERVICE to "serwis", WorkKind.INSPECTION to "przegląd", WorkKind.TYRES to "opony")
        val at = y
        draw { canvas ->
            var x = LEFT
            val name = text(15)
            kinds.forEach { kind ->
                canvas.drawCircle(x + 5, at + 8, 5f, fill(kind.color))
                canvas.drawText(names.getValue(kind), x + 17, at + 13, name)
                x += 17 + name.measureText(names.getValue(kind)) + 18
            }
        }
        y += 32
    }

    /** Dwie kolumny; za długi podpis albo wartość zajmuje dwa wiersze. */
    private fun facts(facts: List<ReportFigure>) {
        val gap = 32f
        val width = (RIGHT - LEFT - gap) / 2
        room(34f + 46)
        heading("Stan na dziś")
        y -= 6
        facts.chunked(2).forEach { row ->
            val cells = row.map { fact ->
                val value = wrap(fact.value, text(15, weight = 600), width * 0.6f)
                val used = value.maxOf { text(15, weight = 600).measureText(it) }
                wrap(fact.label, text(15), width - used - 12) to value
            }
            val lines = cells.maxOf { maxOf(it.first.size, it.second.size) }
            val height = 26f + lines * 20
            room(height)
            val at = y
            draw { canvas ->
                cells.forEachIndexed { i, (label, value) ->
                    val x = LEFT + i * (width + gap)
                    fun top(size: Int) = at + (height - size * 20) / 2 + 15
                    label.forEachIndexed { k, line -> canvas.drawText(line, x, top(label.size) + k * 20, text(15, GREY)) }
                    value.forEachIndexed { k, line -> canvas.drawText(line, x + width, top(value.size) + k * 20, text(15, weight = 600, align = Paint.Align.RIGHT)) }
                    canvas.drawLine(x, at + height, x + width, at + height, stroke(LINE, 1f))
                }
            }
            y += height
        }
        y += 26
    }

    private fun works() {
        section()
        heading("Co i kiedy było robione", plural(report.works.size, "wpis", "wpisy", "wpisów"))
        legend(report.works.map { it.kind }.distinct().sorted())
        worksHeader()
        report.works.groupBy { it.date.year }.forEach { (year, inYear) ->
            // Rok nie zostaje sam na dole kartki
            if (y + 48 + Row(inYear.first()).height > BOTTOM) nextWorks()
            val at = y
            val sum = inYear.sumOf { it.amountGr ?: 0 }.takeIf { it > 0 }?.let { ", ${Numbers.zloty(it)} zł" }.orEmpty()
            draw { canvas ->
                val title = text(18, weight = 600)
                canvas.drawText("$year", LEFT, at + 36, title)
                canvas.drawText(plural(inYear.size, "wpis", "wpisy", "wpisów") + sum, LEFT + title.measureText("$year") + 10, at + 36, text(13, GREY))
            }
            y += 48
            inYear.forEach(::work)
        }
        y += 26
    }

    private fun nextWorks() {
        newPage()
        heading("Co i kiedy było robione", "ciąg dalszy")
        worksHeader()
    }

    private fun worksHeader() {
        val at = y
        val amounts = report.works.any { it.amountGr != null }
        draw { canvas ->
            val label = text(13, GREY)
            canvas.drawText("Data", LEFT, at + 13, label)
            canvas.drawText("Przebieg", DATE_END, at + 13, label)
            canvas.drawText("Co zrobiono", KM_END, at + 13, label)
            if (amounts) canvas.drawText("Koszt", RIGHT, at + 13, text(13, GREY, align = Paint.Align.RIGHT))
            canvas.drawLine(LEFT, at + 23, RIGHT, at + 23, stroke(INK, 1f))
        }
        y += 24
    }

    /** Praca rozłożona na wiersze; najdłuższe opisy są ucięte, bo jedna praca nie może zająć całej kartki. */
    private inner class Row(work: ReportWork) {
        val cost = work.amountGr?.let { "${Numbers.money(it)} zł" }
        val width = RIGHT - KM_END - 19 - if (cost == null) 0f else text(15).measureText(cost) + 16
        val names = wrap(work.names.mapIndexed { i, name -> if (i == 0) name else name.replaceFirstChar { if (name.getOrNull(1)?.isLowerCase() == true) it.lowercase() else it.toString() } }.joinToString(), text(15, weight = 500), width).upTo(MOST_ROWS)
        val more = listOfNotNull(work.place, work.notes).flatMap { wrap(it, text(13), width).upTo(MOST_ROWS) }
        val height = 16f + names.size * 20 + more.size * 17
    }

    private fun List<String>.upTo(most: Int) = if (size <= most) this else take(most - 1) + (this[most - 1].dropLast(1) + "…")

    private fun work(work: ReportWork) {
        val row = Row(work)
        val (names, more, cost) = Triple(row.names, row.more, row.cost)
        val height = row.height
        if (y + height > BOTTOM) nextWorks()
        val at = y
        draw { canvas ->
            canvas.drawText(Dates.dayMonth(work.date), LEFT, at + 23, text(15))
            canvas.drawText(work.km?.let { "${Numbers.km(it)} km" } ?: "–", DATE_END, at + 23, text(15))
            canvas.drawCircle(KM_END + 5, at + 18, 5f, fill(work.kind.color))
            names.forEachIndexed { i, line -> canvas.drawText(line, KM_END + 19, at + 23 + i * 20, text(15, weight = 500)) }
            more.forEachIndexed { i, line -> canvas.drawText(line, KM_END + 19, at + 20 + names.size * 20 + i * 17, text(13, GREY)) }
            if (cost != null) canvas.drawText(cost, RIGHT, at + 23, text(15, align = Paint.Align.RIGHT))
            canvas.drawLine(LEFT, at + height, RIGHT, at + height, stroke(LINE, 1f))
        }
        y += height
    }

    private fun costs(table: CostTable, months: List<MonthCost>) {
        section()
        heading("Koszty użytkowania", "bez ceny zakupu")
        // Od prawej: na kilometr, razem i lata
        val columns = table.years + "Razem" + "Na kilometr"
        val ends = columns.indices.map { RIGHT - (columns.lastIndex - it) * COLUMN }
        val nameWidth = ends.first() - COLUMN - LEFT - 19
        fun row(row: CostRow, bold: Boolean) {
            val name = wrap(row.name, text(15, weight = if (bold) 600 else 500), nameWidth)
            val height = 16f + name.size * 20
            room(height)
            val at = y
            val values = row.byYearGr.map { "${Numbers.zloty(it)} zł" } + "${Numbers.zloty(row.totalGr)} zł" + perKm(row)
            draw { canvas ->
                if (!bold) canvas.drawCircle(LEFT + 5, at + 18, 5f, fill(CategoryLook.of(row.mainId).ink.toArgb()))
                name.forEachIndexed { i, line -> canvas.drawText(line, if (bold) LEFT else LEFT + 19, at + 23 + i * 20, text(15, weight = if (bold) 600 else 500)) }
                values.forEachIndexed { i, value ->
                    canvas.drawText(value, ends[i], at + 23, fitting(value, 15, COLUMN - 8, if (bold || i == values.lastIndex - 1) 600 else 400).apply { textAlign = Paint.Align.RIGHT })
                }
                canvas.drawLine(LEFT, at + height, RIGHT, at + height, stroke(LINE, 1f))
            }
            y += height
        }
        val at = y
        draw { canvas ->
            canvas.drawText("Kategoria", LEFT, at + 13, text(13, GREY))
            columns.forEachIndexed { i, name -> canvas.drawText(name, ends[i], at + 13, text(13, GREY, align = Paint.Align.RIGHT)) }
            canvas.drawLine(LEFT, at + 23, RIGHT, at + 23, stroke(INK, 1f))
        }
        y += 24
        table.rows.forEach { row(it, bold = false) }
        row(table.total, bold = true)
        y += 28
        if (months.size > 1) monthBars(months)
    }

    private fun perKm(row: CostRow) = when (val gr = row.perKmGr) {
        null -> "–"
        0L -> if (row.totalGr > 0) "< 0,01 zł" else "0,00 zł"
        else -> "${Numbers.money(gr)} zł"
    }

    private fun monthBars(months: List<MonthCost>) {
        room(240f)
        heading("Koszty w miesiącach", "zł, ${span(months.first().month, months.last().month)}")
        val period = Period(months.first().month.atDay(1), months.last().month.atEndOfMonth())
        val chart = Chart(y, 176f, 52f, chartScale(0, months.maxOf { it.amountGr }, ZLOTY), period, Numbers::zloty)
        draw { canvas ->
            chart.grid(canvas)
            chart.months(canvas, bars = true)
            val slot = (RIGHT - LEFT - 52) / months.size
            val width = minOf(slot * 0.65f, 34f)
            months.forEachIndexed { i, month ->
                if (month.amountGr <= 0) return@forEachIndexed
                val x = LEFT + 52 + slot * (i + 0.5f)
                val top = minOf(chart.y(month.amountGr), chart.base - 1.5f)
                val corner = minOf(3f, width / 2, chart.base - top)
                canvas.drawPath(Path().apply { addRoundRect(x - width / 2, top, x + width / 2, chart.base, floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f), Path.Direction.CW) }, fill(QUIET))
            }
        }
        y = chart.bottom + 26
    }

    private fun fuel(fuel: ReportFuel) {
        val chart = fuel.points.size > 1
        room(if (chart) 330f else 124f)
        heading("Spalanie", "l/100 km, ${span(YearMonth.from(fuel.period.from), YearMonth.from(fuel.period.to))}, średnio ${Numbers.consumption(fuel.averageMl)}")
        if (chart) {
            val plot = Chart(y, 146f, 52f, lineScale(fuel.points.map { it.value }, 100), fuel.period, Numbers::consumption)
            draw { canvas ->
                plot.grid(canvas)
                plot.months(canvas)
                plot.y(fuel.averageMl).let { y -> canvas.drawLine(LEFT + 52, y, RIGHT, y, stroke(INK, 1.5f).apply { strokeCap = Paint.Cap.BUTT; pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f) }) }
                val line = Path()
                fuel.points.forEachIndexed { i, point -> plot.at(point).let { (x, y) -> if (i == 0) line.moveTo(x, y) else line.lineTo(x, y) } }
                canvas.drawPath(line, stroke(ACCENT, 2.5f))
                fuel.points.forEach { point ->
                    val (x, y) = plot.at(point)
                    canvas.drawCircle(x, y, 6.5f, fill(Color.WHITE))
                    canvas.drawCircle(x, y, 4.5f, fill(ACCENT))
                }
            }
            y = plot.bottom + 22
        }
        tiles(fuel.figures)
    }

    /** „sty 2024 – gru 2026” */
    private fun span(from: YearMonth, to: YearMonth) = if (from == to) "${Dates.monthShort(from)} ${from.year}" else "${Dates.monthShort(from)} ${from.year} – ${Dates.monthShort(to)} ${to.year}"

    /** Pole wykresu od [top], wysokie na [height], z podziałką na [scale] i miesiącami pod spodem. */
    private inner class Chart(private val top: Float, height: Float, side: Float, private val scale: List<Long>, private val period: Period, private val format: (Long) -> String) {
        private val left = LEFT + side
        val base = top + 6 + height
        val bottom = base + 24
        private val days = ChronoUnit.DAYS.between(period.from, period.to).coerceAtLeast(1)

        fun y(value: Long) = base - (base - top - 6) * (value - scale.first()) / (scale.last() - scale.first())

        private fun x(date: LocalDate) = left + 8 + (RIGHT - left - 16) * (ChronoUnit.DAYS.between(period.from, date).toFloat() / days).coerceIn(0f, 1f)

        fun at(point: ChartPoint) = x(point.date) to y(point.value)

        fun grid(canvas: Canvas) = scale.forEach { tick ->
            canvas.drawLine(left, y(tick), RIGHT, y(tick), stroke(LINE, 1f))
            canvas.drawText(format(tick), left - 8, y(tick) + 4, text(12, GREY, align = Paint.Align.RIGHT))
        }

        /** Styczeń jest podpisany rokiem, a z pozostałych miesięcy tyle, ile się zmieści. */
        fun months(canvas: Canvas, bars: Boolean = false) {
            val all = generateSequence(YearMonth.from(period.from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(period.to) }.toList()
            if (all.size == 1) return
            val slot = (RIGHT - left) / all.size
            val step = listOf(1, 2, 3, 6, 12).first { slot * it >= 34 || it == 12 }
            // Przy bardzo długiej historii nie każdy styczeń ma miejsce na rok
            val years = listOf(1, 2, 5, 10).first { slot * 12 * it >= 38 || it == 10 }
            var last = Float.NEGATIVE_INFINITY
            all.forEachIndexed { i, month ->
                val january = month.monthValue == 1
                if ((month.monthValue - 1) % step != 0 || january && month.year % years != 0) return@forEachIndexed
                val label = if (january) month.year.toString() else Dates.monthShort(month)
                // Punkty leżą według dni, więc nazwa stoi pod środkiem widocznej części miesiąca
                val seen = Period(maxOf(period.from, month.atDay(1)), minOf(period.to, month.atEndOfMonth()))
                val at = if (bars) left + slot * (i + 0.5f) else (x(seen.from) + x(seen.to)) / 2
                // Kilka dni na brzegu nie zabiera miejsca nazwie sąsiedniego miesiąca albo roku
                if (at - last < 30 || !bars && ChronoUnit.DAYS.between(seen.from, seen.to) < 10) return@forEachIndexed
                last = at
                canvas.drawText(label, at, base + 19, text(12, GREY, align = Paint.Align.CENTER))
            }
        }
    }

    private companion object {
        const val DATE_END = LEFT + 128
        const val KM_END = DATE_END + 108
        const val COLUMN = 82f
        const val MOST_ROWS = 8
    }
}
