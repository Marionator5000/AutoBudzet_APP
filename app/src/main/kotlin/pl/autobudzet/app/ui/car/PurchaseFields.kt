package pl.autobudzet.app.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.AmountLine
import pl.autobudzet.app.ui.entry.AmountRow
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.Fact
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.PastDateField
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.plural

/** Pola zakupu, wspólne dla nowego i obecnego auta. [kinds] to możliwe formy zakupu. */
@Composable
fun PurchaseFields(
    form: PurchaseForm, known: KnownPurchase, kinds: List<PurchaseKind>, today: LocalDate, onChange: ((PurchaseForm) -> PurchaseForm) -> Unit,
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
    AmountRow({ CategoryIcon(BuiltInCategories.PURCHASE, null) }, "Cena auta") {
        AmountLine(form.price, { v -> onChange { it.copy(price = v) } }, it, remember { FocusRequester() }, error = form.price.isNotBlank() && Numbers.parse(form.price, 2) == null, label = "Cena auta, zł")
    }
    PastDateField("Data zakupu", form.date?.let(LocalDate::parse), today, { date -> onChange { it.copy(date = date?.toString()) } })
    if (form.kind == PurchaseKind.CASH) {
        Note(if (known.paidGr > 0) "W historii są już wpłaty za auto, razem ${Numbers.money(known.paidGr)} zł, więc ceny nie dodam drugi raz." else "Dodam ją do historii w dniu zakupu.")
        return
    }
    if (known.ownGr != null) {
        Fact("Wkład własny", Numbers.money(known.ownGr), "zł")
        Note("To wpłaty, które są już w historii, więc nie dodam ich drugi raz." + math.computedPercent?.let { " To $it% ceny." }.orEmpty())
    } else {
        FieldRow("Wkład własny, zł", form.own, { v -> onChange { it.copy(own = v, percent = "") } }, KeyboardType.Decimal, placeholder = "0,00", computed = math.computedOwn)
        FieldRow("Wkład w procentach, %", form.percent, { v -> onChange { it.copy(percent = v, own = "") } }, KeyboardType.Decimal, placeholder = "0", computed = math.computedPercent)
    }
    CreditCard(form, math, lastField = known.contract != null, onChange)
    if (known.contract == null || known.loan == null) SectionTitle("Raty")
    if (known.contract == null) {
        // Raty już trwają, ale z historii nie wynika, na ile je zaplanowano
        val asking = known.loan != null
        FieldRow(if (asking) "Rata z umowy, zł" else "Pierwsza rata, zł", form.amount, { v -> onChange { it.copy(amount = v) } }, KeyboardType.Decimal)
        FieldRow(if (asking) "Liczba rat z umowy" else "Liczba rat", form.count, { v -> onChange { it.copy(count = v) } }, KeyboardType.Number, last = true)
    }
    if (known.loan == null) FutureDateField("Data pierwszej raty", form.first?.let(LocalDate::parse), today, { date -> onChange { it.copy(first = date?.toString()) } })
    if (known.loan == null) Note("Bank zmieni ratę? Poprawisz ją w miesiącu, w którym się zmieni.") else Note("Kwoty rat z historii zostają. Zmienisz je w samej racie albo przez „Zmień raty”.")
    val left = math.rows.count { !it.known }
    if (left > 0) Note("Od zakupu ${plural(left, "minęła już", "minęły już", "minęło już").substringAfter(' ')} ${plural(left, "rata. Pokażę ją", "raty. Pokażę je", "rat. Pokażę je")} na następnym ekranie do sprawdzenia.")
}

/** Kwota kredytu: zwykle cena minus wkład, ale bank czasem dolicza prowizję. */
@Composable
private fun CreditCard(form: PurchaseForm, math: PurchaseMath, lastField: Boolean, onChange: ((PurchaseForm) -> PurchaseForm) -> Unit) {
    var fixing by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(start = CARD_PADDING, top = CARD_PADDING, end = 4.dp, bottom = CARD_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text("Kredyt", color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            BigNumber(math.creditGr?.let { "${Numbers.money(it)} zł" } ?: "–", size = 36)
            Text(if (form.credit.isBlank() || form.credit == math.priceMinusOwn) "Cena minus wkład własny" else "Kwota podana przez Ciebie", color = App.colors.secondary, fontSize = 15.sp)
        }
        if (!fixing) IconButton({ fixing = true }) { Icon(AppIcons.Pen, "Popraw kwotę kredytu", Modifier.size(24.dp), App.colors.ink) }
    }
    if (fixing) {
        FieldRow("Kwota kredytu, zł", form.credit, { v -> onChange { it.copy(credit = v) } }, KeyboardType.Decimal, computed = math.computedCredit, last = lastField)
        Note("Na przykład razem z prowizją, jeśli bank doliczył ją do kredytu.")
    }
}

/** Jaka część to kredyt, a jaka odsetki. */
@Composable
private fun SplitBar(creditGr: Long, interestGr: Long) {
    val shape = RoundedCornerShape(4.dp)
    Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.spacedBy(2.dp)) {
        if (creditGr > 0) Box(Modifier.weight(creditGr.toFloat()).fillMaxHeight().background(creditColor, shape))
        if (interestGr > 0) Box(Modifier.weight(interestGr.toFloat()).fillMaxHeight().background(App.colors.interest, shape))
        if (creditGr <= 0 && interestGr <= 0) Box(Modifier.weight(1f).fillMaxHeight().background(App.colors.bar, shape))
    }
}

/**
 * Pasek, a pod nim kredyt i odsetki. [field] to pole zamiast kwoty odsetek, gdy można je poprawić. Bez [creditGr] zostają same odsetki,
 * a pole jest dalej tym samym polem, więc nie gubi klawiatury w połowie pisania.
 */
@Composable
fun Split(creditGr: Long?, interestGr: Long, credit: String = "Kredyt", interest: String = "Odsetki", field: (@Composable (Modifier) -> Unit)? = null) {
    if (creditGr != null) {
        SplitBar(creditGr, interestGr)
        SplitRow(credit, creditGr, creditColor)
    }
    if (field == null) SplitRow(interest, interestGr, App.colors.interest) else SplitRow(interest, App.colors.interest, field)
}

/** Kolorowa kropka, nazwa i kwota. */
@Composable
private fun SplitRow(label: String, gr: Long, color: Color) = Dotted(color) {
    Text(label, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp)
    Text("${Numbers.money(gr)} zł", color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, softWrap = false)
}

/** Kolorowa kropka, nazwa i pole. */
@Composable
private fun SplitRow(label: String, color: Color, field: @Composable (Modifier) -> Unit) = Dotted(color) {
    Text(label, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp)
    field(Modifier.weight(1f))
}

@Composable
private fun Dotted(color: Color, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        content()
    }
}

val creditColor get() = CategoryLook.of(BuiltInCategories.PURCHASE).ink
