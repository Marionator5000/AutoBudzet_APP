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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.reminders.NotificationsOff
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.plural

/** [onOpen] dostaje numer wpisu. */
@Composable
fun PurchaseScreen(state: PurchaseUiState?, onBack: () -> Unit, onLoan: () -> Unit, onFinish: () -> Unit, onAdd: () -> Unit, onOpen: (Long) -> Unit) {
    var finishing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Zakup auta i raty", onBack)
        if (state == null) return@Column
        val (purchase, loan) = state
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionTitle("Zapłacono do tej pory")
            BigNumber("${Numbers.money(purchase.paidGr)} zł", size = 50)
            if (loan != null) {
                NotificationsOff(Modifier.padding(top = 12.dp))
                LoanCard(loan, onLoan) { finishing = true }
            } else {
                Text(
                    "Podaj ratę raz, a aplikacja będzie ją dodawać co miesiąc i zapyta wtedy o przebieg.",
                    Modifier.padding(top = 12.dp, bottom = 12.dp), color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp,
                )
                PillButton("Dodaj raty", onLoan, Modifier.fillMaxWidth())
            }
            Column(Modifier.padding(top = 12.dp, bottom = 14.dp)) {
                if (loan == null && purchase.installments > 0) {
                    PaymentRow("Raty", "${plural(purchase.installments, "wpis", "wpisy", "wpisów")} w historii", purchase.installmentsGr, onClick = null)
                }
                purchase.payments.forEach { payment -> PaymentRow(payment.title, Dates.full(payment.entry.date), payment.amountGr) { onOpen(payment.entry.id) } }
            }
            PillButton("Dodaj wpłatę", onAdd, primary = false, minHeight = 48.dp, icon = AppIcons.Plus)
        }
    }
    if (finishing) {
        Question("Zakończyć raty?", "Następne raty nie będą już dodawane. Te, które są w historii, zostaną.", "Zakończ", "Wróć", onYes = { finishing = false; onFinish() }) { finishing = false }
    }
}

@Composable
private fun LoanCard(loan: Loan, onChange: () -> Unit, onFinish: () -> Unit) {
    val next = loan.nextDate
    Column(Modifier.fillMaxWidth().padding(top = 16.dp).background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(6.dp)) {
        Text(if (next == null) "Raty spłacone" else "Rata co miesiąc", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        BigNumber("${Numbers.money(loan.amountGr)} zł", size = 40)
        val whenText = if (next == null) "Ostatnia ${Dates.full(loan.lastDate)}" else "${loan.day}. dnia miesiąca, następna ${Dates.full(next)}"
        Text(whenText, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(App.colors.bar)) {
            Box(Modifier.fillMaxWidth(loan.added.toFloat() / loan.count).fillMaxHeight().background(App.colors.accent, CircleShape))
        }
        val left = if (next == null) "" else ", zostało ${Numbers.money(loan.leftGr)} zł"
        Text("${loan.added} z ${plural(loan.count, "raty", "rat", "rat")}$left", color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            PillButton("Zmień", onChange, Modifier.weight(1f), primary = false, minHeight = 48.dp)
            PillButton("Zakończ raty", onFinish, Modifier.weight(1.2f), primary = false, minHeight = 48.dp)
        }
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
