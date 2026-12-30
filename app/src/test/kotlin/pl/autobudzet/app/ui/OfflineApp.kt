package pl.autobudzet.app.ui

import androidx.room.Room
import java.io.File
import java.time.Instant
import okhttp3.OkHttpClient
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.drive.AuthResult
import pl.autobudzet.app.drive.BackupManager
import pl.autobudzet.app.drive.DriveApi
import pl.autobudzet.app.drive.FakeDrive
import pl.autobudzet.app.ui.scan.FakeCamera
import pl.autobudzet.app.ui.voice.FakeSpeech
import pl.autobudzet.app.update.ApkInstaller
import pl.autobudzet.app.update.CheckResult
import pl.autobudzet.app.update.UpdateViewModel
import pl.autobudzet.core.BackupKind

/** Aplikacja do testów ekranów: Dysk i GitHub są w pamięci. */
class OfflineApp : AutoBudzetApp() {
    val drive = FakeDrive()
    override val camera = FakeCamera()
    override val speech = FakeSpeech()
    var release: CheckResult = CheckResult.UpToDate

    override fun scheduleWork() = Unit

    // Obsługa błędów jest wspólna dla wszystkich testów w tym samym procesie
    override fun watchCrashes() = Unit

    /** Do wywołania błędu bazy, na przykład wyzwalaczem. */
    lateinit var database: AppDatabase

    override fun openDatabase(): AppDatabase =
        Room.inMemoryDatabaseBuilder(this, AppDatabase::class.java).addCallback(AppDatabase.SEED).allowMainThreadQueries().build().also { database = it }

    var token: () -> AuthResult = { AuthResult.Token("token") }
    override suspend fun driveToken(): AuthResult = token()

    override fun createBackups(): BackupManager {
        drive.server.start()
        drive.now = Instant.now()
        return BackupManager({ driveToken() }, {}, DriveApi(OkHttpClient(), drive.server.url("/")), repository, settings, filesDir, 4)
    }

    override fun updateViewModel() = UpdateViewModel(
        check = { release }, backup = { backups.backup(BackupKind.AKTUALIZACJA, force = true) }, download = { null }, waitForForm = {},
        installer = object : ApkInstaller {
            override fun isAllowed() = true
            override suspend fun install(apk: File): String? = null
        },
        settings = settings,
    )
}
