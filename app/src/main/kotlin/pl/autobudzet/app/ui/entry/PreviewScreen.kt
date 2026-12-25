package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.car.SplitBar
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.purchase.SplitRow
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.Canister
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.app.ui.theme.tight
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.InstallmentDetails
import pl.autobudzet.core.ItemGroup
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.RefuelDetails
import pl.autobudzet.core.isEarly
import pl.autobudzet.core.isPayOff

/** Zapisany wpis bez pól do pisania; poprawia się go dopiero po dotknięciu ołówka. [onTank] prowadzi do pojemności baku. */
@Composable
fun PreviewScreen(state: PreviewUiState, onBack: () -> Unit, onShow: (Long) -> Unit, onEdit: (Entry) -> Unit, onDelete: (Long) -> Unit, onTank: () -> Unit) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.gone) { if (state.gone) onBack() }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        val preview = state.preview ?: return@Column
        val entry = preview.entry
        Row(Modifier.fillMaxWidth().padding(start = 3.dp, top = 12.dp, end = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
            Text(
                preview.row.title, Modifier.weight(1f), color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium,
                // Opis jedynej pozycji jest tylko tutaj, więc widać go w całości
                maxLines = if ((entry as? Expense)?.items?.size == 1) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
            )
            IconButton({ deleting = true }) { Icon(AppIcons.Bin, "Usuń", Modifier.size(25.dp), App.colors.accentInk) }
            IconButton({ onEdit(entry) }) { Icon(AppIcons.Pen, "Popraw", Modifier.size(25.dp), App.colors.ink) }
        }
        // Każdy wpis zaczyna się od góry, także po przejściu strzałką
        key(entry.id) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, top = 12.dp, bottom = 20.dp), Arrangement.spacedBy(14.dp),
            ) {
                DayBar(preview, onShow)
                Lead(preview)
                preview.refuel?.let { RefuelFacts(entry as Refuel, it, preview.tankMl, onTank) }
                preview.installment?.let { InstallmentFacts(entry as Expense, it) }
                if (preview.groups.isNotEmpty()) ExpenseFacts(entry as Expense, preview.groups)
            }
        }
    }
    if (deleting) {
        Question("Usunąć ten wpis?", "Zaraz po usunięciu możesz to jeszcze cofnąć.", "Usuń", "Anuluj", onYes = { deleting = false; state.preview?.let { onDelete(it.entry.id) } }) { deleting = false }
    }
}

/** Dzień i godzina, a po bokach strzałki do sąsiednich wpisów. */
@Composable
private fun DayBar(preview: Preview, onShow: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().background(App.colors.card, AppShape), verticalAlignment = Alignment.CenterVertically) {
        Arrow(AppIcons.Back, "Starszy wpis", preview.older, onShow)
        val day = Dates.long(preview.entry.date) + preview.entry.time?.let { ", ${Dates.time(it)}" }.orEmpty()
        Text(day, Modifier.weight(1f), color = App.colors.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Arrow(AppIcons.Forward, "Nowszy wpis", preview.newer, onShow)
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, id: Long?, onShow: (Long) -> Unit) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = App.colors.ink, disabledContentColor = App.colors.bar)
    IconButton({ id?.let(onShow) }, enabled = id != null, colors = colors) { Icon(icon, label, Modifier.size(22.dp)) }
}

