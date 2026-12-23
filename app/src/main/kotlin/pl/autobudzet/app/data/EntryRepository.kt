package pl.autobudzet.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.CsvRow
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import java.time.Instant
import java.util.Locale

/** Wszystko, co trafia do kopii. */
data class Snapshot(val car: Car, val categories: List<Category>, val entries: List<Entry>, val reminders: List<Reminder> = emptyList())

class EntryRepository(db: AppDatabase, private val settings: SettingsStore, private val now: () -> Instant = Instant::now) {
    private val dao = db.dao()

    val car: Flow<Car?> = dao.car().map { it?.toCar() }
    val categories: Flow<List<Category>> = dao.categories().map { rows -> rows.map { it.toCategory() } }
    val entries: Flow<List<Entry>> = dao.entries().map { rows -> rows.map { it.toEntry() } }

    val reminders: Flow<List<Reminder>> = dao.reminders().map { rows -> rows.map { it.toReminder() } }

    suspend fun saveCar(car: Car) = changing { dao.save(car.toRow()) }

    suspend fun save(entry: Entry): Long = changing { dao.save(entry) }

    /** Zwraca usunięty wpis, żeby można go było przywrócić przez [save]. */
    suspend fun delete(id: Long): Entry? {
        val entry = dao.entry(id)?.toEntry() ?: return null
        changing { dao.deleteEntry(id) }
        return entry
    }

    suspend fun save(reminder: Reminder): Long = changing { dao.save(reminder.toRow()) }

    suspend fun markNotified(id: Long, stage: ReminderStage) = changing { dao.markNotified(id, stage.name) }

    suspend fun deleteReminder(id: Long) = changing { dao.deleteReminder(id) }

    suspend fun stations(): List<String> = dao.stations()

    /** Null, gdy nazwa jest pusta albo zajęta. */
    suspend fun addCategory(name: String): Category? {
        val clean = name.trim()
        if (!isFree(clean, null)) return null
        return changing { Category(dao.insert(CategoryRow(0, clean, false)), clean, false) }
    }

    suspend fun renameCategory(id: Long, name: String): Boolean {
        val clean = name.trim()
        return isFree(clean, id) && changing { dao.rename(id, clean) } > 0
    }

    /** False, gdy kategoria jest wbudowana albo używana. */
    suspend fun deleteCategory(id: Long): Boolean = dao.categoryUses(id) == 0 && changing { dao.deleteCategory(id) } > 0

    /** Spójny stan z jednej chwili. */
    suspend fun snapshot(): Snapshot? = dao.snapshot()

    /** Zastępuje wszystko albo, przy błędzie, nie zmienia niczego. */
    suspend fun replaceAll(snapshot: Snapshot) = changing { dao.replaceAll(snapshot) }

    /** Dodaje wpisy z pliku albo, przy błędzie, nie zmienia niczego. */
    suspend fun addAll(rows: List<CsvRow>) = changing { dao.addAll(rows) }

    private suspend fun isFree(name: String, exceptId: Long?): Boolean =
        name.isNotEmpty() && categories.first().none { it.id != exceptId && it.name.lowercase(POLISH) == name.lowercase(POLISH) }

    /**
     * Ślad przed zmianą i po niej. Pierwszy chroni przed awarią w połowie, drugi przed kopią, która odczytała
     * numer zmiany, zanim zmiana trafiła do bazy.
     */
    private suspend fun <T> changing(change: suspend () -> T): T {
        settings.markChanged(now())
        return change().also { settings.markChanged(now()) }
    }

    private companion object {
        val POLISH: Locale = Locale.forLanguageTag("pl")
    }
}
