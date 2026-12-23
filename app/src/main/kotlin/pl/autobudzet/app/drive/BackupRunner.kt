package pl.autobudzet.app.drive

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.BackupKind

/** [message] opisuje stan [after]; po nowej zmianie albo kopii przestaje być prawdą. */
data class BackupRun(val busy: Boolean = false, val message: String? = null, val after: Any? = null)

/** Zmienia się po każdej zmianie wpisów i po każdej kopii. */
val SettingsStore.backupStamp: Any get() = changeId to lastBackupAt

/** Kopia na żądanie. Działa niezależnie od ekranu, więc wyjście z „Więcej” jej nie przerywa. */
class BackupRunner(private val backups: BackupManager, private val settings: SettingsStore, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(BackupRun())
    val state: StateFlow<BackupRun> = _state

    fun start() {
        if (_state.value.busy) return
        _state.value = BackupRun(busy = true)
        scope.launch {
            val message = when (val result = backups.backup(BackupKind.DZIENNA, force = true)) {
                BackupResult.Done -> "Kopia gotowa."
                BackupResult.UpToDate -> "Nic się nie zmieniło, kopia jest aktualna."
                BackupResult.NothingToDo -> "Nie ma jeszcze wpisów do skopiowania."
                BackupResult.NeedsConsent -> "Połącz aplikację z Dyskiem Google, żeby robić kopie."
                is BackupResult.Failed -> result.reason
            }
            _state.value = BackupRun(message = message, after = settings.backupStamp)
        }
    }
}
