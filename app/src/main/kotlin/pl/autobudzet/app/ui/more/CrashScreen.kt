package pl.autobudzet.app.ui.more

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import pl.autobudzet.app.crash.Crash
import pl.autobudzet.app.crash.CrashLog
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.MARGIN
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.open
import pl.autobudzet.core.Dates

/** Wiadomość po wyłączeniu przez błąd; znika po obejrzeniu opisu albo ukryciu. */
@Composable
fun CrashBanner(crash: Crash, onOpen: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val at = Dates.moment(LocalDateTime.ofInstant(crash.at, ZoneId.systemDefault()), LocalDate.now())
    Banner("Aplikacja wyłączyła się przez błąd", "Ostatnio: $at. Zobacz, co zapisał o tym telefon; z tym opisem łatwiej znaleźć przyczynę.", modifier) {
        PillButton("Pokaż opis", onOpen, Modifier.fillMaxWidth(), minHeight = 52.dp)
        PillButton("Ukryj", onHide, Modifier.fillMaxWidth(), primary = false, minHeight = 52.dp)
    }
}

@Composable
fun CrashScreen(crashes: CrashLog, onBack: () -> Unit) {
    val context = LocalContext.current
    val report by produceState<String?>(null) { value = crashes.report() }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { crashes.markSeen() }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Opis błędów", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN), Arrangement.spacedBy(14.dp)) {
            Text(
                "Skopiuj opis i wklej go w rozmowie, w której powstaje aplikacja. Nic nie wysyła się samo. " +
                    "To zapis techniczny, ale przejrzyj go wcześniej, bo może zawierać fragment tego, co wpisano.",
                color = App.colors.secondary, fontSize = 16.sp, lineHeight = 23.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (copied) "Skopiowano" else "Skopiuj", { report?.let { context.copyReport(it); copied = true } }, Modifier.weight(1f), enabled = report != null, minHeight = 52.dp)
                PillButton("Udostępnij", { report?.let(context::shareReport) }, Modifier.weight(1f), primary = false, enabled = report != null, minHeight = 52.dp)
            }
            Text(report ?: "Wczytuję…", Modifier.padding(bottom = 24.dp), color = App.colors.ink, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

fun Context.copyReport(text: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Opis błędów AutoBudżetu", text))

private fun Context.shareReport(text: String) =
    open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
