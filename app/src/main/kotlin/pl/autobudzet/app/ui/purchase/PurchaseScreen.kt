package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.car.PurchaseMath
import pl.autobudzet.app.ui.car.SplitBar
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.reminders.NotificationsOff
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Payment
import pl.autobudzet.core.Repaid
import pl.autobudzet.core.plural

/** [onDetails] otwiera cenę, wkład i kredyt, a [onLoan] same raty. [onOpen] dostaje numer wpisu. */
@Composable
fun PurchaseScreen(state: PurchaseUiState?, onBack: () -> Unit, onDetails: () -> Unit, onLoan: () -> Unit, onFinish: () -> Unit, onAdd: () -> Unit, onOpen: (Long) -> Unit) {
    var finishing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Zakup auta i raty", onBack)
        if (state == null) return@Column
        val (purchase, loan, bought, repaid) = state
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Zapłacono do tej pory")
            BigNumber("${Numbers.money(purchase.paidGr)} zł", size = 50)
            if (loan != null) {
                NotificationsOff(Modifier.padding(top = 12.dp))
                LoanCard(loan, repaid, state.stopped, onLoan) { finishing = true }
                if (repaid == null) {
                    Hint("Podaj cenę auta i kwotę kredytu, a aplikacja podzieli raty na kredyt i odsetki.")
                    PillButton("Uzupełnij zakup", onDetails, Modifier.fillMaxWidth(), minHeight = 52.dp)
                }
            } else {
                if (bought == null) {
                    Hint("Zapisz, za ile i jak kupiono auto. Raty dodadzą się potem same co miesiąc, a aplikacja zapyta wtedy o przebieg.")
                    PillButton("Uzupełnij zakup", onDetails, Modifier.fillMaxWidth())
                } else {
                    Hint("Cena auta: ${Numbers.money(bought.priceGr)} zł, kupione ${Dates.full(bought.date)}.")
                }
                PillButton("Dodaj same raty", onLoan, Modifier.fillMaxWidth().padding(top = 10.dp), primary = false, minHeight = 48.dp)
            }
            Column(Modifier.padding(top = 12.dp, bottom = 14.dp)) {
                if (loan == null && purchase.installments > 0) {
                    PaymentRow("Raty", "${plural(purchase.installments, "wpis", "wpisy", "wpisów")} w historii", purchase.installmentsGr, onClick = null)
                }
                purchase.payments.forEach { payment -> PaymentRow(payment.title, listOfNotNull(Dates.full(payment.entry.date), ownShare(payment, bought)).joinToString(", "), payment.amountGr) { onOpen(payment.entry.id) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Dodaj wpłatę", onAdd, primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
                if (bought != null) PillButton("Cena i kredyt", onDetails, primary = false, minHeight = 48.dp)
            }
        }
    }
    if (finishing) {
        Question("Zakończyć raty?", "Następne raty nie będą już dodawane. Te, które są w historii, zostaną.", "Zakończ", "Wróć", onYes = { finishing = false; onFinish() }) { finishing = false }
    }
}

/** „29,4% ceny” przy wpłacie własnej. */
private fun ownShare(payment: Payment, bought: Bought?): String? = bought
    ?.takeIf { it.priceGr > 0 && payment.entry.items.any { item -> item.categoryId == BuiltInCategories.OWN_PAYMENT } }?.let { "${PurchaseMath.tenths(payment.amountGr * 1000, it.priceGr)}% ceny" }

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(vertical = 12.dp), color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp)

@Composable
private fun LoanCard(loan: Loan, repaid: Repaid?, stopped: Boolean, onChange: () -> Unit, onFinish: () -> Unit) {
    // Po nadpłacie kredyt może się skończyć przed ostatnią zaplanowaną ratą
    val next = loan.nextDate.takeIf { repaid?.leftGr != 0L && !stopped }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp).background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(6.dp)) {
        val paidOff = loan.nextDate == null || repaid?.leftGr == 0L
        Text(if (stopped && !paidOff) "Raty zatrzymane" else if (next == null) "Raty spłacone" else "Rata co miesiąc", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        BigNumber("${Numbers.money(loan.amountGr)} zł", size = 40)
        val whenText = when {
            stopped && !paidOff -> "To dawne auto, więc nowe raty nie dochodzą"
            next == null && repaid?.leftGr == 0L -> "Kredyt spłacony w całości, raty już nie dochodzą"
            next == null -> "Ostatnia ${Dates.full(loan.lastDate)}"
            repaid != null -> "${loan.added} z ${loan.count} zapłaconych, następna ${Dates.full(next)}"
            else -> "${loan.day}. dnia miesiąca, następna ${Dates.full(next)}"
        }
        Text(whenText, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        if (repaid == null) {
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(App.colors.bar)) {
                Box(Modifier.fillMaxWidth(loan.added.toFloat() / loan.count).fillMaxHeight().background(App.colors.accent, CircleShape))
            }
            val left = if (next == null) "" else ", zostało ${Numbers.money(loan.leftGr)} zł"
            Text("${loan.added} z ${plural(loan.count, "raty", "rat", "rat")}$left", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        } else {
            Box(Modifier.padding(vertical = 6.dp)) { SplitBar(repaid.creditGr, repaid.interestGr) }
            SplitRow("Spłacony kredyt", repaid.creditGr, creditColor)
            SplitRow("Zapłacone odsetki", repaid.interestGr, App.colors.accent)
            if (repaid.leftGr > 0) Text("Do spłaty zostało ${Numbers.money(repaid.leftGr)} zł kredytu", Modifier.padding(top = 4.dp), color = App.colors.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            PillButton("Zmień", onChange, Modifier.weight(1f), primary = false, minHeight = 48.dp)
            PillButton("Zakończ raty", onFinish, Modifier.weight(1.2f), primary = false, minHeight = 48.dp)
        }
    }
}

/** Kolorowa kropka, nazwa i kwota. */
@Composable
fun SplitRow(label: String, gr: Long, color: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(label, Modifier.weight(1f), color = App.colors.ink, fontSize = 16.sp)
        Text("${Numbers.money(gr)} zł", color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PaymentRow(title: String, text: String, amountGr: Long, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 72.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        CategoryIcon(BuiltInCategories.PURCHASE, null)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(title, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(text, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
        }
        Text(Numbers.money(amountGr), color = App.colors.ink, fontSize = 24.sp, letterSpacing = (-0.02).em)
    }
    HorizontalDivider(color = App.colors.line)
}
