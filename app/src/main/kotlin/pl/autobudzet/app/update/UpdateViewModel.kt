package pl.autobudzet.app.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.BackupResult
import java.io.File
import java.time.Instant

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object CheckFailed : UpdateState
    data class Available(val release: Release) : UpdateState
    data class NeedsPermission(val release: Release) : UpdateState
    data class BackingUp(val release: Release) : UpdateState

    /** Aktualizacja czeka na decyzję: ponowić kopię czy iść dalej bez niej. */
    data class BackupFailed(val release: Release, val reason: String) : UpdateState
    data class Downloading(val release: Release) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val release: Release, val reason: String) : UpdateState
}

interface ApkInstaller {
    /** Czy telefon pozwala tej aplikacji instalować pliki. */
    fun isAllowed(): Boolean

    /** Zwraca powód niepowodzenia. Po udanej instalacji system zamyka aplikację. */
    suspend fun install(apk: File): String?
}

class UpdateViewModel(
    private val check: suspend () -> CheckResult,
    private val backup: suspend () -> BackupResult,
    private val download: suspend (Release) -> File?,
    private val waitForForm: suspend () -> Unit,
    private val installer: ApkInstaller,
    private val settings: SettingsStore,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    /** Przy starcie aplikacji. Niepowodzenia pomija milczeniem. */
    fun checkIfDue() {
        if (_state.value != UpdateState.Idle || !isUpdateCheckDue(settings.lastUpdateCheck, now())) return
        check { UpdateState.Idle }
    }

    fun checkNow() {
        if (isBusy()) return
        check { result -> if (result == CheckResult.UpToDate) UpdateState.UpToDate else UpdateState.CheckFailed }
    }

    /** Kopia, pobranie i instalacja po jednym dotknięciu. */
    fun update() = update(withBackup = true)

    fun updateWithoutBackup() = update(withBackup = false)

    private fun update(withBackup: Boolean) {
        val release = when (val state = _state.value) {
            is UpdateState.Available -> state.release
            is UpdateState.NeedsPermission -> state.release
            is UpdateState.BackupFailed -> state.release
            is UpdateState.Failed -> state.release
            else -> return
        }
        if (!installer.isAllowed()) {
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        _state.value = if (withBackup) UpdateState.BackingUp(release) else UpdateState.Downloading(release)
        viewModelScope.launch {
            if (withBackup) {
                val problem = when (val result = backup()) {
                    BackupResult.Done, BackupResult.UpToDate, BackupResult.NothingToDo -> null
                    BackupResult.NeedsConsent -> "Dysk Google nie jest połączony."
                    is BackupResult.Failed -> result.reason
                }
                if (problem != null) {
                    _state.value = UpdateState.BackupFailed(release, problem)
                    return@launch
                }
                _state.value = UpdateState.Downloading(release)
            }
            val apk = download(release)
            if (apk == null) {
                _state.value = UpdateState.Failed(release, "Nie udało się pobrać aktualizacji. Sprawdź internet.")
                return@launch
            }
            // Instalacja zamyka aplikację, więc nie może przerwać wpisywania
            waitForForm()
            _state.value = UpdateState.Installing(release)
            installer.install(apk)?.let { _state.value = UpdateState.Failed(release, it) }
        }
    }

    /** Po powrocie z ustawień telefonu. */
    fun permissionMayHaveChanged() {
        if (_state.value is UpdateState.NeedsPermission && installer.isAllowed()) update()
    }

    private fun check(otherwise: (CheckResult) -> UpdateState) {
        _state.value = UpdateState.Checking
        viewModelScope.launch {
            val result = check()
            // Znalezionej wersji nie zapisuje jako sprawdzenia, żeby pasek wracał przy każdym starcie
            if (result == CheckResult.UpToDate) settings.lastUpdateCheck = now()
            _state.value = if (result is CheckResult.Newer) UpdateState.Available(result.release) else otherwise(result)
        }
    }

    private fun isBusy() = when (_state.value) {
        UpdateState.Checking, is UpdateState.BackingUp, is UpdateState.Downloading, is UpdateState.Installing -> true
        else -> false
    }
}
