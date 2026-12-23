package pl.autobudzet.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate

/** Kolory aplikacji: stałe albo takie jak w całym telefonie. */
enum class Look(val label: String) { LIGHT("Jasny"), DARK("Ciemny"), SYSTEM("Jak telefon") }

/** Drobne informacje spoza bazy: co czeka na kopię i kiedy ostatnio coś sprawdzano. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ustawienia", Context.MODE_PRIVATE)
    private val version = MutableStateFlow(0)

    /** Zmienia się przy każdym zapisie; ekrany odświeżają wtedy informacje o kopii. */
    val changes: StateFlow<Int> = version

    /** Kiedy powstała najstarsza zmiana, której nie ma w kopii. Null, gdy kopia jest aktualna. */
    val dirtySince: Instant? get() = instant(DIRTY)
    val lastBackupAt: Instant? get() = instant(BACKUP)

    /** Numer ostatniej zmiany danych. */
    val changeId: Long get() = prefs.getLong(CHANGE, 0)

    var driveNeedsConsent: Boolean
        get() = prefs.getBoolean(CONSENT, false)
        set(value) = write { putBoolean(CONSENT, value) }

    var lastUpdateCheck: Instant?
        get() = instant(UPDATE)
        set(value) = write { putLong(UPDATE, value?.toEpochMilli() ?: 0) }

    /** Czy zaproponować dokładniejsze kategorie; po aktualizacji, imporcie starego pliku i odtworzeniu starej kopii. */
    var reviewCategories: Boolean
        get() = prefs.getBoolean(REVIEW, true)
        set(value) = write { putBoolean(REVIEW, value) }

    /** Wybrany wygląd; [changes] mówi o jego zmianie. */
    var look: Look
        get() = Look.entries.find { it.name == prefs.getString(LOOK, null) } ?: Look.SYSTEM
        set(value) = write { putString(LOOK, value.name) }

    /** Dzień ostatniego sprawdzenia terminów. */
    var lastDailyCheck: LocalDate?
        get() = prefs.getString(DAILY, null)?.let(LocalDate::parse)
        set(value) = write { putString(DAILY, value?.toString()) }

    @Synchronized
    fun markChanged(at: Instant) = write {
        putLong(CHANGE, changeId + 1)
        if (dirtySince == null) putLong(DIRTY, at.toEpochMilli())
    }

    /** [seenChangeId] to numer zmiany z chwili robienia kopii; nowsze zmiany dalej czekają na następną. */
    @Synchronized
    fun markBackedUp(seenChangeId: Long, at: Instant) = write {
        putLong(BACKUP, at.toEpochMilli())
        if (changeId == seenChangeId) remove(DIRTY) else putLong(DIRTY, at.toEpochMilli())
    }

    private fun instant(key: String): Instant? = prefs.getLong(key, 0).takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    private fun write(change: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit(commit = true, action = change)
        version.value++
    }

    private companion object {
        const val LOOK = "wyglad"
        const val DIRTY = "zmiany-od"
        const val BACKUP = "ostatnia-kopia"
        const val REVIEW = "nowe-kategorie"
        const val DAILY = "sprawdzenie-terminow"
        const val CHANGE = "numer-zmiany"
        const val CONSENT = "dysk-wymaga-zgody"
        const val UPDATE = "ostatnie-sprawdzenie-wersji"
    }
}
