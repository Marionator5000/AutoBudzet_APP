package pl.autobudzet.app.drive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.BackupKind

/** [message] opisuje stan danych oznaczony [after]; po nowej zmianie albo kopii przestaje być prawdą. */
data class BackupRun(val busy: Boolean = false, val message: String? = null, val after: Int? = null)

/** Kopia na żądanie. Działa niezależnie od ekranu, więc wyjście z „Więcej” jej nie przerywa. */
class BackupRunner(private val backups: BackupManager, private val settings: SettingsStore, private val scope: CoroutineScope, private val note: (Throwable) -> Unit = {}) {
    private val _state = MutableStateFlow(BackupRun())
    val state: StateFlow<BackupRun> = _state

    fun start() {
        if (_state.value.busy) return
        _state.value = BackupRun(busy = true)
        scope.launch {
            val message = try {
                when (val result = backups.backup(BackupKind.DZIENNA, force = true)) {
                    BackupResult.Done -> "Kopia gotowa."
                    BackupResult.UpToDate -> "Nic się nie zmieniło, kopia jest aktualna."
                    BackupResult.NothingToDo -> "Nie ma jeszcze czego kopiować."
                    BackupResult.NeedsConsent -> "Połącz aplikację z Dyskiem Google, żeby robić kopie."
                    is BackupResult.Failed -> result.reason
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(e)
                unexpected(e)
            }
            _state.value = BackupRun(message = message, after = settings.dataStamp)
        }
    }
}
