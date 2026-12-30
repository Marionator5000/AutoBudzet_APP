package pl.autobudzet.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.FontUpTo
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.core.Against
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.GroupCost
import pl.autobudzet.core.Numbers

internal val cheaper = Color(0xFF1F6B36)
internal val dearer = Color(0xFF8A5200)

internal val summerColor = Color(0xFFC77700)
internal val winterColor = Color(0xFF3A48A8)

private val nothing = AnnotatedString("–")

/** Liczba z jednostką; [size] to jej wielkość względem liczby. */
private fun withUnit(value: String, unit: String, size: Float) = buildAnnotatedString {
    append(value)
    withStyle(SpanStyle(fontSize = size.em, letterSpacing = 0.em)) { append(" $unit") }
}

/** Najważniejsza liczba zakładki; pod nią zdanie [note] albo cokolwiek innego. */
@Composable
internal fun Hero(value: String?, unit: String, note: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            value?.let { withUnit(it, unit, if (unit == "zł") 1f else 0.42f) } ?: nothing, color = App.colors.ink,
            autoSize = TextAutoSize.StepBased(26.sp, 52.sp, 1.sp), lineHeight = 1.05.em, letterSpacing = (-0.03).em, maxLines = 1, softWrap = false,
        )
        note()
    }
}

/** Porównanie ze strzałką: w dół, gdy wydano mniej, i w górę, gdy więcej. */
@Composable
internal fun Compared(text: String, more: Boolean?) {
    if (more == null) return Note(text)
    val color = if (more) dearer else cheaper
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (more) AppIcons.ArrowUp else AppIcons.ArrowDown, contentDescription = null, Modifier.size(18.dp), color)
        Text(text, color = color, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    }
}

/** [value] jest puste, gdy danych jest za mało; wtedy zamiast liczby jest kreska. */
internal class Figure(val label: String, val value: String?, val unit: String, val note: String? = null)

/** Liczby w dwóch kolumnach. */
@Composable
internal fun Tiles(vararg figures: Figure) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        figures.toList().chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                row.forEach { figure ->
                    Column(
                        Modifier.weight(1f).background(App.colors.card, AppShape).semantics(mergeDescendants = true) {}.padding(CARD_PADDING, 12.dp),
                        Arrangement.spacedBy(3.dp),
                    ) {
                        FontUpTo(1.5f) {
                            Text(
                                figure.label, color = App.colors.secondary, autoSize = TextAutoSize.StepBased(9.sp, 13.sp, 0.5.sp), lineHeight = 1.3.em, maxLines = 1, softWrap = false,
                            )
                        }
                        Text(
                            figure.value?.let { withUnit(it, figure.unit, 0.58f) } ?: nothing, color = App.colors.ink,
                            autoSize = TextAutoSize.StepBased(16.sp, 22.sp, 1.sp), lineHeight = 1.15.em, letterSpacing = (-0.03).em, maxLines = 1, softWrap = false,
                        )
                        // Pusty wiersz obok dopisku, żeby oba kafelki były tak samo wysokie
                        if (row.any { it.note != null }) Text(figure.note.orEmpty(), color = App.colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Section(title: String, side: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            SectionName(title)
            side?.invoke()
        }
        content()
    }
}

@Composable
internal fun SectionName(title: String) = Text(title, Modifier.semantics { heading() }, color = App.colors.ink, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)

@Composable
internal fun Side(text: String) = Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)

/** Objaśnienie przerywanej linii na wykresie. */
@Composable
internal fun Average(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = App.colors.ink
        Canvas(Modifier.size(22.dp, 4.dp)) {
            drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        }
        Side("średnio $text")
    }
}

@Composable
internal fun Legend(vararg items: Pair<Color, String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (color, name) ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp, 4.dp).background(color, RoundedCornerShape(2.dp)))
                Text(name, color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** Objaśnienie kropek na wykresie. */
@Composable
internal fun Dots(vararg items: Pair<Color, String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (color, name) ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Text(name, color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** Co pokazuje dotknięty słupek albo punkt. */
@Composable
internal fun Picked(title: String, value: String, detail: String?) {
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).semantics(mergeDescendants = true) {}.padding(CARD_PADDING, 12.dp), Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = App.colors.ink, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.02).em, maxLines = 1, softWrap = false)
        }
        if (!detail.isNullOrEmpty()) Text(detail, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

/** Wiersz listy; z [onClick] otwiera podgląd wpisu. */
@Composable
internal fun ListRow(title: String, detail: String, value: String, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().then(if (onClick == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(role = Role.Button, onClick = onClick))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(title, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp)
                Text(detail, color = App.colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
            }
            Text(value, color = App.colors.ink, fontSize = 18.sp, letterSpacing = (-0.02).em, maxLines = 1, softWrap = false)
        }
        HorizontalDivider(color = App.colors.line)
    }
}

/** Podział całości na jednym pasku; nazwy i kwoty są w wierszach pod nim. */
@Composable
internal fun SplitBar(groups: List<GroupCost>) = SplitBar(*groups.map { CategoryLook.of(it.id).ink to it.amountGr }.toTypedArray())

@Composable
internal fun SplitBar(vararg parts: Pair<Color, Long>) {
    Row(Modifier.fillMaxWidth().height(14.dp), Arrangement.spacedBy(2.dp)) {
        parts.forEachIndexed { i, (color, amountGr) ->
            val start = if (i == 0) 7.dp else 0.dp
            val end = if (i == parts.lastIndex) 7.dp else 0.dp
            Box(Modifier.weight(amountGr.toFloat()).fillMaxHeight().background(color, RoundedCornerShape(start, end, end, start)))
        }
    }
}

