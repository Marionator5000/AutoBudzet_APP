package pl.autobudzet.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.entry.AmountLine
import pl.autobudzet.app.ui.entry.AmountRow
import pl.autobudzet.app.ui.entry.Chip
import pl.autobudzet.app.ui.entry.DayField
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.OdometerNote
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.purchase.Choice
import pl.autobudzet.app.ui.purchase.Line
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Numbers

/** Rozstanie z autem: sprzedaż albo coś innego, a gdy trwają raty, także co z nimi. */
@Composable
fun PartingScreen(model: PartingViewModel, today: LocalDate = LocalDate.now(), onBack: () -> Unit, onSaved: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onSaved() }
    val math = state.math
    FormScaffold(
        if (state.again) "Rozstanie z autem" else "Nie mam już tego auta", state.changed, if (state.save == EntrySaveState.Failed) SAVE_FAILED else math?.problem, math == null || math.problem != null,
        math?.doubt, onBack, model::save, doubtTitle = "Na pewno zapisać?",
    ) {
        if (math == null) return@FormScaffold
        val form = state.form
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(true to "Sprzedane", false to "Inaczej").forEach { (sold, label) ->
                val picked = form.sold == sold
                Chip(label, picked, Modifier.semantics { selected = picked }) { model.change { it.copy(sold = sold) } }
            }
        }
        DayField(LocalDate.parse(form.date), "", today, { date -> model.change { it.copy(date = date.toString()) } })
        if (form.sold) {
            AmountRow({ CategoryIcon(BuiltInCategories.PURCHASE, null) }, "Cena sprzedaży") {
                AmountLine(form.price, { v -> model.change { it.copy(price = v) } }, it, remember { FocusRequester() }, error = form.price.isNotBlank() && Numbers.parse(form.price, 2) == null, label = "Cena sprzedaży, zł")
            }
        } else {
            Note("Na przykład oddane, zezłomowane albo skradzione.")
        }
        FieldRow("Przebieg, km", form.km, { v -> model.change { it.copy(km = v) } }, KeyboardType.Number, last = true)
        OdometerNote(math.kmHint, math.kmNotice)
        if (math.asksAboutLoan) LoanChoices(form, math, model::change)
    }
}

@Composable
private fun LoanChoices(form: PartingForm, math: PartingMath, onChange: ((PartingForm) -> PartingForm) -> Unit) {
    fun pick(fate: LoanFate) = onChange { it.copy(loan = fate) }
    SectionTitle("Co z kredytem?")
    if (math.canPayOff) {
        Choice("Spłacam całość", "Spłata trafi do historii, a raty przestaną dochodzić.", math.fate == LoanFate.PAID_OFF, { pick(LoanFate.PAID_OFF) }) {
            if (math.fate == LoanFate.PAID_OFF) LeftFromSale(math)
        }
        if (math.fate == LoanFate.PAID_OFF) {
            FieldRow("Kwota spłaty z banku, zł", form.bank, { v -> onChange { it.copy(bank = v) } }, KeyboardType.Decimal, computed = math.estimateGr?.let(Numbers::money), last = true)
        }
    }
    Choice("Dalej spłacam raty", "Raty będą dochodzić jak dotąd.", math.fate == LoanFate.REPAYING, { pick(LoanFate.REPAYING) })
    Choice("Raty już mnie nie dotyczą", "Na przykład przejął je kupujący.", math.fate == LoanFate.GONE, { pick(LoanFate.GONE) }) {
        val debt = math.takenOverGr
        if (debt != null) {
            Line("Dług, który przejmuje", "${Numbers.money(debt)} zł")
            LeftFromSale(math)
        }
    }
    if (form.sold && math.fate == LoanFate.GONE) Note("Cena sprzedaży to cała wartość auta, razem z przejętym długiem.")
    if (!math.canPayOff) Note("Żeby zapisać spłatę całości, najpierw podaj kwotę kredytu: „Więcej” → „Zakup auta i raty” → „Uzupełnij zakup”.")
}

@Composable
private fun LeftFromSale(math: PartingMath) {
    val left = math.leftFromSaleGr ?: return
    if (left >= 0) Line("Zostanie Ci ze sprzedaży", "${Numbers.money(left)} zł") else Line("Trzeba dopłacić", "${Numbers.money(-left)} zł")
}
