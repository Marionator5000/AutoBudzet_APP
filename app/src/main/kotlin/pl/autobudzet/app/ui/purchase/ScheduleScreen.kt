package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.car.SplitBar
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.more.ScreenTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.ScheduleRow
import pl.autobudzet.core.plural

/** Każda rata z kredytem i odsetkami. Otwiera się na ostatnich zapłaconych, tuż nad następną. */
@Composable
fun ScheduleScreen(state: PurchaseUiState?, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Harmonogram rat", onBack)
        if (state == null || state.repaid == null) return@Column
        // Raty dawnego auta, którego nikt nie spłaca, już nie przyjdą
        val rows = if (state.stopped) state.schedule.filter { it.paid } else state.schedule
        val next = rows.indexOfFirst { !it.paid }
        Summary(state, rows)
        LazyColumn(
            Modifier.weight(1f), rememberLazyListState((if (next < 0) rows.size else next).minus(2).coerceAtLeast(0)), contentPadding = PaddingValues(horizontal = MARGIN, vertical = 4.dp),
        ) {
            items(rows) { row -> Installment(row, isNext = !row.paid && row === rows[next]) }
        }
    }
}

@Composable
private fun Summary(state: PurchaseUiState, rows: List<ScheduleRow>) {
    val repaid = state.repaid!!
    val future = rows.filter { !it.paid }
    Column(Modifier.padding(horizontal = MARGIN, vertical = 8.dp).fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            val left = future.size
            val title = when {
                left > 0 -> plural(left, "rata", "raty", "rat").let { if (left % 10 in 2..4 && left % 100 !in 12..14) "Zostały $it" else if (left == 1) "Została $it" else "Zostało $it" }
                repaid.leftGr == 0L -> "Kredyt spłacony"
                state.stopped -> "Raty zatrzymane"
                else -> "Raty spłacone"
            }
            Text(title, Modifier.weight(1f), color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            future.lastOrNull()?.let { Text("do ${Dates.full(it.date)}", color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
        val (credit, interest) = if (future.isEmpty()) repaid.creditGr to repaid.interestGr else repaid.leftGr to future.sumOf { it.interestGr }
        SplitBar(credit, interest)
        SplitRow(if (future.isEmpty()) "Spłacony kredyt" else "Kredyt do spłaty", credit, creditColor)
        SplitRow(if (future.isEmpty()) "Zapłacone odsetki" else "Odsetki do zapłaty", interest, App.colors.accent)
    }
}

@Composable
private fun Installment(row: ScheduleRow, isNext: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.width(24.dp), Alignment.Center) {
            if (row.paid) Icon(AppIcons.Check, contentDescription = "Zapłacona", Modifier.size(22.dp), tint = App.colors.accent)
            else Box(Modifier.size(10.dp).background(if (isNext) App.colors.accent else App.colors.line, CircleShape))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("${row.title}, ${Dates.full(row.date)}", Modifier.weight(1f), color = App.colors.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Medium)
                Text("${if (row.paid) "zostało" else "zostanie"} ${Numbers.money(row.leftGr)}", color = App.colors.secondary, fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("kredyt ${Numbers.money(row.creditGr)}", color = creditColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("odsetki ${Numbers.money(row.interestGr)}", color = App.colors.accentInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    HorizontalDivider(color = App.colors.line)
}