/** Kategoria z kwotą i paskiem liczonym względem największej ([maxGr]). */
@Composable
internal fun GroupRow(name: String, id: Long, value: String, amountGr: Long, maxGr: Long, share: String?, modifier: Modifier = Modifier, bold: Boolean = false, mark: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(4.dp)
    Row(modifier.fillMaxWidth().heightIn(min = 58.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CategoryIcon(id, null, 40.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f, fill = false), color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
                    mark()
                }
                Text(value, color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                if (share != null) Text(share, Modifier.widthIn(min = 38.dp), color = App.colors.secondary, fontSize = 15.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.End)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(App.colors.surface, shape)) {
                Box(Modifier.fillMaxWidth((amountGr.toFloat() / maxGr).coerceIn(0.02f, 1f)).height(8.dp).background(CategoryLook.of(id).ink, shape))
            }
        }
    }
}

/** Podkategorie pod rozwiniętą kategorią. */
@Composable
internal fun Parts(parts: List<GroupCost>) {
    Column(Modifier.padding(start = 52.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
        parts.forEach { part ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text(part.name, Modifier.weight(1f), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
                Text("${Numbers.money(part.amountGr)} zł", color = App.colors.secondary, fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Koszty podzielone na kole, w kolorach kategorii, z sumą w środku. */
@Composable
internal fun Ring(groups: List<GroupCost>, totalGr: Long, modifier: Modifier = Modifier) {
    Box(modifier.size(230.dp).semantics(mergeDescendants = true) {}, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 34.dp.toPx()
            val inset = width / 2
            val whole = groups.sumOf { it.amountGr }.toFloat()
            // Przerwa między częściami; jedna kategoria to całe koło
            val gap = if (groups.size == 1) 0f else Math.toDegrees(2.dp.toPx() / ((size.width - width) / 2).toDouble()).toFloat()
            var from = -90f
            groups.forEach { group ->
                val sweep = group.amountGr / whole * 360
                drawArc(CategoryLook.of(group.id).ink, from + gap / 2, maxOf(sweep - gap, 0.5f), useCenter = false, Offset(inset, inset), Size(size.width - width, size.height - width), style = Stroke(width))
                from += sweep
            }
        }
        FontUpTo(1.3f) {
            Column(Modifier.width(140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Side("razem")
                Text(
                    withUnit(Numbers.zloty(totalGr), "zł", 0.58f), color = App.colors.ink, autoSize = TextAutoSize.StepBased(13.sp, 26.sp, 1.sp), lineHeight = 1.15.em, letterSpacing = (-0.03).em, maxLines = 1, softWrap = false,
                )
            }
        }
    }
}

/** Kategoria pod kołem: udział i, gdy dni jest dość, koszt na dzień. */
@Composable
internal fun ShareRow(group: GroupCost, totalGr: Long, days: Int?, open: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).semantics { stateDescription = if (open) "rozwinięta" else "zwinięta" }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            CategoryIcon(group.id, null, 34.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(group.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = if (open) FontWeight.SemiBold else FontWeight.Medium)
                Side(listOfNotNull(percent(group.amountGr, totalGr), days?.let { "${Numbers.money((group.amountGr + it / 2) / it)} zł na dzień" }).joinToString())
            }
            Text("${Numbers.money(group.amountGr)} zł", color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
        if (open && group.parts.isNotEmpty()) Parts(group.parts)
        HorizontalDivider(color = App.colors.line)
    }
}

/** Ostatni pomiar między najniższym a najwyższym; kreska to średnia. */
@Composable
internal fun Scale(name: String, against: Against, unit: String, format: (Long) -> String, note: String? = null) {
    val description = "$name: ostatnio ${format(against.last)} $unit, najmniej ${format(against.low)}, średnio ${format(against.average)}, najwięcej ${format(against.high)}"
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }, Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(withUnit(format(against.last), unit, 0.68f), color = App.colors.ink, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.02).em, maxLines = 1, softWrap = false)
        }
        val (line, ink, accent, back) = listOf(App.colors.line, App.colors.ink, App.colors.accent, App.colors.background)
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val side = 11.dp.toPx()
            fun at(value: Long) = side + (size.width - 2 * side) * ((value - against.low).toFloat() / (against.high - against.low)).coerceIn(0f, 1f)
            drawRoundRect(line, Offset(0f, center.y - 4.dp.toPx()), Size(size.width, 8.dp.toPx()), CornerRadius(4.dp.toPx()))
            drawLine(ink, Offset(at(against.average), 2.dp.toPx()), Offset(at(against.average), size.height - 2.dp.toPx()), 2.dp.toPx())
            drawCircle(back, 11.dp.toPx(), Offset(at(against.last), center.y))
            drawCircle(accent, 8.dp.toPx(), Offset(at(against.last), center.y))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Side(format(against.low))
            Side("średnio ${format(against.average)}")
            Side(format(against.high))
        }
        if (note != null) Note(note)
    }
}

internal fun percent(partGr: Long, wholeGr: Long): String {
    val percent = if (wholeGr <= 0) 0 else (partGr * 100 + wholeGr / 2) / wholeGr
    return if (percent == 0L && partGr > 0) "<1%" else "$percent%"
}

/** Kategoria jednym słowem, do zdania pod wykresem. */
internal fun shortName(group: GroupCost): String = when (group.id) {
    BuiltInCategories.FUEL -> "paliwo"
    BuiltInCategories.PURCHASE -> "zakup auta"
    BuiltInCategories.INSURANCE -> "formalności"
    BuiltInCategories.SERVICE -> "serwis"
    BuiltInCategories.TYRES -> "opony"
    BuiltInCategories.UPKEEP -> "eksploatacja"
    BuiltInCategories.ROADS -> "parkingi i drogi"
    BuiltInCategories.ACCESSORIES -> "akcesoria"
    else -> group.name.replaceFirstChar { it.lowercase() }
}
