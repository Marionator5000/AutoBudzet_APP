package pl.autobudzet.app.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question

/** Rama formularza: powrót z pytaniem o niezapisane zmiany, przewijana treść, a aparat i „Zapisz” zawsze na dole. */
@OptIn(ExperimentalLayoutApi::class)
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
    onVoice: (() -> Unit)? = null,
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
            if (onDelete != null) IconButton(onDelete, Modifier.offset(x = 12.dp)) { Icon(AppIcons.Bin, "Usuń", Modifier.size(25.dp), App.colors.danger) }
        }
        header()
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = MARGIN, vertical = 12.dp),
            Arrangement.spacedBy(8.dp), content = content,
        )
        // Nad klawiaturą jest ciasno, a w telefonie trzymanym poziomo przycisk aparatu zabrałby całe miejsce na pola
        val typing = WindowInsets.isImeVisible
        if ((onScan != null || onVoice != null) && !(typing && LocalConfiguration.current.screenHeightDp < 480)) {
            val size = if (typing) 56.dp else 64.dp
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally)) {
                if (onScan != null) RoundButton(AppIcons.Camera, "Odczytaj aparatem", size, onScan)
                if (onVoice != null) RoundButton(AppIcons.Microphone, "Powiedz", size, onVoice)
            }
        }
        if (problem != null) {
            Text(
                problem, Modifier.fillMaxWidth().padding(horizontal = MARGIN), color = if (isMissing(problem)) App.colors.secondary else App.colors.danger, fontSize = 15.sp,
                lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
        }
        PillButton(saveLabel, { if (doubt != null) doubting = true else onSave() }, Modifier.fillMaxWidth().padding(start = MARGIN, top = if (typing) 8.dp else 10.dp, end = MARGIN, bottom = if (typing) 10.dp else 16.dp), enabled = !blocked, minHeight = if (typing) 54.dp else 62.dp)
    }
    if (doubting && doubt != null) {
        Question(doubtTitle, doubt, "Zapisz mimo to", onYes = { doubting = false; onSave() }) { doubting = false }
    }
    if (asking) {
        Question("Odrzucić zmiany?", "To, co wpisano, nie zostało zapisane.", "Odrzuć", danger = true, onYes = { asking = false; onBack() }) { asking = false }
    }
}

/** Czegoś jeszcze nie wpisano albo trzeba poczekać; to nie pomyłka, więc nie jest na czerwono. */
private fun isMissing(problem: String) = listOf("Wpisz", "Wybierz", "Podaj", "Dodaj ", "Chwila").any(problem::startsWith)

/** Aparat albo mikrofon pod formularzem. */
@Composable
internal fun RoundButton(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(size).background(App.colors.accent, CircleShape)) { Icon(icon, label, Modifier.size(size / 2), Color.White) }

/** Mniejszy tekst pod polem: podpowiedź albo ostrzeżenie. */
@Composable
fun OdometerNote(hint: String?, notice: OdometerNotice?) = FieldNote(hint, notice?.text)

@Composable
fun FieldNote(hint: String?, warning: String?) {
    val text = warning ?: hint ?: return
    Text(
        text, color = if (warning != null) App.colors.danger else App.colors.secondary,
        fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (warning != null) FontWeight.SemiBold else FontWeight.Normal,
    )
}
