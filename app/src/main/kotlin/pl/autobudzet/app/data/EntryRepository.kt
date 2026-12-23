package pl.autobudzet.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.withTime

/** Wszystko, co trafia do kopii. */
data class Snapshot(val car: Car, val categories: List<Category>, val entries: List<Entry>, val reminders: List<Reminder> = emptyList(), val loan: Loan? = null)

class EntryRepository(db: AppDatabase, private val settings: SettingsStore, private val now: () -> Instant = Instant::now) {
    private val dao = db.dao()

    val car: Flow<Car?> = dao.car().map { it?.toCar() }
    val categories: Flow<List<Category>> = dao.categories().map { rows -> rows.map { it.toCategory() } }
    val entries: Flow<List<Entry>> = dao.entries().map { rows -> rows.map { it.toEntry() } }

    val reminders: Flow<List<Reminder>> = dao.reminders().map { rows -> rows.map { it.toReminder() } }

    val loan: Flow<Loan?> = dao.loan().map { it?.toLoan() }

    suspend fun saveCar(car: Car) = changing { dao.save(car.toRow()) }

    /** Godziny nie ma w formularzach: nowy wpis z dziś dostaje bieżącą, a poprawiany zachowuje swoją. */
    suspend fun save(entry: Entry): Long = changing { dao.save(if (entry.time == null) entry.withTime(knownTime(entry)) else entry) }

    private suspend fun knownTime(entry: Entry): LocalTime? {
        if (entry.id != 0L) return dao.entry(entry.id)?.toEntry()?.time
        val now = LocalDateTime.ofInstant(now(), ZoneId.systemDefault())
        return now.toLocalTime().truncatedTo(ChronoUnit.MINUTES).takeIf { entry.date == now.toLocalDate() }
    }

    /** Zwraca usunięty wpis, żeby można go było przywrócić przez [save]. */
    suspend fun delete(id: Long): Entry? {
        val entry = dao.entry(id)?.toEntry() ?: return null
        changing { dao.deleteEntry(id) }
        return entry
    }

    suspend fun save(reminder: Reminder): Long = changing { dao.save(reminder.toRow()) }

    suspend fun markNotified(id: Long, stage: ReminderStage) = changing { dao.markNotified(id, stage.name) }

    suspend fun deleteReminder(id: Long) = changing { dao.deleteReminder(id) }

    /** Zapisuje raty i od razu dodaje te, które już minęły. */
    suspend fun save(loan: Loan, today: LocalDate) = changing { dao.save(loan, today) }

    /** Kończy raty; dodane wpisy zostają. */
    suspend fun deleteLoan() = changing { dao.deleteLoan() }

    /** Dodaje raty, których dzień nadszedł, i zwraca nowe wpisy. Gdy nic nie ma do dodania, nie prosi o nową kopię. */
    suspend fun addDueInstallments(today: LocalDate): List<Entry> {
        val next = loan.first()?.nextDate
        return if (next == null || next > today) emptyList() else changing { dao.addDueInstallments(today) }
    }

    suspend fun stations(): List<String> = dao.stations()

    /** Nowa podkategoria. Null, gdy nazwa jest pusta albo zajęta w tej samej kategorii. */
    suspend fun addCategory(name: String, parentId: Long): Category? {
        val clean = name.trim()
        if (!isFree(clean, parentId, null)) return null
        return changing { Category(dao.insert(CategoryRow(0, clean, false, parentId)), clean, false, parentId) }
    }

    /** Nowa podkategoria albo ta, która już ma taką nazwę. Null tylko przy pustej nazwie. */
    suspend fun addOrFindCategory(name: String, parentId: Long): Category? = addCategory(name, parentId)
        ?: categories.first().find { it.parentId == parentId && it.name.lowercase(POLISH) == name.trim().lowercase(POLISH) }

    suspend fun renameCategory(id: Long, name: String): Boolean {
        val clean = name.trim()
        val parentId = categories.first().find { it.id == id }?.parentId ?: return false
        return isFree(clean, parentId, id) && changing { dao.rename(id, clean) } > 0
    }

    /** False, gdy kategoria jest wbudowana albo używana. */
    suspend fun deleteCategory(id: Long): Boolean = dao.categoryUses(id) == 0 && changing { dao.deleteCategory(id) } > 0

    /** Spójny stan z jednej chwili. */
    suspend fun snapshot(): Snapshot? = dao.snapshot()

    /** Zastępuje wszystko albo, przy błędzie, nie zmienia niczego. */
    suspend fun replaceAll(snapshot: Snapshot) = changing { dao.replaceAll(snapshot) }

    /** Dodaje wpisy z pliku i uzupełnia godziny w istniejących albo, przy błędzie, nie zmienia niczego. */
    suspend fun addAll(plan: ImportPlan) = changing { dao.addAll(plan) }

    /** Zapisuje zmienione wpisy, wszystkie albo żaden. */
    suspend fun saveAll(entries: List<Entry>) = changing { dao.saveAll(entries) }

    private suspend fun isFree(name: String, parentId: Long, exceptId: Long?): Boolean =
        name.isNotEmpty() && categories.first().none { it.parentId == parentId && it.id != exceptId && it.name.lowercase(POLISH) == name.lowercase(POLISH) }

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
