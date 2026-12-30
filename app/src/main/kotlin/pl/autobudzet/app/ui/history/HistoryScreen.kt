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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import kotlinx.coroutines.delay
import pl.autobudzet.app.ui.AppTab
import pl.autobudzet.app.ui.PLUS_SPACE
import pl.autobudzet.app.ui.TabActions
import pl.autobudzet.app.ui.TabScaffold
import pl.autobudzet.app.ui.more.Banner
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Waiting
import pl.autobudzet.app.ui.theme.solid
import pl.autobudzet.core.BackupNotice
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.HistoryRow
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.compared
import pl.autobudzet.core.plural

/** [banner] to miejsce na pasek nowej wersji i ostrzeżenia. */
@Composable
fun HistoryScreen(
    state: HistoryState?,
    actions: TabActions,
    onOpen: (Entry) -> Unit,
    onReview: () -> Unit = {},
    /** Dotknięte podsumowanie miesiąca albo, gdy drugi argument to prawda, całego jego roku. */
    onPeriod: (YearMonth, Boolean) -> Unit = { _, _ -> },
    deleted: Entry? = null,
    onUndo: () -> Unit = {},
    onUndoExpired: (Entry) -> Unit = {},
    banner: @Composable () -> Unit = {},
) {
    TabScaffold(AppTab.HISTORY, actions, above = { if (deleted != null) UndoBar(deleted, onUndo, onUndoExpired) }) {
        if (state == null) Waiting()
        if (state != null) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = MARGIN, end = MARGIN, bottom = PLUS_SPACE)) {
                item { Box(Modifier.padding(top = MARGIN)) { banner() } }
                if (state.toReview > 0) {
                    item {
                        val count = plural(state.toReview, "wpisu", "wpisów", "wpisów")
                        Banner("Nowe kategorie", "Mam propozycje dokładniejszych kategorii dla $count.", Modifier.padding(bottom = 12.dp)) {
                            PillButton("Sprawdź propozycje", onReview, Modifier.fillMaxWidth(), minHeight = 48.dp)
                        }
                    }
                }
                if (state.notice != BackupNotice.NONE) item { NoticeBanner(state.notice) { actions.onTab(AppTab.MORE) } }
                item {
                    Column(Modifier.padding(bottom = 10.dp)) {
                        val month = state.current.month
                        Column(Modifier.fillMaxWidth().summary { onPeriod(month, false) }, Arrangement.spacedBy(6.dp)) {
                            Text(Dates.month(month), color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            BigNumber("${Numbers.money(state.current.totalGr)} zł")
                        }
                        val year = state.currentYear?.takeIf { it.totalGr != state.current.totalGr }
                        val lines = listOfNotNull(
                            state.current.km?.let { solid("${Numbers.km(it)} km") },
                            year?.let { "cały rok " + solid("${Numbers.money(it.totalGr)} zł") },
                        )
                        // Statystyki liczą zakup auta osobno, więc bez tego te same dane dawałyby dwie różne sumy
                        val purchase = year?.purchaseGr?.takeIf { it > 0 }?.let { "\nw tym zakup auta " + solid("${Numbers.money(it)} zł") }.orEmpty()
                        if (lines.isNotEmpty()) Text(
                            lines.joinToString("  ·  ") + purchase, Modifier.summary { onPeriod(month, year != null) }.padding(top = 6.dp, bottom = 4.dp), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp,
                        )
                    }
                }
                if (state.isEmpty) item { EmptyHistory() }
                itemsIndexed(state.nodes, key = { _, node -> node.key }) { i, node ->
                    val line = Modifier.timeline(from = if (i == 0) 0.5f else 0f, to = if (i == state.nodes.lastIndex) 0.5f else 1f)
                    // Dwa podsumowania obok siebie zlałyby się w jedno
                    val space = if (i > 0 && node !is HistoryNode.Row && state.nodes[i - 1] !is HistoryNode.Row) 8.dp else 0.dp
                    when (node) {
                        is HistoryNode.Row -> EntryRow(node.row, line) { onOpen(node.row.entry) }
                        is HistoryNode.Month -> node.month.run {
                            PeriodCard(Dates.month(month), totalGr, km, compared(totalGr, previousGr, Dates.monthIn(month.minusMonths(1))), line, space) { onPeriod(month, false) }
                        }
                        is HistoryNode.Year -> node.year.run {
                            PeriodCard("Rok $year", totalGr, km, compared(totalGr, previousGr, "w ${year - 1} roku"), line, space, strong = true) { onPeriod(minOf(YearMonth.of(year, 12), state.current.month), true) }
                        }
                    }
                }
            }
        }
    }
}

private val circle = 46.dp
private val gap = 14.dp

