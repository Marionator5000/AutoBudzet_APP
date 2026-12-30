package pl.autobudzet.app.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.io.IOException

/** Uszkodzony plik bazy Android po prostu kasuje. Tu najpierw odkłada się jego kopię, żeby dało się z niej coś odzyskać i powiedzieć, co się stało. */
internal object KeepDamaged : SupportSQLiteOpenHelper.Factory {
    private const val PREFIX = "uszkodzona-"
    private const val KEPT = 3

    /** Czy od ostatniego uszkodzenia bazy nie ma jeszcze żadnego auta. */
    fun happened(context: Context, settings: SettingsStore): Boolean = newest(context)?.let { it != settings.settledDamage } == true

    /** Auto znowu jest, więc o uszkodzeniu nie trzeba już mówić; plik zostaje. */
    fun settle(context: Context, settings: SettingsStore) {
        newest(context)?.let { if (it != settings.settledDamage) settings.settledDamage = it }
    }

    private fun newest(context: Context): String? = damaged(context.getDatabasePath("x").parentFile).lastOrNull()?.name

    private fun damaged(folder: File?) = folder?.listFiles { file -> file.name.startsWith(PREFIX) && file.name.endsWith(".db") }.orEmpty().sortedBy { it.name }

    /** Razem z dziennikiem ostatnich zmian, które mogły jeszcze nie trafić do samego pliku. */
    private fun keep(file: File) {
        damaged(file.parentFile).dropLast(KEPT - 1).forEach { old -> old.delete(); File(old.path + "-wal").delete() }
        val copy = File(file.parentFile, PREFIX + System.currentTimeMillis() + ".db")
        try {
            file.copyTo(copy, overwrite = true)
            File(file.path + "-wal").takeIf { it.exists() }?.copyTo(File(copy.path + "-wal"), overwrite = true)
        } catch (_: IOException) {
            // Brak miejsca; reszta idzie jak dotąd
        }
    }

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val room = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) {
                db.path?.let(::File)?.takeIf { it.exists() }?.let { file ->
                    keep(file)
                }
                room.onCorruption(db)
            }
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context).name(configuration.name).callback(callback)
                .noBackupDirectory(configuration.useNoBackupDirectory).allowDataLossOnRecovery(configuration.allowDataLossOnRecovery).build(),
        )
    }
}
