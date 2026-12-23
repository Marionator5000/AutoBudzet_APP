package pl.autobudzet.app.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App

/** Ostatnio używane wartości; znikają, gdy pole jest już wypełnione czymś innym. */
@Composable
fun Suggestions(values: List<String>, typed: String, onPick: (String) -> Unit) {
    val matching = values.filter { it.startsWith(typed.trim(), ignoreCase = true) }
    if (matching.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        matching.forEach { Chip(it, selected = false) { onPick(it) } }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, color: Color = App.colors.surface, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) App.colors.ink else color)
            .then(modifier).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
        Alignment.Center,
    ) {
        Text(text, color = if (selected) App.colors.background else App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}
