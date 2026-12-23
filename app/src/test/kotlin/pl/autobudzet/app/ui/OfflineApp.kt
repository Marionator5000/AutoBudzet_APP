package pl.autobudzet.app.ui

import androidx.room.Room
import pl.autobudzet.app.AutoBudzetApp
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.update.ApkInstaller
import pl.autobudzet.app.update.CheckResult
import pl.autobudzet.app.update.Release
import pl.autobudzet.app.update.UpdateViewModel
import java.io.File

/** Aplikacja do testów ekranów: nigdy nie łączy się z internetem. */
class OfflineApp : AutoBudzetApp() {
    override fun openDatabase(): AppDatabase =
        Room.inMemoryDatabaseBuilder(this, AppDatabase::class.java).addCallback(AppDatabase.SEED).allowMainThreadQueries().build()

    override fun updateViewModel() = UpdateViewModel(
        check = { CheckResult.Newer(Release(12, "- Historia wpisów\n- Dodawanie tankowania", "", "")) },
        download = { null },
        installer = object : ApkInstaller {
            override fun isAllowed() = true
            override suspend fun install(apk: File): String? = null
        },
        settings = settings,
    )
}
