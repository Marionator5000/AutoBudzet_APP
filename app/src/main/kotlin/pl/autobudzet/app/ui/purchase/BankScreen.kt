package pl.autobudzet.app.ui.purchase

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.autobudzet.app.ui.car.creditColor
import pl.autobudzet.app.ui.entry.AmountLine
import pl.autobudzet.app.ui.entry.AmountRow
import pl.autobudzet.app.ui.entry.DayArrow
import pl.autobudzet.app.ui.entry.DayBar
import pl.autobudzet.app.ui.entry.EntrySaveState
import pl.autobudzet.app.ui.entry.FormScaffold
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryIcon
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Numbers

/** Ile kredytu zostało według banku; aplikacja dopasowuje do tego odsetki w zapłaconych ratach. */
@Composable
fun BankScreen(model: BankViewModel, onLeave: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.save) { if (state.save == EntrySaveState.Saved) onLeave() }
    val amount = remember { FocusRequester() }
    var started by rememberSaveable { mutableStateOf(false) }
    val math = state.math
    FormScaffold(
        "Zostało według banku", state.changed, if (state.save == EntrySaveState.Failed) SAVE_FAILED else math?.problem, math == null || math.problem != null, math?.doubt,
        onLeave, model::save, doubtTitle = "Zapisać taką kwotę?",
    ) {
        if (math == null) return@FormScaffold
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DayBar(
                "Po racie ${math.number} z ${math.count}, ${Dates.full(math.date)}",
                DayArrow("Wcześniejsza rata", math.earlier?.let { { model.show(it) } }), DayArrow("Późniejsza rata", math.later?.let { { model.show(it) } }),
            )
            AmountRow({ CategoryIcon(BuiltInCategories.PURCHASE, null) }) {
                AmountLine(
                    state.form.amount, model::setAmount, it, amount, error = state.form.amount.isNotBlank() && Numbers.parse(state.form.amount, 2) == null, label = "Zostało według banku, zł",
                    last = true,
                )
            }
            Note("Przepisz kwotę z aplikacji banku albo z harmonogramu. ${math.difference}")
            math.result?.let { (_, _, before, after) ->
                Column(Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(12.dp)) {
                    Text("Dotąd spłacono", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    ChangeRow("Kredyt", before.creditGr, after.creditGr, creditColor)
                    ChangeRow("Odsetki", before.interestGr, after.interestGr, App.colors.accent)
                }
            }
            Note("Kwoty rat się nie zmienią. Różnica trafi do odsetek w zapłaconych ratach, a następne raty policzą się od kwoty z banku.")
        }
        LaunchedEffect(Unit) {
            if (!started) amount.requestFocus()
            started = true
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)

/** Kwota przed zmianą i po niej. */
@Composable
private fun ChangeRow(label: String, before: Long, after: Long, color: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(label, Modifier.weight(1f), color = App.colors.ink, fontSize = 16.sp)
        if (before != after) {
            Text(Numbers.money(before), color = App.colors.secondary, fontSize = 15.sp)
            Icon(AppIcons.Forward, "na", Modifier.size(13.dp), App.colors.secondary)
        }
        Text("${Numbers.money(after)} zł", color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
