package pl.autobudzet.app.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question

/** Rama formularza: powrót z pytaniem o niezapisane zmiany, przewijana treść i „Zapisz” zawsze na dole. */
@Composable
fun FormScaffold(
    title: String,
    changed: Boolean,
    problem: String?,
    blocked: Boolean,
    /** Powód, dla którego przed zapisem trzeba zapytać; null, gdy wszystko wygląda dobrze. */
    doubt: String?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onScan: (() -> Unit)? = null,
    scroll: ScrollState = rememberScrollState(),
    saveLabel: String = "Zapisz",
    /** Pytanie nad powodem [doubt]. */
    doubtTitle: String = "Zapisać taki przebieg?",
    /** Stałe miejsce pod tytułem, na przykład na postęp. */
    header: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var doubting by rememberSaveable { mutableStateOf(false) }
    val leave = { if (changed) asking = true else onBack() }
    BackHandler(enabled = changed) { asking = true }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 3.dp, top = 12.dp, end = MARGIN), verticalAlignment = Alignment.CenterVertically) {
            IconButton(leave) { Icon(AppIcons.Back, "Wróć", tint = App.colors.ink) }
            Text(title, Modifier.weight(1f), color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
            if (onDelete != null) TextButton(onDelete, contentPadding = PaddingValues(start = 12.dp)) { Text("Usuń", color = App.colors.accentInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            if (onScan != null) {
                IconButton(onScan, Modifier.size(52.dp).background(App.colors.accent, CircleShape)) { Icon(AppIcons.Camera, "Odczytaj aparatem", Modifier.size(28.dp), Color.White) }
            }
        }
        header()
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = MARGIN, vertical = 12.dp),
            Arrangement.spacedBy(10.dp), content = content,
        )
        if (problem != null) {
            Text(
                problem, Modifier.fillMaxWidth().padding(horizontal = MARGIN), color = App.colors.secondary, fontSize = 14.sp,
                lineHeight = 19.sp, textAlign = TextAlign.Center,
            )
        }
        PillButton(saveLabel, { if (doubt != null) doubting = true else onSave() }, Modifier.fillMaxWidth().padding(start = MARGIN, top = 10.dp, end = MARGIN, bottom = 16.dp), enabled = !blocked)
    }
    if (doubting && doubt != null) {
        Question(doubtTitle, doubt, "Zapisz mimo to", "Popraw", onYes = { doubting = false; onSave() }) { doubting = false }
    }
    if (asking) {
        Question("Odrzucić zmiany?", "To, co wpisano, nie zostało zapisane.", "Odrzuć", "Wróć do wpisu", onYes = { asking = false; onBack() }) { asking = false }
    }
}

/** Mniejszy tekst pod polem: podpowiedź albo ostrzeżenie. */
@Composable
fun OdometerNote(hint: String?, notice: OdometerNotice?) = FieldNote(hint, notice?.text)

@Composable
fun FieldNote(hint: String?, warning: String?) {
    val text = warning ?: hint ?: return
    Text(
        text, Modifier.padding(horizontal = 16.dp), color = if (warning != null) App.colors.accentInk else App.colors.secondary,
        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (warning != null) FontWeight.SemiBold else FontWeight.Normal,
    )
}
