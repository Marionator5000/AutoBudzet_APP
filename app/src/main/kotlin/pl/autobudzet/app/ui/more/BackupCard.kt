package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupManager
import pl.autobudzet.app.drive.BackupResult
import pl.autobudzet.app.drive.DriveApi
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.Dates
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class BackupUiState(val last: Instant? = null, val needsConsent: Boolean = false, val busy: Boolean = false, val message: String? = null)

class BackupViewModel(
    private val backups: BackupManager,
    private val settings: SettingsStore,
    val token: suspend () -> AuthResult,
) : ViewModel() {
    private val busy = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<BackupUiState> = combine(settings.changes, busy, message) { _, busy, message ->
        BackupUiState(settings.lastBackupAt, settings.driveNeedsConsent, busy, message)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BackupUiState(settings.lastBackupAt, settings.driveNeedsConsent))

    fun backUpNow() {
        if (busy.value) return
        busy.value = true
        message.value = null
        viewModelScope.launch {
            message.value = when (val result = backups.backup(BackupKind.DZIENNA, force = true)) {
                BackupResult.Done -> "Kopia gotowa."
                BackupResult.UpToDate -> "Nic się nie zmieniło, kopia jest aktualna."
                BackupResult.NothingToDo -> "Nie ma jeszcze wpisów do skopiowania."
                BackupResult.NeedsConsent -> "Połącz aplikację z Dyskiem Google, żeby robić kopie."
                is BackupResult.Failed -> result.reason
            }
            busy.value = false
        }
    }
}

fun moment(at: Instant): String = Dates.moment(LocalDateTime.ofInstant(at, ZoneId.systemDefault()), LocalDate.now())

@Composable
fun BackupCard(model: BackupViewModel, onRestore: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val connect = rememberDriveConsent(model.token, model::backUpNow)
    Column(
        Modifier.fillMaxWidth().background(App.colors.surface, RoundedCornerShape(24.dp)).padding(18.dp), Arrangement.spacedBy(8.dp),
    ) {
        Text("Ostatnia kopia na Dysku", color = App.colors.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        BigNumber(state.last?.let(::moment) ?: "jeszcze nie ma", size = 40)
        Text(
            state.message ?: "Codziennie w folderze ${DriveApi.FOLDER}, gdy coś się zmieni.",
            Modifier.padding(bottom = 6.dp), color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp,
        )
        PillButton(
            when {
                state.busy -> "Robię kopię…"
                state.needsConsent -> "Połącz z Dyskiem"
                else -> "Zrób kopię teraz"
            },
            if (state.needsConsent) connect else model::backUpNow,
            Modifier.fillMaxWidth(), enabled = !state.busy, minHeight = 52.dp,
        )
        PillButton("Odtwórz z kopii", onRestore, Modifier.fillMaxWidth(), primary = false, enabled = !state.busy, minHeight = 52.dp)
    }
}
