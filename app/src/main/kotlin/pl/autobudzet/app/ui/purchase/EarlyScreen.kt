package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.car.Split
import pl.autobudzet.app.ui.entry.AmountLine
import pl.autobudzet.app.ui.entry.AmountRow
import pl.autobudzet.app.ui.entry.DayField
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.app.ui.theme.FieldRow
import pl.autobudzet.app.ui.theme.Note
import pl.autobudzet.app.ui.theme.SectionTitle
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers

/** Nadpłata albo spłata całości, zależnie od modelu. */
@Composable
fun EarlyScreen(model: EarlyViewModel, today: LocalDate = LocalDate.now(), onLeave: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val math = state.math
    FormScaffold(
        if (model.payOff) "Spłata całości" else "Nadpłata", state.changed, if (state.save == EntrySaveState.Failed) SAVE_FAILED else math?.problem, math?.result == null, math?.doubt,
        onLeave, model::save, saveLabel = if (model.payOff) "Zapisz spłatę" else "Zapisz", doubtTitle = "Zapisać taką kwotę?",
    ) {
        if (math == null) return@FormScaffold
        val form = state.form
        DayField(LocalDate.parse(form.date), "", today, { date -> model.change { it.copy(date = date.toString()) } })
        AmountRow({ CategoryIcon(BuiltInCategories.PURCHASE, null) }, "Kwota z banku".takeIf { model.payOff }) {
            AmountLine(
                form.amount, { v -> model.change { it.copy(amount = v) } }, it, remember { FocusRequester() }, error = form.amount.isNotBlank() && Numbers.parse(form.amount, 2) == null,
                label = if (model.payOff) "Kwota z banku, zł" else "Kwota nadpłaty, zł", computed = if (model.payOff) Numbers.money(math.estimateGr) else null, last = true,
            )
        }
        if (model.payOff) PayOff(math) else Overpayment(form, math, model::change)
    }
}

@Composable
private fun Overpayment(form: EarlyForm, math: EarlyMath, onChange: ((EarlyForm) -> EarlyForm) -> Unit) {
    val (shorter, lower) = math.outcomes ?: return
    SectionTitle("Co zmieni bank?")
    Choice("Krótszy kredyt", "Rata zostaje ta sama, a kredyt kończy się wcześniej.", !form.lower, { onChange { it.copy(lower = false) } }) {
        Line("Zostanie rat", "${shorter.installments} zamiast ${math.installments}")
        Common(shorter)
    }
    if (lower != null) {
        Choice("Niższa rata", "Liczba rat zostaje ta sama.", form.lower, { onChange { it.copy(lower = true) } }) {
            Line("Nowa rata", "${Numbers.money(lower.amountGr)} zł")
            Common(lower)
        }
        if (form.lower) {
            FieldRow("Nowa rata z banku, zł", form.newAmount, { v -> onChange { it.copy(newAmount = v) } }, KeyboardType.Decimal, computed = math.computedAmountGr?.let(Numbers::money), last = true)
        }
    }
    math.notes.forEach { Note(it) }
}

@Composable
private fun Common(outcome: Outcome) {
    outcome.lastDate?.let { Line("Ostatnia rata", Dates.full(it)) }
    if (outcome.savedGr > 0) Line("Mniej odsetek", "${Numbers.money(outcome.savedGr)} zł")
}

@Composable
internal fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
        Text(value, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, softWrap = false)
    }
}

/** Jedna z możliwości do wyboru, ze skutkami w [lines]. */
@Composable
internal fun Choice(title: String, text: String, picked: Boolean, onPick: () -> Unit, lines: @Composable () -> Unit = {}) {
    val shape = AppShape
    val look = Modifier.background(App.colors.card, shape).then(if (picked) Modifier.border(2.dp, App.colors.ink, shape) else Modifier)
    Column(Modifier.fillMaxWidth().clip(shape).then(look).selectable(picked, role = Role.RadioButton, onClick = onPick).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).border(if (picked) 7.dp else 2.dp, if (picked) App.colors.ink else App.colors.secondary, CircleShape))
            Text(title, color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        lines()
    }
}

@Composable
private fun PayOff(math: EarlyMath) {
    val result = math.result ?: return
    val (credit, interest) = listOf(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST).map { id -> result.entry.items.single { it.categoryId == id }.amountGr }
    Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp)) {
        Split(credit, interest, "Pozostały kredyt", "Odsetki od ostatniej raty")
    }
    Note("Kwota jest policzona w przybliżeniu. Dokładną poda bank, wtedy ją popraw, a różnica trafi do odsetek.")
    math.savedGr?.takeIf { it > 0 }?.let {
        Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(6.dp)) {
            Text("Odsetki, których już nie zapłacisz", color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            BigNumber("${Numbers.money(it)} zł", size = 36)
        }
    }
    Note("Raty przestaną dochodzić, a historia zostanie.")
}
