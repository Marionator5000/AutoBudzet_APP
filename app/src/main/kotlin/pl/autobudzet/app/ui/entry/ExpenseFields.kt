package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.DateField
import pl.autobudzet.app.ui.theme.FieldBox
import pl.autobudzet.app.ui.theme.NameQuestion
import java.time.LocalDate

@Composable
fun ExpenseFields(state: ExpenseUiState, today: LocalDate, on: ExpenseInput) {
    val form = state.form
    var naming by rememberSaveable { mutableStateOf(false) }
    FieldBox("Przebieg, km", form.odometer, on::setOdometer, keyboard = KeyboardType.Number, placeholder = "opcjonalnie", big = true)
    OdometerNote(state.odometerHint, state.odometerNotice)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField("Data", LocalDate.parse(form.date), today, on::setDate, Modifier.weight(1f))
        FieldBox("Kwota, zł", form.amount, on::setAmount, Modifier.weight(1f), KeyboardType.Decimal)
    }
    SectionTitle("Kategoria")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.categories.forEach { category ->
            val picked = category.id == form.categoryId
            Chip(category.name, picked, Modifier.semantics { selected = picked }) { on.setCategory(category.id) }
        }
        Chip("+ Własna", selected = false) { naming = true }
    }
    FieldNote(hint = null, warning = state.categoryProblem)
    FieldBox("Opis", form.description, on::setDescription, placeholder = "opcjonalnie", last = true)
    Suggestions(state.descriptions.filter { it != form.description }.take(4), form.description, on::setDescription)
    if (naming) {
        NameQuestion("Nowa kategoria", "Nazwa kategorii", "", "Dodaj", onDone = { on.addCategory(it); naming = false }) { naming = false }
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 6.dp), color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
