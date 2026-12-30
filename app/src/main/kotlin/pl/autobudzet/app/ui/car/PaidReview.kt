package pl.autobudzet.app.ui.car

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.FieldNote
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CheckRow
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.installmentGr
import pl.autobudzet.core.plural

/** „Dodaj 12 rat do historii” albo zwykły zapis, gdy nie ma czego dodać. */
fun reviewLabel(rows: List<PaidRow>, otherwise: String): String {
    val count = rows.count { !it.known && it.gr != null }
    return if (count == 0) otherwise else "Dodaj ${plural(count, "ratę", "raty", "rat")} do historii"
}

const val REVIEW_TITLE = "Sprawdź zapłacone raty"

/** Lista rat, których dzień już minął. [nextGr] to rata na przyszłość, od [nextDate], a [unrecognised] to wpłaty z historii, których aplikacja nie umie dopasować. Do historii trafiają dopiero po zapisaniu całego formularza. */
@Composable
fun PaidReview(rows: List<PaidRow>, nextGr: Long?, nextDate: LocalDate?, unrecognised: List<Expense>, onChange: (PaidChange) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Note("Dotknij raty, która była inna. Zmiana przejdzie na następne.")
    if (unrecognised.isNotEmpty()) {
        val entries = unrecognised.joinToString("; ") { "${Dates.full(it.date)}, ${Numbers.money(it.installmentGr)} zł" }
        FieldNote(null, "W historii są też wpłaty, które nie wyglądają na te raty: $entries. Jeśli któraś jest ratą z listy, zaznacz przy tej racie „Tej raty nie było”, żeby nie dodać jej drugi raz.")
    }
    Column {
        rows.forEachIndexed { i, row -> PaidLine(row, rows.take(i).lastOrNull { it.gr != null }?.gr) { editing = row.number } }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text("Razem", color = App.colors.secondary, fontSize = 16.sp)
        Text("${Numbers.money(rows.filter { !it.known }.sumOf { it.gr ?: 0 })} zł", color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
    if (nextGr != null && nextDate != null) Note("Następna, ${Dates.full(nextDate)}, będzie za ${Numbers.money(nextGr)} zł.")
    rows.find { it.number == editing }?.let { row ->
        val base = row.gr ?: rows.lastOrNull { it.number < row.number && it.gr != null }?.gr ?: rows.firstNotNullOfOrNull { it.gr }
        PaidQuestion(row, base, rows.last().number, onNo = { editing = null }) { editing = null; onChange(it) }
    }
}

@Composable
private fun PaidLine(row: PaidRow, before: Long?, onClick: () -> Unit) {
    val changed = row.gr != null && before != null && row.gr != before
    Row(
        Modifier.fillMaxWidth().then(if (row.known) Modifier else Modifier.clickable(onClick = onClick)).heightIn(min = 48.dp).padding(vertical = 4.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.width(20.dp)) { if (row.gr != null) Icon(AppIcons.Check, contentDescription = null, Modifier.size(20.dp), App.colors.accent) }
        Column(Modifier.weight(1f)) {
            Text("${row.number}. rata, ${Dates.full(row.date)}", color = if (row.gr == null) App.colors.secondary else App.colors.ink, fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            val note = if (row.known) "już jest w historii" else if (!changed) null else if (row.gr < before) "niższa niż poprzednia" else "wyższa niż poprzednia"
            if (note != null) Text(note, color = if (row.known) App.colors.secondary else creditColor, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
        }
        Text(row.gr?.let(Numbers::money) ?: "nie było", color = if (row.gr == null || row.known) App.colors.secondary else App.colors.ink, fontSize = 18.sp, fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal)
        Box(Modifier.width(16.dp)) { if (!row.known) Icon(AppIcons.Forward, contentDescription = null, Modifier.size(16.dp), App.colors.secondary) }
    }
    HorizontalDivider(color = App.colors.line)
}

@Composable
private fun PaidQuestion(row: PaidRow, amountGr: Long?, last: Int, onNo: () -> Unit, onYes: (PaidChange) -> Unit) {
    var text by rememberSaveable { mutableStateOf(amountGr?.let(Numbers::money).orEmpty()) }
    var following by rememberSaveable { mutableStateOf(true) }
    var missing by rememberSaveable { mutableStateOf(row.gr == null) }
    val gr = Numbers.parse(text, 2)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onNo,
        confirmButton = {
            TextButton({ onYes(if (missing) PaidChange(row.number, null) else PaidChange(row.number, gr, following)) }, enabled = missing || gr != null) {
                Text("Zapisz", color = if (missing || gr != null) App.colors.accentInk else App.colors.secondary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onNo) { Text("Wróć", color = App.colors.ink) } },
        containerColor = App.colors.background,
        title = { Text("${row.number}. rata, ${Dates.full(row.date)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!missing) {
                    FieldBox("Kwota, zł", text, { text = it }, keyboard = KeyboardType.Decimal, big = true, error = gr == null, last = true)
                    val later = if (row.number < last) "Od ${row.number + 1}. do $last. i wszystkie przyszłe" else "Wszystkie przyszłe"
                    CheckRow("Następne raty też takie", following, { following = it }, detail = later)
                }
                CheckRow("Tej raty nie było", missing, { missing = it })
            }
        },
    )
}
