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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.MARGIN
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

/** [onBank] otwiera to, ile zostało według banku, [onDetails] cenę, wkład i kredyt, a [onLoan] same raty. [onEarly] dostaje, czy to spłata całości. [onOpen] dostaje numer wpisu. */
@Composable
fun PurchaseScreen(
    state: PurchaseUiState?, onBack: () -> Unit, onDetails: () -> Unit, onLoan: () -> Unit, onFinish: () -> Unit, onEarly: (payOff: Boolean) -> Unit, onSchedule: () -> Unit, onBank: () -> Unit,
    onAdd: () -> Unit, onOpen: (Long) -> Unit,
) {
    var finishing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Zakup auta i raty", onBack)
        if (state == null) return@Column
        val (purchase, loan, bought, repaid) = state
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN, vertical = 8.dp)) {
            SectionTitle("Zapłacono do tej pory")
            BigNumber("${Numbers.money(purchase.paidGr)} zł", size = 50)
            if (loan != null) {
                NotificationsOff(Modifier.padding(top = 12.dp))
                // Bez kwoty kredytu nie wiadomo, ile zostało, więc najpierw trzeba ją podać
                LoanCard(state, loan, repaid, onLoan, { finishing = true }, if (repaid == null) { _ -> onDetails() } else onEarly, onSchedule, onBank)
                if (repaid == null) {
                    Hint("Podaj cenę auta i kwotę kredytu, a aplikacja podzieli raty na kredyt i odsetki. Wtedy zapiszesz też nadpłatę.")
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
        Question("Zakończyć raty?", "Następne raty nie będą już dodawane. Te, które są w historii, zostaną.", "Zakończ raty", "Wróć", onYes = { finishing = false; onFinish() }) { finishing = false }
    }
}

/** „29,4% ceny” przy wpłacie własnej. */
private fun ownShare(payment: Payment, bought: Bought?): String? = bought
    ?.takeIf { it.priceGr > 0 && payment.entry.items.any { item -> item.categoryId == BuiltInCategories.OWN_PAYMENT } }?.let { "${PurchaseMath.tenths(payment.amountGr * 1000, it.priceGr)}% ceny" }

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(vertical = 12.dp), color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp)

@Composable
private fun LoanCard(state: PurchaseUiState, loan: Loan, repaid: Repaid?, onChange: () -> Unit, onFinish: () -> Unit, onEarly: (Boolean) -> Unit, onSchedule: () -> Unit, onBank: () -> Unit) {
    val stopped = state.stopped
    // Po nadpłacie kredyt może się skończyć przed ostatnią zaplanowaną ratą
    val next = loan.nextDate.takeIf { repaid?.leftGr != 0L && !stopped }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(8.dp)) {
        val paidOff = loan.nextDate == null || repaid?.leftGr == 0L
        Text(if (stopped && !paidOff) "Raty zatrzymane" else if (next == null) "Raty spłacone" else "Rata co miesiąc", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        BigNumber("${Numbers.money(loan.amountGr)} zł", size = 40)
        val whenText = when {
            stopped && !paidOff -> "To dawne auto, więc nowe raty nie dochodzą"
            next == null && repaid?.leftGr == 0L -> "Kredyt spłacony w całości, raty już nie dochodzą"
            next == null -> "Ostatnia ${Dates.full(loan.lastDate)}"
            repaid != null -> "${state.progress}, następna ${Dates.full(next)}"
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
            Box(Modifier.padding(vertical = 2.dp)) { SplitBar(repaid.creditGr, repaid.interestGr) }
            SplitRow("Spłacony kredyt", repaid.creditGr, creditColor)
            SplitRow("Zapłacone odsetki", repaid.interestGr, App.colors.accent)
            if (repaid.leftGr > 0) LeftRow(repaid.leftGr, state.confirmed, onBank.takeIf { !stopped && loan.added > 0 })
        }
        state.forecast?.unpaidGr?.takeIf { next != null && it > loan.amountGr / 10 }?.let {
            Text("Przy tej racie na koniec zostanie jeszcze ${Numbers.money(it)} zł. Popraw kwotę w „Zmień raty”.", color = App.colors.accentInk, fontSize = 15.sp, lineHeight = 20.sp)
        }
        // Za dawne auto nikt już nie płaci rat, ale kredyt mógł zostać spłacony przy sprzedaży
        if (if (repaid == null) !paidOff else repaid.leftGr > 0) {
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                if (!stopped) PillButton("Nadpłać", { onEarly(false) }, Modifier.weight(1f), minHeight = 48.dp)
                PillButton("Spłać całość", { onEarly(true) }, Modifier.weight(1.2f), primary = false, minHeight = 48.dp)
            }
        }
        if (repaid != null) {
            HorizontalDivider(Modifier.padding(top = 8.dp), color = App.colors.line)
            Row(Modifier.fillMaxWidth().clickable(onClick = onSchedule).heightIn(min = 60.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text("Harmonogram rat", color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text("Kredyt i odsetki w każdej racie", color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                }
                Icon(AppIcons.Forward, contentDescription = null, Modifier.size(22.dp), tint = App.colors.secondary)
            }
        }
        Row(Modifier.padding(top = if (repaid == null) 8.dp else 0.dp), Arrangement.spacedBy(10.dp)) {
            PillButton("Zmień raty", onChange, Modifier.weight(1.2f), primary = false, minHeight = 48.dp)
            PillButton("Zakończ", onFinish, Modifier.weight(1f), primary = false, minHeight = 48.dp)
        }
    }
}

/** Ile zostało do spłaty; z [onBank] można to poprawić według banku. [confirmed] znaczy, że tę kwotę już podał bank. */
@Composable
private fun LeftRow(leftGr: Long, confirmed: Boolean, onBank: (() -> Unit)?) {
    Column(Modifier.padding(top = 2.dp)) {
        HorizontalDivider(color = App.colors.line)
        Row(
            Modifier.fillMaxWidth().then(if (onBank != null) Modifier.clickable(onClickLabel = "Popraw według banku", onClick = onBank) else Modifier).heightIn(min = 56.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(if (confirmed) "Zostało według banku" else "Do spłaty zostało", color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                Text("${Numbers.money(leftGr)} zł", color = App.colors.ink, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.02).em, fontWeight = FontWeight.Medium)
            }
            if (onBank != null) {
                Icon(AppIcons.Pen, contentDescription = null, Modifier.size(20.dp), App.colors.ink)
                Text(if (confirmed) "Popraw" else "Według banku", color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        HorizontalDivider(color = App.colors.line)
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
