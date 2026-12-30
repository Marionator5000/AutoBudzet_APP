package pl.autobudzet.app.ui.voice

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AskedPermission
import pl.autobudzet.app.ui.theme.CORNER
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.KeepOrientation
import pl.autobudzet.app.ui.theme.KeepScreenOn
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.rememberPermission
import pl.autobudzet.core.BuiltInCategories

/** Nakładka na formularz: słucha, pokazuje, co usłyszano i co z tego wynika. Oddaje to dopiero po „Gotowe”. */
@Composable
fun VoiceSheet(voice: Voice, speech: Speech, onCancel: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val permission = rememberPermission(Manifest.permission.RECORD_AUDIO)
    BackHandler(onBack = onCancel)
    // Mikrofon żyje tak długo jak nakładka; telefon oddaje go innym aplikacjom, gdy ta schodzi z ekranu
    val microphone = remember(voice, permission.granted) {
        lateinit var opened: Microphone
        val found = if (!permission.granted) null else speech.open(context) { if (voice.hear(it)) opened.listen() }
        found?.also { opened = it }
    }
    DisposableEffect(microphone) { onDispose { microphone?.close() } }
    val listen = { if (microphone != null) { voice.started(); microphone.listen() } }
    LifecycleResumeEffect(microphone) {
        listen()
        onPauseOrDispose { voice.paused(); microphone?.stop() }
    }
    KeepOrientation()
    KeepScreenOn(voice.listening)
    val rows = remember(voice, voice.text) { voice.rows(voice.text) }
    Box(Modifier.fillMaxSize().background(App.colors.ink.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } }, Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 24.dp).background(App.colors.background, RoundedCornerShape(topStart = CORNER, topEnd = CORNER)).navigationBarsPadding()
                .padding(start = MARGIN, end = MARGIN, top = 12.dp, bottom = 16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(if (voice.ready) "Słucham…" else if (voice.listening) "Chwila…" else "Mówienie", color = App.colors.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
                TextButton(onCancel) { Text("Anuluj", color = App.colors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (!permission.granted) NoMicrophone(permission)
            else if (microphone == null) Problem("W tym telefonie nie ma rozpoznawania mowy. Zainstaluj albo włącz aplikację Google.")
            else {
                if (voice.listening) Bars { if (voice.ready) voice.level else 0f } else Paused(voice.problem, listen)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    if (voice.text.isNotEmpty()) {
                        Text("„${voice.text}”", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = App.colors.ink, fontSize = 17.sp, lineHeight = 23.sp)
                    }
                    Column { rows.forEach { Understood(it) } }
                    Text(voice.hint, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
                }
            }
            PillButton("Gotowe", { voice.onDone(voice.text); onDone() }, Modifier.fillMaxWidth(), enabled = rows.any { it.value != null })
        }
    }
}

/** Słupki rosną razem z głosem, więc widać, że mikrofon działa. */
@Composable
private fun Bars(level: () -> Float) {
    val loud by animateFloatAsState(level(), label = "głośność")
    Row(Modifier.fillMaxWidth().height(54.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        BARS.forEach { bar -> Box(Modifier.width(5.dp).height((8 + (bar - 8) * loud).dp).alpha(0.35f + 0.65f * bar / 48).background(App.colors.accent, CircleShape)) }
    }
}

private val BARS = listOf(14, 26, 40, 22, 48, 30, 44, 20, 34, 16)

@Composable
private fun Paused(problem: String?, onListen: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        IconButton(onListen, Modifier.size(54.dp).background(App.colors.accent, CircleShape)) { Icon(AppIcons.Microphone, "Mów dalej", Modifier.size(27.dp), Color.White) }
        Text(problem ?: "Dotknij mikrofonu, żeby mówić dalej.", Modifier.weight(1f), color = if (problem != null) App.colors.danger else App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun Problem(text: String) = Text(text, Modifier.padding(vertical = 8.dp), color = App.colors.danger, fontSize = 17.sp, lineHeight = 23.sp)

@Composable
private fun NoMicrophone(permission: AskedPermission) {
    val how = if (permission.refused) " W ustawieniach wybierz: Uprawnienia, Mikrofon, Zezwalaj." else ""
    Text("Aplikacja nie ma zgody na mikrofon. Nagrania nie zapisuje; mowę zamienia na tekst usługa z telefonu, zwykle Google.$how", color = App.colors.ink, fontSize = 17.sp, lineHeight = 23.sp)
    PillButton("Pozwól na mikrofon", permission.ask, Modifier.fillMaxWidth(), primary = false, minHeight = 48.dp)
}

@Composable
private fun Understood(row: VoiceRow) {
    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(20.dp)) { if (row.value != null) Icon(AppIcons.Check, contentDescription = null, Modifier.size(20.dp), CategoryLook.of(BuiltInCategories.INSURANCE).ink) }
        Column(Modifier.weight(1f)) {
            Text(row.label, color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
            if (row.note != null) Text(row.note, color = App.colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (row.value != null) {
            val text = buildAnnotatedString {
                append(row.value)
                if (row.unit.isNotEmpty()) withStyle(SpanStyle(color = App.colors.secondary, fontSize = 15.sp, letterSpacing = 0.em)) { append(" ${row.unit}") }
            }
            Text(text, color = App.colors.ink, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.03).em)
        }
    }
    HorizontalDivider(color = App.colors.line)
}
