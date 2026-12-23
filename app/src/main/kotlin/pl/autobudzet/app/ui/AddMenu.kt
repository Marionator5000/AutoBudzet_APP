package pl.autobudzet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.entry.EntryKind
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppTab
import pl.autobudzet.app.ui.theme.AppTabs
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Frequent
import java.time.LocalDate

/** Jedna pozycja listy pod kołem z plusem. */
data class QuickAdd(val label: String, val kind: EntryKind, val categoryId: Long? = null)

class AddMenu(val items: List<QuickAdd>, val onPick: (QuickAdd) -> Unit)

/** Tankowanie, do czterech najczęstszych kategorii, serwis i dowolny wydatek. */
fun quickAdds(entries: List<Entry>, categories: List<Category>, today: LocalDate): List<QuickAdd> {
    val names = categories.associate { it.id to it.name }
    val frequent = Frequent.categories(entries, today, limit = 4).mapNotNull { id -> names[id]?.let { QuickAdd(it, EntryKind.EXPENSE, id) } }
    return listOf(QuickAdd("Tankowanie", EntryKind.REFUEL)) + frequent +
        QuickAdd("Serwis", EntryKind.SERVICE) + QuickAdd("Inny wydatek", EntryKind.EXPENSE)
}

/** Rama głównych ekranów: zakładki u góry i koło z plusem na dole, zawsze w tych samych miejscach. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabScaffold(tab: AppTab, onTab: (AppTab) -> Unit, add: AddMenu, above: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        AppTabs(tab, onTab, Modifier.align(Alignment.Start).padding(start = 12.dp, top = 12.dp, end = 12.dp))
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        above()
        FloatingActionButton({ open = true }, Modifier.padding(vertical = 10.dp).size(76.dp), CircleShape, App.colors.accent, Color.White) {
            Icon(AppIcons.Plus, "Dodaj wpis", Modifier.size(36.dp))
        }
    }
    if (open) {
        ModalBottomSheet({ open = false }, sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)), containerColor = App.colors.background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                add.items.forEach { item ->
                    QuickRow(item) {
                        open = false
                        add.onPick(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickRow(item: QuickAdd, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 62.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(App.colors.surface, CircleShape), Alignment.Center) {
            Icon(AppIcons.of(item.kind, item.categoryId), contentDescription = null, Modifier.size(24.dp), App.colors.accentInk)
        }
        Text(item.label, color = App.colors.ink, fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}
