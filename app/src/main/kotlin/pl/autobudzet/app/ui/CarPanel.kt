package pl.autobudzet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.lastKm

/** Auto na pasku u góry i na liście; [km] to ostatni znany przebieg. */
data class CarLine(val id: Long, val name: String, val km: Int, val details: String, val former: Boolean = false)

data class CarLines(val all: List<CarLine> = emptyList(), val selected: Long? = null) {
    val current: CarLine? get() = all.find { it.id == selected }
}

/** [entries] to wpisy tego auta. */
fun carLine(car: Car, entries: List<Entry>): CarLine = CarLine(
    car.id, car.name, car.former?.km ?: lastKm(car, entries),
    car.former?.saleGr?.let { "Sprzedane za ${Numbers.money(it).removeSuffix(",00")} zł" } ?: listOfNotNull(car.fuel.label, (car.bought?.date ?: entries.minOfOrNull { it.date })?.let { "od ${Dates.full(it)}" + car.former?.let { " do ${Dates.full(it.since)}" }.orEmpty() }).joinToString(", "),
    car.former != null,
)

class CarLinesViewModel(repository: EntryRepository) : ViewModel() {
    val state: StateFlow<CarLines> = combine(repository.cars, repository.car, repository.allEntries) { cars, selected, entries ->
        val byCar = entries.groupBy { it.carId }
        CarLines(cars.map { carLine(it, byCar[it.id].orEmpty()) }, selected?.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CarLines())
}

/** Lista aut wysuwana spod paska u góry. */
@Composable
fun CarPanel(cars: CarLines, onPick: (Long) -> Unit, onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(App.colors.background, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
    ) {
        val (former, owned) = cars.all.partition { it.former }
        (owned + former).forEachIndexed { i, car ->
            if (i == owned.size) Text("Dawne auta", Modifier.padding(top = 12.dp), color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val on = car.id == cars.selected
            Row(
                Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { onPick(car.id) }.heightIn(min = 74.dp).padding(vertical = 10.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                RoundIcon(AppIcons.Car, CategoryLook.of(if (on) BuiltInCategories.SERVICE else BuiltInCategories.OTHER))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(car.name, color = App.colors.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                    Text(car.details, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                }
                if (on) {
                    Icon(AppIcons.Check, contentDescription = null, Modifier.size(26.dp), App.colors.accentInk)
                } else {
                    Text("${Numbers.km(car.km)} km", color = App.colors.secondary, fontSize = 15.sp)
                }
            }
        }
        PillButton("Dodaj auto", onAdd, Modifier.fillMaxWidth().padding(top = 10.dp), primary = false, minHeight = 52.dp, icon = AppIcons.Plus)
    }
}
