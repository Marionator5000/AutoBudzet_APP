package pl.autobudzet.app.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.BackupResult
import pl.autobudzet.app.drive.unexpected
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
    /** Dostaje błędy, których nikt nie przewidział; kończą aktualizację, a nie aplikację. */
    private val note: (Throwable) -> Unit = {},
) : ViewModel() {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var attempt: Job? = null

    /** Przy starcie aplikacji. Niepowodzenia pomija milczeniem. */
    fun checkIfDue() {
        if (_state.value !in settled || !isUpdateCheckDue(settings.lastUpdateCheck, now())) return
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
        // Porzucona próba dalej słucha odpowiedzi systemu
        attempt?.cancel()
        attempt = viewModelScope.launch {
            try {
                run(release, withBackup)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(e)
                // Zawodna kopia nie może na zawsze zamknąć drogi do nowej wersji
                _state.value = if (_state.value is UpdateState.BackingUp) UpdateState.BackupFailed(release, unexpected(e)) else UpdateState.Failed(release, unexpected(e))
            }
        }
    }

    private suspend fun run(release: Release, withBackup: Boolean) {
        if (withBackup) {
            val problem = when (val result = backup()) {
                BackupResult.Done, BackupResult.UpToDate, BackupResult.NothingToDo -> null
                BackupResult.NeedsConsent -> "Dysk Google nie jest połączony."
                is BackupResult.Failed -> result.reason
            }
            if (problem != null) {
                _state.value = UpdateState.BackupFailed(release, problem)
                return
            }
            _state.value = UpdateState.Downloading(release)
        }
        val apk = download(release)
        if (apk == null) {
            _state.value = UpdateState.Failed(release, "Nie udało się pobrać aktualizacji. Sprawdź internet.")
            return
        }
        // Instalacja zamyka aplikację, więc nie może przerwać wpisywania
        waitForForm()
        _state.value = UpdateState.Installing(release)
        installer.install(apk)?.let { _state.value = UpdateState.Failed(release, it) }
    }

    /** Przy każdym powrocie do aplikacji: z ustawień, z pytania systemu albo po prostu po przerwie. */
    fun returned() {
        when (val state = _state.value) {
            is UpdateState.NeedsPermission -> if (installer.isAllowed()) update()
            // Po zgodzie system zamyka aplikację w kilkanaście sekund; jeśli tego nie zrobił, pytanie zostało porzucone
            is UpdateState.Installing -> viewModelScope.launch {
                delay(60_000)
                if (_state.value == state) _state.value = UpdateState.Failed(state.release, "Instalacja nie ruszyła. Spróbuj ponownie.")
            }
            else -> checkIfDue()
        }
    }

    private fun check(otherwise: (CheckResult) -> UpdateState) {
        _state.value = UpdateState.Checking
        viewModelScope.launch {
            val result = try {
                check()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(e)
                CheckResult.Failed
            }
            // Znalezionej wersji nie zapisuje jako sprawdzenia, żeby pasek wracał przy każdym starcie
            if (result == CheckResult.UpToDate) settings.lastUpdateCheck = now()
            _state.value = if (result is CheckResult.Newer) UpdateState.Available(result.release) else otherwise(result)
        }
    }

    private val settled = setOf(UpdateState.Idle, UpdateState.UpToDate, UpdateState.CheckFailed)

    private fun isBusy() = when (_state.value) {
        UpdateState.Checking, is UpdateState.BackingUp, is UpdateState.Downloading, is UpdateState.Installing -> true
        else -> false
    }
}