/** Pionowa linia przez środki kółek; [from] i [to] to część wysokości, żeby zaczynała się i kończyła na wpisie. */
@Composable
private fun Modifier.timeline(from: Float, to: Float): Modifier {
    val color = App.colors.bar
    return drawBehind {
        val x = circle.toPx() / 2
        drawLine(color, Offset(x, size.height * from), Offset(x, size.height * to), strokeWidth = 3.dp.toPx())
    }
}

/** Dotknięcie podsumowania pokazuje statystyki z tego samego okresu. */
private fun Modifier.summary(onClick: () -> Unit) = clip(AppShape).clickable(onClickLabel = "Pokaż statystyki", onClick = onClick)

/** Podsumowanie miesiąca albo, wyraźniejsze ([strong]), roku. */
@Composable
private fun PeriodCard(title: String, totalGr: Long, km: Int?, comparison: String?, line: Modifier, space: Dp, strong: Boolean = false, onClick: () -> Unit) {
    val (back, ink, faint) = if (strong) Triple(App.colors.ink, App.colors.background, App.colors.background) else Triple(App.colors.card, App.colors.ink, App.colors.secondary)
    Row(Modifier.fillMaxWidth().then(line).padding(top = space), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
        Box(Modifier.width(circle), Alignment.Center) {
            Box(Modifier.size(if (strong) 18.dp else 14.dp).background(if (strong) App.colors.accent else App.colors.secondary, CircleShape))
        }
        Column(Modifier.weight(1f).background(back, AppShape).summary(onClick).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(3.dp)) {
            Text(title, color = faint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val distance = km?.let { "  ·  " + solid("${Numbers.km(it)} km") }.orEmpty()
            Text(solid("${Numbers.money(totalGr)} zł") + distance, color = ink, fontSize = if (strong) 22.sp else 18.sp, lineHeight = if (strong) 26.sp else 23.sp)
            if (comparison != null) Text("Wydano $comparison", color = faint, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun EntryRow(row: HistoryRow, line: Modifier, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).then(line).heightIn(min = 68.dp).padding(vertical = 6.dp),
        Arrangement.spacedBy(gap), Alignment.CenterVertically,
    ) {
        CategoryIcon(row.categoryId, row.mainId, circle)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(row.title, Modifier.weight(1f), color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                Text(Numbers.money(row.entry.amountGr), color = App.colors.ink, fontSize = 22.sp, letterSpacing = (-0.02).em)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(details(row), Modifier.weight(1f), color = App.colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
                Text(Dates.day(row.entry.date), color = App.colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
    }
}

/** „84 320 km · 6,9 l/100 km · 44,10 l”; przy innym wydatku sam przebieg. Odstępy w środku są nierozdzielne, żeby wiersz łamał się między nimi. */
private fun details(row: HistoryRow): AnnotatedString = buildAnnotatedString {
    fun part(text: String) = append((if (length > 0) " · " else "") + text.replace(' ', '\u00A0'))
    row.entry.odometerKm?.let { part("${Numbers.km(it)} km") }
    val refuel = row.entry as? Refuel ?: return@buildAnnotatedString
    val consumption = row.mlPer100Km?.let { "${Numbers.consumption(it)} l/100 km" }
    if (consumption != null) {
        append(" · ")
        withStyle(SpanStyle(color = App.colors.ink, fontWeight = FontWeight.Medium)) { append(consumption.replace(' ', '\u00A0')) }
    } else if (!refuel.full) {
        part("nie do pełna")
    }
    part("${Numbers.litres(refuel.volumeMl)} l")
}

@Composable
private fun NoticeBanner(notice: BackupNotice, onOpen: () -> Unit) {
    val (title, text) = if (notice == BackupNotice.NEVER) {
        "Wpisy nie mają jeszcze kopii" to "Po zgubieniu telefonu nie dałoby się ich odzyskać."
    } else {
        "Kopia czeka od kilku dni" to "Ostatnie zmiany są tylko w telefonie."
    }
    Banner(title, text, Modifier.padding(bottom = 12.dp)) {
        PillButton("Przejdź do kopii", onOpen, Modifier.fillMaxWidth(), primary = false, minHeight = 48.dp)
    }
}

/** Znika sam po kilku sekundach. */
@Composable
internal fun UndoBar(deleted: Entry, onUndo: () -> Unit, onExpired: (Entry) -> Unit) {
    LaunchedEffect(deleted) {
        delay(8_000)
        onExpired(deleted)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MARGIN).background(App.colors.ink, AppShape).padding(start = 18.dp, end = 6.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text("Wpis usunięty", color = App.colors.background, fontSize = 17.sp)
        TextButton(onUndo) { Text("Cofnij", color = App.colors.background, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun EmptyHistory() {
    Text(
        "Nie ma jeszcze wpisów. Dodaj pierwsze tankowanie, a spalanie pojawi się po drugim tankowaniu do pełna.",
        Modifier.padding(top = 12.dp), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 23.sp,
    )
}
