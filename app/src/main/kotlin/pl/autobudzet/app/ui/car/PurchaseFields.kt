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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.FutureDateField
import pl.autobudzet.app.ui.theme.PastDateField
import pl.autobudzet.app.ui.theme.ValueBox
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
    if (known.contract == null) {
        // Raty już trwają, ale z historii nie wynika, na ile je zaplanowano
        val asking = known.loan != null
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldBox(if (asking) "Rata z umowy, zł" else "Pierwsza rata, zł", form.amount, { v -> onChange { it.copy(amount = v) } }, Modifier.weight(1f), KeyboardType.Decimal)
            FieldBox(if (asking) "Liczba rat z umowy" else "Liczba rat", form.count, { v -> onChange { it.copy(count = v) } }, Modifier.weight(1f), KeyboardType.Number, last = true)
        }
    }
    if (known.loan == null) {
        FutureDateField("Data pierwszej raty", form.first?.let(LocalDate::parse), today, { date -> onChange { it.copy(first = date?.toString()) } }, Modifier.fillMaxWidth())
    }
    CreditCard(form, math, onChange)
    if (known.loan == null) Note("Bank zmieni ratę? Poprawisz ją w miesiącu, w którym się zmieni.") else Note("Kwoty rat z historii zostają. Zmienisz je w samej racie albo przez „Zmień raty”.")
    val left = math.rows.count { !it.known }
    if (left > 0) Note("Od zakupu ${plural(left, "minęła już", "minęły już", "minęło już").substringAfter(' ')} ${plural(left, "rata. Pokażę ją", "raty. Pokażę je", "rat. Pokażę je")} na następnym ekranie do sprawdzenia.")
}

/** Kwota kredytu: zwykle cena minus wkład, ale bank czasem dolicza prowizję. */
@Composable
private fun CreditCard(form: PurchaseForm, math: PurchaseMath, onChange: ((PurchaseForm) -> PurchaseForm) -> Unit) {
    var fixing by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(start = CARD_PADDING, top = CARD_PADDING, end = 4.dp, bottom = CARD_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text("Kredyt", color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            BigNumber(math.creditGr?.let { "${Numbers.money(it)} zł" } ?: "–", size = 30)
            Text(if (form.credit.isBlank() || form.credit == math.priceMinusOwn) "Cena minus wkład własny" else "Kwota podana przez Ciebie", color = App.colors.secondary, fontSize = 14.sp)
        }
        if (!fixing) TextButton({ fixing = true }) { Text("Popraw", color = App.colors.accentInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
    if (fixing) {
        FieldBox("Kwota kredytu, zł", form.credit, { v -> onChange { it.copy(credit = v) } }, keyboard = KeyboardType.Decimal, computed = math.computedCredit, last = true)
        Note("Na przykład razem z prowizją, jeśli bank doliczył ją do kredytu.")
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