/** Kwota, a przy racie pod nią jej kategoria. */
@Composable
private fun Lead(preview: Preview) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 10.dp, bottom = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        CategoryIcon(preview.row.categoryId, preview.row.mainId)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.End) {
            BigNumber("${Numbers.money(preview.entry.amountGr)} zł", size = 50)
            if (preview.installment != null) Text(preview.category, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 19.sp, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RefuelFacts(refuel: Refuel, details: RefuelDetails, tankMl: Long?, onTank: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Cell("Cena za litr", Numbers.price(refuel.priceMilli), "zł", Modifier.weight(1f), size = 34, centered = true)
        Cell("Ilość paliwa", Numbers.litres(refuel.volumeMl), "l", Modifier.weight(1f), size = 34, centered = true)
    }
    Mileage(refuel.odometerKm)
    Tank(refuel, details.tankPercent, tankMl, onTank)
    Station(refuel)
    Column {
        Row(Modifier.fillMaxWidth()) {
            Cell("Odległość", details.km?.let { tight(Numbers.km(it)) }, "km", Modifier.weight(1f))
            Cell("Zużycie paliwa", details.mlPer100Km?.let(Numbers::consumption), "l/100 km", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Cell("Koszt", tight(Numbers.money(refuel.amountGr)), "zł", Modifier.weight(1f))
            Cell("Cena za kilometr", details.grPerKm?.let(Numbers::money), "zł", Modifier.weight(1f))
        }
    }
}

/** Nazwa stacji, a pod nią przypomnienie, dlaczego nie ma odległości ani zużycia. */
@Composable
private fun Station(refuel: Refuel) {
    if (refuel.station == null && !refuel.missedPrevious) return
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 12.dp), Arrangement.spacedBy(5.dp)) {
            refuel.station?.let { Text(it, color = App.colors.secondary, fontSize = 16.sp, lineHeight = 20.sp) }
            if (refuel.missedPrevious) {
                val color = CategoryLook.of(BuiltInCategories.ROADS).ink
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Alert, contentDescription = null, Modifier.size(19.dp), color)
                    Text("Pominięto poprzednie tankowanie", color = color, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        HorizontalDivider(thickness = 3.5.dp, color = App.colors.line)
    }
}

/** Jaką część baku zatankowano; bez pojemności baku zostają same litry i podpowiedź, gdzie ją podać. */
@Composable
private fun Tank(refuel: Refuel, percent: Int?, tankMl: Long?, onTank: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                Text("Zatankowano", color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                val litres = Numbers.litres(refuel.volumeMl)
                if (percent != null && tankMl != null) {
                    BigNumber("$percent%", size = 50)
                    Text("$litres l z ${Numbers.price(tankMl).removeSuffix(",00")} l baku", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 19.sp)
                } else {
                    BigNumber("$litres l", size = 40)
                }
                val color = if (refuel.full) CategoryLook.of(BuiltInCategories.INSURANCE).ink else App.colors.secondary
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    Icon(if (refuel.full) AppIcons.Check else AppIcons.Minus, contentDescription = null, Modifier.size(20.dp), color)
                    Text(if (refuel.full) "Do pełna" else "Nie do pełna", color = color, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Canister(percent?.let { it / 100f } ?: 0f)
        }
        if (percent == null) {
            Text("Podaj pojemność baku, a pokażę, jaką jego część zatankowano.", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)
            PillButton("Uzupełnij dane auta", onTank, Modifier.fillMaxWidth(), primary = false, minHeight = 48.dp)
        }
    }
}

@Composable
private fun ExpenseFacts(expense: Expense, groups: List<ItemGroup>) {
    Column {
        expense.odometerKm?.let { Mileage(it) }
        groups.forEach { group ->
            Text(
                group.title, Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp), color = App.colors.ink, fontSize = 24.sp, lineHeight = 30.sp,
                fontWeight = FontWeight.Medium,
            )
            HorizontalDivider(color = App.colors.line)
            // Przy jednej pozycji jej nazwa i kwota są już na górze
            if (expense.items.size > 1) group.lines.forEach { Fact(it.name, Numbers.money(it.amountGr), note = it.note) } else group.lines.single().note?.let { Fact(it, "") }
        }
    }
}

@Composable
private fun InstallmentFacts(entry: Expense, details: InstallmentDetails) {
    val (credit, interest) = details
    if (credit != null && interest != null) {
        Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp)) {
            Text("Z czego się składa", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            SplitBar(credit, interest)
            SplitRow("Kredyt", credit, creditColor)
            SplitRow("Odsetki", interest, App.colors.accent)
        }
    }
    Column {
        details.leftGr?.let { Fact(if (entry.isEarly) "Po tej wpłacie zostało" else "Po tej racie zostało", Numbers.money(it), "zł") }
        entry.odometerKm?.let { Fact("Przebieg", Numbers.km(it), "km") }
        details.km?.let { Fact(details.kmSince?.let { day -> "Od raty z ${Dates.full(day)}" } ?: "Od poprzedniej raty", Numbers.km(it), "km") }
    }
    if (entry.isPayOff) FieldNote(PAID_OFF_NOTE, warning = null)
}

/** Wiersz z kreską pod spodem. */
@Composable
private fun Fact(label: String, value: String, unit: String = "", note: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(label, color = App.colors.secondary, fontSize = 16.sp, lineHeight = 20.sp)
            if (note != null) Text(note, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
        }
        if (value.isNotEmpty()) Text(listOf(value, unit).filter { it.isNotEmpty() }.joinToString(" "), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    }
    HorizontalDivider(color = App.colors.line)
}

/** Przebieg pod kwotą, większy i bez kreski. */
@Composable
private fun Mileage(km: Int) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(end = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text("Przebieg", Modifier.weight(1f), color = App.colors.secondary, fontSize = 16.sp, lineHeight = 20.sp)
        WithUnit(tight(Numbers.km(km)), "km", 26, FontWeight.Medium)
    }
}

/** Opis, a pod nim liczba; kreska, gdy nie ma z czego jej policzyć. */
@Composable
private fun Cell(label: String, value: String?, unit: String, modifier: Modifier, size: Int = 26, centered: Boolean = false) {
    Column(modifier.padding(horizontal = 14.dp, vertical = 13.dp), Arrangement.spacedBy(5.dp), if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(label, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp, textAlign = if (centered) TextAlign.Center else TextAlign.Start)
        if (value == null) WithUnit("–", "", size) else WithUnit(value, unit, size)
    }
}

/** Liczba z mniejszą jednostką; gdy przy dużej czcionce nie mieści się w wierszu, cała jest mniejsza, bo ucięta wyglądałaby jak inna liczba. */
@Composable
private fun WithUnit(value: String, unit: String, size: Int, weight: FontWeight = FontWeight.Normal) {
    val text = buildAnnotatedString {
        append(value)
        if (unit.isNotEmpty()) withStyle(SpanStyle(color = App.colors.secondary, fontSize = (15f / size).em, letterSpacing = 0.em)) { append(" $unit") }
    }
    Text(
        text, color = App.colors.ink, autoSize = TextAutoSize.StepBased(10.sp, size.sp, 1.sp), lineHeight = 1.1.em, letterSpacing = (-0.02).em, fontWeight = weight,
        maxLines = 1, softWrap = false,
    )
}
