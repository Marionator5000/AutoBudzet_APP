package pl.autobudzet.app

import android.app.Application
import android.content.Context
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import pl.autobudzet.app.crash.CrashLog
import pl.autobudzet.app.daily.DailyCheck
import pl.autobudzet.app.daily.DailyWorker
import pl.autobudzet.app.daily.Notifications
import pl.autobudzet.app.daily.ReminderAlarm
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.EntryTrash
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupManager
import pl.autobudzet.app.drive.BackupRunner
import pl.autobudzet.app.drive.BackupWorker
import pl.autobudzet.app.drive.DriveAuth
import pl.autobudzet.app.drive.googleDrive
import pl.autobudzet.app.ui.scan.PhoneCamera
import pl.autobudzet.app.ui.scan.TextCamera
import pl.autobudzet.app.ui.voice.PhoneSpeech
import pl.autobudzet.app.ui.voice.Speech
import pl.autobudzet.app.update.ReleaseChecker
import pl.autobudzet.app.update.UpdateInstaller
import pl.autobudzet.app.update.UpdateViewModel
import pl.autobudzet.core.BackupKind

/** Jedyne miejsce, w którym części aplikacji są ze sobą łączone. */
open class AutoBudzetApp : Application() {
    val http by lazy { OkHttpClient() }
    val settings by lazy { SettingsStore(this) }
    val repository by lazy { EntryRepository(openDatabase(), settings) }
    val background = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> crashes.note(e) })
    val trash by lazy { EntryTrash(repository, background) }
    val backupRunner by lazy { BackupRunner(backups, settings, background, crashes::note) }

    /** Czy na ekranie jest formularz albo import, którego aktualizacja nie może przerwać. */
    val formOpen = MutableStateFlow(false)
    val backups by lazy { createBackups() }
    val dailyCheck by lazy { DailyCheck(repository, settings, Notifications(this)::show, ::wakeAt) }

    open val camera: TextCamera = PhoneCamera
    open val speech: Speech = PhoneSpeech

    /** Ekran wskazany przez dotknięte powiadomienie. */
    val openFromNotification = MutableStateFlow<String?>(null)
    private val driveAuth by lazy { DriveAuth(this, crashes::note) }
    val crashes by lazy { CrashLog(this) }

    /** Najwcześniejsza chwila, w której da się coś zapisać: przed startem prac w tle. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        watchCrashes()
    }

    protected open fun watchCrashes() = crashes.install()

    override fun onCreate() {
        super.onCreate()
        // Gdy zawodzi samo umawianie prac, ekran awaryjny i tak się otworzy
        if (!crashes.isLooping()) scheduleWork()
    }

    protected open fun scheduleWork() {
        BackupWorker.schedule(this)
        DailyWorker.schedule(this)
        watchReminders()
    }

    /** Nowy, poprawiony, usunięty albo odtworzony termin od razu przestawia budzik, tak samo jak auto, które staje się dawne albo wraca. */
    internal fun watchReminders() {
        background.launch { combine(repository.allReminders, repository.cars) { reminders, cars -> reminders to cars }.distinctUntilChanged().collect { checkReminders() } }
    }

    protected open fun wakeAt(at: LocalDateTime?) = ReminderAlarm(this).set(at)

    /** Przypomina o tym, na co przyszła pora, i umawia następny raz. Błąd nie może wyłączyć aplikacji; sprawdzi przy następnej okazji. */
    suspend fun checkReminders() {
        try {
            dailyCheck.runIfDue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            crashes.note(e)
        }
    }

    open suspend fun driveToken(): AuthResult = driveAuth.token()

    protected open fun createBackups(): BackupManager {
        return BackupManager(::driveToken, driveAuth::forget, googleDrive(http), repository, settings, filesDir, BuildConfig.VERSION_CODE, note = crashes::note)
    }

    protected open fun openDatabase(): AppDatabase = AppDatabase.open(this)

    open fun updateViewModel(): UpdateViewModel {
        val checker = ReleaseChecker(http, "https://api.github.com/".toHttpUrl())
        return UpdateViewModel(
            check = { checker.check(BuildConfig.VERSION_CODE) },
            backup = { backups.backup(BackupKind.AKTUALIZACJA, force = true) },
            download = { checker.download(it, cacheDir) },
            waitForForm = { formOpen.first { open -> !open } },
            installer = UpdateInstaller(this),
            settings = settings, note = crashes::note,
        )
    }
}
