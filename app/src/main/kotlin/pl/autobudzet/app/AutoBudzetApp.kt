package pl.autobudzet.app

import android.app.Application
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.update.ReleaseChecker
import pl.autobudzet.app.update.UpdateInstaller
import pl.autobudzet.app.update.UpdateViewModel

/** Jedyne miejsce, w którym części aplikacji są ze sobą łączone. */
open class AutoBudzetApp : Application() {
    val http by lazy { OkHttpClient() }
    val settings by lazy { SettingsStore(this) }
    val repository by lazy { EntryRepository(AppDatabase.open(this), settings) }

    open fun updateViewModel(): UpdateViewModel {
        val checker = ReleaseChecker(http, "https://api.github.com/".toHttpUrl())
        return UpdateViewModel(
            check = { checker.check(BuildConfig.VERSION_CODE) },
            download = { checker.download(it, cacheDir) },
            installer = UpdateInstaller(this),
            settings = settings,
        )
    }
}
