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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import pl.autobudzet.app.ui.car.Note
import pl.autobudzet.app.ui.car.SplitBar
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.entry.SectionTitle
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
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
        FieldBox(
            if (model.payOff) "Kwota z banku, zł" else "Kwota nadpłaty, zł", form.amount, { v -> model.change { it.copy(amount = v) } }, keyboard = KeyboardType.Decimal,
            computed = if (model.payOff) Numbers.money(math.estimateGr) else null, big = true, last = true,
        )
        DateField("Data", LocalDate.parse(form.date), today, { date -> model.change { it.copy(date = date.toString()) } })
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
            FieldBox("Nowa rata z banku, zł", form.newAmount, { v -> onChange { it.copy(newAmount = v) } }, keyboard = KeyboardType.Decimal, computed = math.computedAmountGr?.let(Numbers::money), last = true)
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
        Text(label, Modifier.weight(1f), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
        Text(value, color = App.colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Jedna z możliwości do wyboru, ze skutkami w [lines]. */
@Composable
internal fun Choice(title: String, text: String, picked: Boolean, onPick: () -> Unit, lines: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(22.dp)
    val look = if (picked) Modifier.border(2.5.dp, App.colors.ink, shape) else Modifier.background(App.colors.surface, shape)
    Column(Modifier.fillMaxWidth().clip(shape).then(look).selectable(picked, role = Role.RadioButton, onClick = onPick).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).border(if (picked) 7.dp else 2.dp, if (picked) App.colors.accent else App.colors.secondary, CircleShape))
            Text(title, color = App.colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(text, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 20.sp)
        lines()
    }
}

@Composable
private fun PayOff(math: EarlyMath) {
    val result = math.result ?: return
    val (credit, interest) = listOf(BuiltInCategories.INSTALLMENT, BuiltInCategories.INTEREST).map { id -> result.entry.items.single { it.categoryId == id }.amountGr }
    Column(Modifier.fillMaxWidth().background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(10.dp)) {
        SplitRow("Pozostały kredyt", credit, creditColor)
        SplitRow("Odsetki od ostatniej raty", interest, App.colors.accent)
        SplitBar(credit, interest)
    }
    Note("Kwota jest policzona w przybliżeniu. Dokładną poda bank, wtedy ją popraw, a różnica trafi do odsetek.")
    math.savedGr?.takeIf { it > 0 }?.let {
        Column(Modifier.fillMaxWidth().background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(6.dp)) {
            Text("Odsetki, których już nie zapłacisz", color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            BigNumber("${Numbers.money(it)} zł", size = 34)
        }
    }
    Note("Raty przestaną dochodzić, a historia zostanie.")
}
