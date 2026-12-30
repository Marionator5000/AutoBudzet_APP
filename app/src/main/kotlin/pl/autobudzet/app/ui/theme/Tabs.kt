package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Przełącznik na całą szerokość ekranu. */
@Composable
fun <T> Segments(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(App.colors.surface, AppShape).padding(4.dp).selectableGroup()) {
        items.forEach { item ->
            val on = item == selected
            Box(
                Modifier.weight(1f).clip(AppShape).background(if (on) App.colors.background else App.colors.surface)
                    .selectable(on, role = Role.RadioButton) { onSelect(item) }.heightIn(min = 46.dp),
                Alignment.Center,
            ) {
                Text(label(item), color = App.colors.ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Zakładki u góry ekranu; wybrana jest podkreślona. Dłuższa nazwa dostaje więcej miejsca. */
@Composable
fun <T> TopTabs(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = MARGIN).selectableGroup()) {
            items.forEach { item ->
                val on = item == selected
                Box(Modifier.weight(label(item).length + 2f).selectable(on, role = Role.Tab) { onSelect(item) }, Alignment.BottomCenter) {
                    // Pięć zakładek musi się zmieścić obok siebie także przy największej czcionce
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), Alignment.Center) { FontUpTo(1.4f) {
                        Text(
                            label(item), color = if (on) App.colors.ink else App.colors.secondary, autoSize = TextAutoSize.StepBased(11.sp, 15.sp, 0.5.sp),
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
                        )
                    } }
                    if (on) Box(Modifier.fillMaxWidth().height(3.dp).background(App.colors.accent))
                }
            }
        }
        HorizontalDivider(color = App.colors.line)
    }
}
