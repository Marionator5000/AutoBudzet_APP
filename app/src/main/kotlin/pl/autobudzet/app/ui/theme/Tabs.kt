package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Zakładki u góry. */
enum class AppTab(val label: String) { HISTORY("Historia"), STATS("Statystyki"), REMINDERS("Terminy"), MORE("Więcej") }

@Composable
fun AppTabs(selected: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup()) {
        AppTab.entries.forEach { tab ->
            val on = tab == selected
            Box(
                // Szerokość według długości nazwy, żeby cztery zakładki mieściły się także przy powiększonej czcionce
                Modifier.weight(tab.label.length + 3f).clip(RoundedCornerShape(50)).background(if (on) App.colors.ink else App.colors.background)
                    .selectable(on, role = Role.Tab) { onSelect(tab) }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
                Alignment.Center,
            ) {
                Text(
                    tab.label, color = if (on) App.colors.background else App.colors.ink, autoSize = TextAutoSize.StepBased(10.sp, 15.sp, 0.5.sp),
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
                )
            }
        }
    }
}

/** Rząd przycisków, z których jeden jest wybrany. */
@Composable
fun <T> Pills(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.selectableGroup(), Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            val on = item == selected
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) App.colors.ink else App.colors.background)
                    .selectable(on, role = Role.Tab) { onSelect(item) }
                    .heightIn(min = 48.dp).padding(horizontal = 18.dp),
                Alignment.Center,
            ) {
                Text(
                    label(item), color = if (on) App.colors.background else App.colors.ink, fontSize = 15.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

/** Przełącznik na całą szerokość ekranu. */
@Composable
fun <T> Segments(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(modifier.fillMaxWidth().background(App.colors.surface, shape).padding(4.dp).selectableGroup()) {
        items.forEach { item ->
            val on = item == selected
            Box(
                Modifier.weight(1f).clip(shape).background(if (on) App.colors.background else App.colors.surface)
                    .selectable(on, role = Role.RadioButton) { onSelect(item) }.heightIn(min = 48.dp),
                Alignment.Center,
            ) {
                Text(label(item), color = App.colors.ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}
