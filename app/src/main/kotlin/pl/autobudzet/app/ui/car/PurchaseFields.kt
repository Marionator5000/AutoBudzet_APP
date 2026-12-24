package pl.autobudzet.app.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.PastDateField
import pl.autobudzet.app.ui.theme.ValueBox
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Numbers

/** Pola zakupu, wspólne dla nowego i obecnego auta. [kinds] to możliwe formy zakupu. */
@Composable
fun PurchaseFields(
    form: PurchaseForm, known: KnownPurchase, notes: List<String>, kinds: List<PurchaseKind>, today: LocalDate, onChange: ((PurchaseForm) -> PurchaseForm) -> Unit,
) {
    val math = PurchaseMath(form, known)
    if (kinds.size > 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { kind ->
                val picked = form.kind == kind
                Chip(kind.label, picked, Modifier.semantics { selected = picked }) { onChange { it.copy(kind = kind) } }
            }
        }
    }
    if (form.kind == PurchaseKind.SKIP) {
        Note("Cenę, wkład własny i raty można dopisać później: „Więcej” → „Zakup auta i raty”.")
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldBox("Cena auta, zł", form.price, { v -> onChange { it.copy(price = v) } }, Modifier.weight(1f), KeyboardType.Decimal)
        PastDateField("Data zakupu", form.date?.let(LocalDate::parse), today, { date -> onChange { it.copy(date = date?.toString()) } }, Modifier.weight(1f))
    }
    if (form.kind == PurchaseKind.CASH) {
        Note(if (known.paidGr > 0) "W historii są już wpłaty za auto, razem ${Numbers.money(known.paidGr)} zł, więc ceny nie dodam drugi raz." else "Dodam ją do historii w dniu zakupu.")
        return
    }
    if (known.ownGr != null) {
        ValueBox("Wkład własny, zł", Numbers.money(known.ownGr), Modifier.fillMaxWidth())
        Note("To wpłaty, które są już w historii, więc nie dodam ich drugi raz." + math.computedPercent?.let { " To $it% ceny." }.orEmpty())
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox(
                "Wkład własny, zł", form.own, { v -> onChange { it.copy(own = v, percent = "") } }, Modifier.weight(1f), KeyboardType.Decimal,
                placeholder = "0,00", computed = math.computedOwn,
            )
            FieldBox(
                "Wkład, %", form.percent, { v -> onChange { it.copy(percent = v, own = "") } }, Modifier.weight(1f), KeyboardType.Decimal,
                placeholder = "0", computed = math.computedPercent,
            )
        }
    }
    val asking = known.contract == null
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldBox("Kwota kredytu, zł", form.credit, { v -> onChange { it.copy(credit = v) } }, Modifier.weight(1f), KeyboardType.Decimal, computed = math.computedCredit, last = !asking)
        // Raty już trwają, ale z historii nie wynika, na ile je zaplanowano
        if (asking) FieldBox(if (known.loan != null) "Liczba rat z umowy" else "Liczba równych rat", form.count, { v -> onChange { it.copy(count = v) } }, Modifier.weight(1f), KeyboardType.Number)
    }
    if (asking) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox(
                if (math.computedInterest != null) "Odsetki, zł (policzone)" else "Odsetki razem, zł", form.interest, { v -> onChange { it.copy(interest = v, amount = "") } }, Modifier.weight(1f), KeyboardType.Decimal,
                placeholder = "z umowy", computed = math.computedInterest,
            )
            FieldBox(
                if (math.computedAmount != null) "Rata, zł (policzona)" else if (known.loan != null) "Rata z umowy, zł" else "Rata, zł", form.amount, { v -> onChange { it.copy(amount = v, interest = "") } }, Modifier.weight(1f), KeyboardType.Decimal,
                placeholder = "z umowy", computed = math.computedAmount, last = true,
            )
        }
        Note("Wpisz odsetki albo ratę, zależnie od tego, co masz w umowie. Drugie policzy się samo.")
    }
    if (known.loan == null) {
        FutureDateField("Pierwsza rata", form.first?.let(LocalDate::parse), today, { date -> onChange { it.copy(first = date?.toString()) } }, Modifier.fillMaxWidth())
    }
    known.contract?.let { (amount, count) -> Note("Raty z historii: $count po ${Numbers.money(amount)} zł. Ich zmianę wpiszesz przez „Zmień raty”.") }
    math.figures()?.let { figures ->
        Column(Modifier.fillMaxWidth().background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Figure(figures.creditGr, "zł kredytu", Modifier.weight(1f))
                Figure(figures.interestGr, "zł odsetek", Modifier.weight(1f))
            }
            SplitBar(figures.creditGr, figures.interestGr)
            Text(figures.text, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 20.sp)
        }
        notes.forEach { Note(it) }
    }
}

@Composable
private fun Figure(gr: Long, label: String, modifier: Modifier) {
    Column(modifier) {
        BigNumber(Numbers.money(gr), size = 26)
        Text(label, color = App.colors.secondary, fontSize = 14.sp)
    }
}

/** Jaka część to kredyt, a jaka odsetki. */
@Composable
fun SplitBar(creditGr: Long, interestGr: Long) {
    val all = creditGr + interestGr
    Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(if (all > 0 && interestGr > 0) App.colors.accent else creditColor)) {
        if (all > 0) Box(Modifier.fillMaxWidth((creditGr.toDouble() / all).toFloat()).fillMaxHeight().background(creditColor))
    }
}

val creditColor get() = CategoryLook.of(BuiltInCategories.PURCHASE).ink

@Composable
internal fun Note(text: String) = Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)
