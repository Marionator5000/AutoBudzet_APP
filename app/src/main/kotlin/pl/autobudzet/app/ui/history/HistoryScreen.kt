package pl.autobudzet.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pl.autobudzet.app.ui.QuickAdd
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.more.Banner
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.HistoryMonth
import pl.autobudzet.core.HistoryRow
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.plural

/** [banner] to miejsce na pasek nowej wersji i ostrzeżenia. */
@Composable
fun HistoryScreen(
    state: HistoryState?,
    onAdd: (QuickAdd) -> Unit,
    onOpen: (Entry) -> Unit,
    onTab: (AppTab) -> Unit = {},
    onReview: () -> Unit = {},
    deleted: Entry? = null,
    onUndo: () -> Unit = {},
    onUndoExpired: (Entry) -> Unit = {},
    banner: @Composable () -> Unit = {},
) {
    TabScaffold(AppTab.HISTORY, onTab, onAdd, above = { if (deleted != null) UndoBar(deleted, onUndo, onUndoExpired) }) {
        if (state != null) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                item { Box(Modifier.padding(top = 12.dp)) { banner() } }
                if (state.toReview > 0) {
                    item {
                        val count = plural(state.toReview, "wpisu", "wpisów", "wpisów")
                        Banner("Nowe kategorie", "Mam propozycje dokładniejszych kategorii dla $count.", Modifier.padding(bottom = 12.dp)) {
                            PillButton("Sprawdź propozycje", onReview, Modifier.fillMaxWidth(), minHeight = 52.dp)
                        }
                    }
                }
                if (state.notice != BackupNotice.NONE) item { NoticeBanner(state.notice) { onTab(AppTab.MORE) } }
                item {
                    Column(Modifier.padding(top = 8.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
                        Text(Dates.month(state.current.month), color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        BigNumber("${Numbers.money(state.current.totalGr)} zł")
                    }
                }
                if (state.isEmpty) item { EmptyHistory() }
                rows(state.current, onOpen)
                state.earlier.forEach { month ->
                    item { MonthHeader(month) }
                    rows(month, onOpen)
                }
            }
        }
    }
}

private fun LazyListScope.rows(month: HistoryMonth, onOpen: (Entry) -> Unit) =
    items(month.rows, key = { it.entry.id }) { EntryRow(it) { onOpen(it.entry) } }

@Composable
private fun MonthHeader(month: HistoryMonth) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), Arrangement.SpaceBetween) {
        Text(Dates.month(month.month), color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text("${Numbers.money(month.totalGr)} zł", color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EntryRow(row: HistoryRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).background(App.colors.surface, CircleShape), Alignment.Center) {
            Icon(AppIcons.of(row.categoryId, row.mainId), contentDescription = null, Modifier.size(25.dp), App.colors.accentInk)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(row.title, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(details(row), color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
        }
        Text(Numbers.money(row.entry.amountGr), color = App.colors.ink, fontSize = 24.sp, letterSpacing = (-0.02).em)
    }
}

/** „21.12, 6,9 l/100 km”, a gdy spalania nie ma, przebieg. */
private fun details(row: HistoryRow): String {
    val consumption = row.mlPer100Km?.let { "${Numbers.consumption(it)} l/100 km" }
    val partial = "nie do pełna".takeIf { (row.entry as? Refuel)?.full == false }
    val odometer = row.entry.odometerKm?.let { "${Numbers.km(it)} km" }
    return listOfNotNull(Dates.short(row.entry.date), consumption ?: partial ?: odometer).joinToString(", ")
}

@Composable
private fun NoticeBanner(notice: BackupNotice, onOpen: () -> Unit) {
    val (title, text) = if (notice == BackupNotice.NEVER) {
        "Wpisy nie mają jeszcze kopii" to "Po zgubieniu telefonu nie dałoby się ich odzyskać."
    } else {
        "Kopia czeka od kilku dni" to "Ostatnie zmiany są tylko w telefonie."
    }
    Banner(title, text, Modifier.padding(bottom = 12.dp)) {
        PillButton("Przejdź do kopii", onOpen, Modifier.fillMaxWidth(), primary = false, minHeight = 52.dp)
    }
}

/** Znika sam po kilku sekundach. */
@Composable
private fun UndoBar(deleted: Entry, onUndo: () -> Unit, onExpired: (Entry) -> Unit) {
    LaunchedEffect(deleted) {
        delay(8_000)
        onExpired(deleted)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).background(App.colors.ink, RoundedCornerShape(16.dp)).padding(start = 18.dp, end = 6.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text("Wpis usunięty", color = App.colors.background, fontSize = 16.sp)
        TextButton(onUndo) { Text("Cofnij", color = App.colors.background, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun EmptyHistory() {
    Text(
        "Nie ma jeszcze wpisów. Dodaj pierwsze tankowanie, a spalanie pojawi się po drugim tankowaniu do pełna.",
        Modifier.padding(top = 12.dp), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp,
    )
}
