package pl.autobudzet.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupList
import pl.autobudzet.app.drive.BackupManager
import pl.autobudzet.app.drive.DriveFile
import pl.autobudzet.app.drive.RestoreResult
import pl.autobudzet.app.ui.theme.App
import pl.autobudzet.app.ui.theme.PillButton
import pl.autobudzet.app.ui.theme.Question
import pl.autobudzet.core.BackupKind

sealed interface RestoreState {
    /** Trwa szukanie kopii albo odtwarzanie. */
    data class Working(val text: String) : RestoreState
    data object NeedsConsent : RestoreState
    data class Choose(val files: List<DriveFile>) : RestoreState

    /** W aplikacji są już wpisy, więc zastąpienie wymaga potwierdzenia. */
    data class Confirm(val file: DriveFile, val files: List<DriveFile>) : RestoreState
    data class Problem(val text: String) : RestoreState
    data object Done : RestoreState
}

class RestoreViewModel(private val backups: BackupManager, private val repository: EntryRepository) : ViewModel() {
    private val _state = MutableStateFlow<RestoreState>(RestoreState.Working("Szukam kopii na Dysku…"))
    val state: StateFlow<RestoreState> = _state

    init {
        load()
    }

    fun load() {
        _state.value = RestoreState.Working("Szukam kopii na Dysku…")
        viewModelScope.launch {
            _state.value = when (val list = backups.list()) {
                is BackupList.Ok -> if (list.files.isEmpty()) RestoreState.Problem("Na Dysku nie ma jeszcze żadnej kopii.") else RestoreState.Choose(list.files)
                BackupList.NeedsConsent -> RestoreState.NeedsConsent
                is BackupList.Failed -> RestoreState.Problem(list.reason)
            }
        }
    }

    fun pick(file: DriveFile) {
        val files = (_state.value as? RestoreState.Choose)?.files ?: return
        viewModelScope.launch {
            if (repository.entries.first().isEmpty()) restore(file) else _state.value = RestoreState.Confirm(file, files)
        }
    }

    fun confirm() {
        val file = (_state.value as? RestoreState.Confirm)?.file ?: return
        viewModelScope.launch { restore(file) }
    }

    fun cancel() {
        _state.value = RestoreState.Choose((_state.value as? RestoreState.Confirm)?.files ?: return)
    }

    private suspend fun restore(file: DriveFile) {
        _state.value = RestoreState.Working("Odtwarzam wpisy…")
        _state.value = when (val result = backups.restore(file.id)) {
            RestoreResult.Done -> RestoreState.Done
            RestoreResult.TooNew -> RestoreState.Problem("Ta kopia pochodzi z nowszej wersji. Zaktualizuj aplikację.")
            RestoreResult.Damaged -> RestoreState.Problem("Ta kopia jest uszkodzona. Wybierz inną. Twoje wpisy się nie zmieniły.")
            RestoreResult.NeedsConsent -> RestoreState.NeedsConsent
            is RestoreResult.Failed -> RestoreState.Problem(result.reason)
        }
    }
}

@Composable
fun RestoreScreen(model: RestoreViewModel, token: suspend () -> AuthResult, onBack: () -> Unit, onDone: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val connect = rememberDriveConsent(token, model::load)
    LaunchedEffect(state) { if (state == RestoreState.Done) onDone() }
    Column(Modifier.fillMaxSize().background(App.colors.background).safeDrawingPadding()) {
        ScreenTitle("Odtwórz z kopii", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp),
        ) {
            when (val now = state) {
                is RestoreState.Working -> Message(now.text)
                RestoreState.NeedsConsent -> {
                    Message("Połącz aplikację z kontem Google, na którym są kopie.")
                    PillButton("Połącz z Dyskiem", connect, Modifier.fillMaxWidth())
                }
                is RestoreState.Problem -> {
                    Message(now.text)
                    PillButton("Odśwież", model::load, Modifier.fillMaxWidth(), primary = false)
                }
                is RestoreState.Choose -> Files(now.files, model::pick)
                is RestoreState.Confirm -> Files(now.files) {}
                RestoreState.Done -> Unit
            }
        }
    }
    (state as? RestoreState.Confirm)?.let {
        Question(
            "Zastąpić obecne wpisy?",
            "Wszystko, co jest teraz w aplikacji, zniknie, a wróci stan z kopii: ${moment(it.file.createdAt)}.",
            "Zastąp", "Anuluj", model::confirm, model::cancel,
        )
    }
}

@Composable
private fun Files(files: List<DriveFile>, onPick: (DriveFile) -> Unit) {
    Message("Wybierz kopię. Najnowsza jest na górze.")
    Column {
        files.forEach { file ->
            Column(
                Modifier.fillMaxWidth().clickable { onPick(file) }.heightIn(min = 68.dp).padding(vertical = 12.dp), Arrangement.spacedBy(3.dp),
            ) {
                Text(moment(file.createdAt), color = App.colors.ink, fontSize = 22.sp)
                if (file.kind == BackupKind.AKTUALIZACJA) Text("Przed aktualizacją", color = App.colors.secondary, fontSize = 14.sp)
            }
            HorizontalDivider(color = App.colors.line)
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = App.colors.secondary, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal)
