package pl.autobudzet.app.ui.start

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.autobudzet.app.BuildConfig
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.DriveAuth
import pl.autobudzet.app.drive.DriveException
import pl.autobudzet.app.drive.DriveProbe
import pl.autobudzet.app.drive.checkDrive
import pl.autobudzet.app.drive.googleDrive
import pl.autobudzet.app.ui.more.UpdateBanner
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.update.UpdateState
import pl.autobudzet.app.update.UpdateViewModel
import pl.autobudzet.core.BackupKind
import java.time.LocalDateTime

/** Jedyny ekran wersji 0.001: sprawdza połączenie z Dyskiem, zanim powstanie reszta aplikacji. */
@Composable
fun DriveProbeScreen(updates: UpdateViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { DriveAuth(context) }
    val drive = remember { googleDrive() }
    val probe = remember { DriveProbe(context.applicationContext) }
    val log by probe.log.collectAsState()
    val update by updates.state.collectAsState()
    var busy by remember { mutableStateOf(false) }

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }

    suspend fun check() {
        val result = checkDrive(auth::token, drive)
        probe.add("połączenie", result)
        if (result.startsWith("OK")) probe.checkDaily()
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { work { check() } }

    Column(
        Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text("AutoBudżet ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineMedium)
        UpdateBanner(updates)
        Text("Wersja próbna. Sprawdza tylko, czy kopia na Dysku Google będzie działać. Zostaw ją zainstalowaną na 8 dni.")
        val wide = Modifier.fillMaxWidth()
        PillButton("1. Połącz z Dyskiem", {
            work {
                val result = auth.token()
                val intent = (result as? AuthResult.NeedsConsent)?.intent
                if (intent != null) consent.launch(IntentSenderRequest.Builder(intent.intentSender).build()) else check()
            }
        }, wide, enabled = !busy)
        PillButton("2. Wyślij próbny plik", {
            work {
                val result = when (val token = auth.token()) {
                    is AuthResult.Token -> try {
                        val text = """{"proba":"AutoBudżet ${BuildConfig.VERSION_NAME}","kiedy":"${LocalDateTime.now()}"}"""
                        "OK, zapisano ${drive.upload(token.value, "proba.json", BackupKind.DZIENNA, text.toByteArray()).name}"
                    } catch (e: DriveException) {
                        "BŁĄD: ${e.message}"
                    }
                    is AuthResult.NeedsConsent -> "BŁĄD: najpierw połącz z Dyskiem"
                    is AuthResult.Failed -> "BŁĄD: ${token.reason}"
                }
                probe.add("wysyłanie", result)
            }
        }, wide, primary = false, enabled = !busy)
        PillButton("3. Sprawdź połączenie w tle", probe::checkInBackgroundNow, wide, primary = false)
        PillButton("Sprawdź aktualizacje", updates::checkNow, wide, primary = false)
        when (update) {
            UpdateState.Checking -> Text("Sprawdzam…")
            UpdateState.UpToDate -> Text("Masz najnowszą wersję.")
            UpdateState.CheckFailed -> Text("Nie udało się sprawdzić. Sprawdź internet.")
            else -> Unit
        }
        Text("Dziennik", style = MaterialTheme.typography.titleMedium)
        if (log.isEmpty()) Text("Jeszcze pusto.")
        log.forEach { Text(it) }
    }
}
