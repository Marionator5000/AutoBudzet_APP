package pl.autobudzet.app.data

import android.content.Context
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.autobudzet.core.Car

/** Drobne informacje spoza bazy: co czeka na kopię i kiedy ostatnio coś sprawdzano. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ustawienia", Context.MODE_PRIVATE)
    private val version = MutableStateFlow(0)

    /** Zmienia się przy każdym zapisie; ekrany odświeżają wtedy informacje o kopii. */
    val changes: StateFlow<Int> = version

    /** Zmienia się po każdej zmianie danych i po każdej kopii dowolnego auta. */
    @Volatile var dataStamp = 0
        private set

    /** Auto pokazywane na ekranach. Zero, dopóki nikt nie wybrał. */
    var selectedCar: Long
        get() = prefs.getLong(CAR, 0)
        set(value) = write { putLong(CAR, value) }

    /** Stan kopii jednego auta; [uid] to [Car.uid]. */
    fun of(uid: String) = CarSettings(uid)

    var driveNeedsConsent: Boolean
        get() = prefs.getBoolean(CONSENT, false)
        set(value) = write { putBoolean(CONSENT, value) }

    var lastUpdateCheck: Instant?
        get() = instant(UPDATE)
        set(value) = write { putLong(UPDATE, value?.toEpochMilli() ?: 0) }

    /** Dzień ostatniego sprawdzenia terminów. */
    var lastDailyCheck: LocalDate?
        get() = prefs.getString(DAILY, null)?.let(LocalDate::parse)
        set(value) = write { putString(DAILY, value?.toString()) }

    /** Nazwa odłożonego uszkodzonego pliku, po którym aplikacja ma już znowu auto. */
    var settledDamage: String?
        get() = prefs.getString(DAMAGE, null)
        set(value) = write { putString(DAMAGE, value) }

    inner class CarSettings internal constructor(private val uid: String) {
        /** Kiedy powstała najstarsza zmiana, której nie ma w kopii. Null, gdy kopia jest aktualna. */
        val dirtySince: Instant? get() = instant(key(DIRTY))
        val lastBackupAt: Instant? get() = instant(key(BACKUP))

        /** Numer ostatniej zmiany danych. */
        val changeId: Long get() = prefs.getLong(key(CHANGE), 0)

        /** Czy zaproponować dokładniejsze kategorie; po aktualizacji, imporcie starego pliku i odtworzeniu kopii. */
        var reviewCategories: Boolean
            get() = prefs.getBoolean(key(REVIEW), uid == Car.FIRST)
            set(value) = write { putBoolean(key(REVIEW), value) }

        fun markChanged(at: Instant) = synchronized(this@SettingsStore) {
            dataStamp++
            write(now = true) {
                putLong(key(CHANGE), changeId + 1)
                if (dirtySince == null) putLong(key(DIRTY), at.toEpochMilli())
            }
        }

        /** [seenChangeId] to numer zmiany z chwili robienia kopii; nowsze zmiany dalej czekają na następną. */
        fun markBackedUp(seenChangeId: Long, at: Instant) = synchronized(this@SettingsStore) {
            dataStamp++
            write(now = true) {
                putLong(key(BACKUP), at.toEpochMilli())
                if (changeId == seenChangeId) remove(key(DIRTY)) else putLong(key(DIRTY), at.toEpochMilli())
            }
        }

        /** Pierwsze auto zachowuje nazwy sprzed obsługi kilku aut, więc aktualizacja nie gubi stanu jego kopii. */
        private fun key(name: String) = if (uid == Car.FIRST) name else "$name/$uid"
    }

    private fun instant(key: String): Instant? = prefs.getLong(key, 0).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    /** [now] czeka na zapis na dysku, więc nie dla głównego wątku; zwykłe ustawienie może trafić tam chwilę później. */
    private fun write(now: Boolean = false, change: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit(commit = now, action = change)
        version.value++
    }

    private companion object {
        const val CAR = "wybrane-auto"
        const val DIRTY = "zmiany-od"
        const val BACKUP = "ostatnia-kopia"
        const val REVIEW = "nowe-kategorie"
        const val DAILY = "sprawdzenie-terminow"
        const val CHANGE = "numer-zmiany"
        const val CONSENT = "dysk-wymaga-zgody"
        const val UPDATE = "ostatnie-sprawdzenie-wersji"
        const val DAMAGE = "zalatwione-uszkodzenie"
    }
}
