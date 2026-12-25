package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupRunner
import pl.autobudzet.app.drive.DriveApi
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.AppIcons
import pl.autobudzet.app.ui.theme.AppShape
import pl.autobudzet.app.ui.theme.BigNumber
import pl.autobudzet.app.ui.theme.CARD_PADDING
import pl.autobudzet.app.ui.theme.CategoryLook
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.RoundIcon
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Dates

/** [last] dotyczy wybranego auta, a przycisk robi kopię wszystkich [cars]. */
data class BackupUiState(
    val last: Instant? = null, val needsConsent: Boolean = false, val busy: Boolean = false, val message: String? = null, val cars: Int = 1,
)

class BackupViewModel(private val runner: BackupRunner, repository: EntryRepository, settings: SettingsStore, val token: suspend () -> AuthResult) : ViewModel() {
    /** Null, dopóki baza nie odpowie. */
    val state: StateFlow<BackupUiState?> = combine(settings.changes, runner.state, repository.car, repository.cars) { _, run, car, cars ->
        BackupUiState(
            car?.let { settings.of(it.uid).lastBackupAt }, settings.driveNeedsConsent, run.busy, run.message.takeIf { run.after == settings.dataStamp }, cars.size,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun backUpNow() = runner.start()
}

fun moment(at: Instant): String = Dates.moment(LocalDateTime.ofInstant(at, ZoneId.systemDefault()), LocalDate.now())

@Composable
fun BackupCard(model: BackupViewModel, onRestore: () -> Unit) {
    val state = model.state.collectAsStateWithLifecycle().value ?: BackupUiState(busy = true)
    val connect = rememberDriveConsent(model.token, model::backUpNow)
    Column(
        Modifier.fillMaxWidth().background(App.colors.card, AppShape).padding(CARD_PADDING), Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(AppIcons.Cloud, CategoryLook.of(BuiltInCategories.UPKEEP))
            Column(Modifier.weight(1f)) {
                Text("Kopia na Dysku", color = App.colors.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                BigNumber(state.last?.let(::moment) ?: "jeszcze nie ma", size = 30)
            }
        }
        val text = state.message ?: when {
            state.cars > 1 -> "Każde auto ma na Dysku własny folder. „Zrób teraz” robi kopię wszystkich."
            state.last == null -> "Codziennie w folderze ${DriveApi.FOLDER}, gdy coś się zmieni."
            else -> null
        }
        if (text != null) Text(text, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 21.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val label = if (state.busy) "Robię…" else if (state.needsConsent) "Połącz" else "Zrób teraz"
            PillButton(label, if (state.needsConsent) connect else model::backUpNow, Modifier.weight(1f), enabled = !state.busy, minHeight = 48.dp)
            PillButton("Odtwórz", onRestore, Modifier.weight(1f), primary = false, enabled = !state.busy, minHeight = 48.dp)
        }
    }
}
