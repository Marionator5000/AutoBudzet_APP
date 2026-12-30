package pl.autobudzet.app.data

import android.database.SQLException
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Divide
import pl.autobudzet.core.EarlyRepayment
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.Reviewed
import pl.autobudzet.core.Worth
import pl.autobudzet.core.due

/** Jedno auto ze wszystkim, co trafia do jego kopii. */
data class Snapshot(val car: Car, val categories: List<Category>, val entries: List<Entry>, val reminders: List<Reminder> = emptyList(), val loan: Loan? = null) {
    /** Czy jest co kopiować i co stracić; same dane auta to za mało. */
    val hasData: Boolean get() = entries.isNotEmpty() || reminders.isNotEmpty() || loan != null
}

data class CarEntries(val car: Car, val entries: List<Entry>)

private fun List<Car>.firstOwned() = find { it.former == null } ?: firstOrNull()

/** [car], [current], [entries], [reminders] i [loan] dotyczą wybranego auta; kategorie są wspólne. */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryRepository(db: AppDatabase, private val settings: SettingsStore, private val now: () -> Instant = Instant::now) {
    private val dao = db.dao()

    val cars: Flow<List<Car>> = dao.cars().map { rows -> rows.map { it.toCar() } }
    val categories: Flow<List<Category>> = dao.categories().map { rows -> rows.map { it.toCategory() } }

    /** Wpisy wszystkich aut. */
    val allEntries: Flow<List<Entry>> = dao.allEntries().map { rows -> rows.map { it.toEntry() } }

    /** Wybrane auto; gdy żadnego nie wybrano, pierwsze z obecnych. */
    val car: Flow<Car?> = combine(cars, settings.changes) { cars, _ -> cars.find { it.id == settings.selectedCar } ?: cars.firstOwned() }.distinctUntilChanged()

    /** Auto razem z jego wpisami, więc przy przełączaniu jedno nie wyprzedza drugiego. */
    val current: Flow<CarEntries?> = car.flatMapLatest { car -> if (car == null) flowOf(null) else entries(car.id).map { CarEntries(car, it) } }

    /** Auto, do którego należy wpis [entryId], z całą jego historią, także gdy wybrane jest inne. Bez numeru albo po usunięciu wpisu: wybrane auto. */
    fun currentFor(entryId: Long?): Flow<CarEntries?> = flow { emit(entryId?.let { entry(it) }?.carId) }.flatMapLatest { owner ->
        if (owner == null) current else combine(cars, entries(owner)) { cars, entries -> cars.find { it.id == owner }?.let { CarEntries(it, entries) } }
    }

    private val carId = car.map { it?.id }.distinctUntilChanged()
    val entries: Flow<List<Entry>> = carId.flatMapLatest { if (it == null) flowOf(emptyList()) else entries(it) }
    /** Raty wszystkich aut. */
    val allLoans: Flow<List<Loan>> = dao.allLoans().map { rows -> rows.map { it.toLoan() } }

    /** Terminy wszystkich aut. */
    val allReminders: Flow<List<Reminder>> = dao.allReminders().map { rows -> rows.map { it.toReminder() } }
    val reminders: Flow<List<Reminder>> = carId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.reminders(id).map { rows -> rows.map { it.toReminder() } } }
    val loan: Flow<Loan?> = carId.flatMapLatest { id -> if (id == null) flowOf(null) else loan(id) }

    /** Raty dowolnego auta, także innego niż wybrane. */
    fun loan(carId: Long): Flow<Loan?> = dao.loan(carId).map { it?.toLoan() }

    private fun entries(carId: Long) = dao.entries(carId).map { rows -> rows.map { it.toEntry() } }

    /** Numer wybranego auta; tylko tam, gdzie auto na pewno już jest. */
    suspend fun carId(): Long = carId.filterNotNull().first()

    /** Wpis dowolnego auta, także innego niż wybrane. */
    suspend fun entry(id: Long): Entry? = dao.entry(id)?.toEntry()

    suspend fun reminder(id: Long): Reminder? = dao.reminder(id)?.toReminder()

    suspend fun entriesOf(carId: Long): List<Entry> = dao.currentEntries(carId).map { it.toEntry() }

    suspend fun remindersOf(carId: Long): List<Reminder> = dao.currentReminders(carId).map { it.toReminder() }

    fun select(carId: Long) {
        settings.selectedCar = carId
    }

    /** Auto z numerem 0 jest nowe i od razu zostaje wybrane. */
    suspend fun saveCar(car: Car): Long = selectNew(car) { dao.save(car.toRow()) }

    /** Auto razem z wpisami o zakupie i ratami; wszystko albo nic. [divide] mówi, które raty z historii podzielić, a [reviewed] to zapłacone już raty, sprawdzone przez właściciela. */
    suspend fun savePurchase(car: Car, payments: List<Expense>, loan: Loan?, divide: Divide, today: LocalDate, reviewed: Reviewed? = null): Long =
        selectNew(car) { dao.savePurchase(car.toRow(), payments, loan, divide, today, reviewed) }

    private suspend fun selectNew(car: Car, save: suspend () -> Long): Long {
        val id = changing(setOf(car.uid), save)
        if (car.id == 0L) select(id)
        return id
    }

    /** Za ile można auto sprzedać; null usuwa wycenę. */
    suspend fun setWorth(carId: Long, worth: Worth?) = changingCars(carId) { dao.putWorth(carId, worth?.priceGr, worth?.date?.toString()) }

    /** Przenosi auto do dawnych albo z powrotem (null). Gdy było wybrane, wybiera obecne, jeśli jakieś jest. */
    suspend fun setFormer(carId: Long, former: Former?) = changeFormer(carId, former) { dao.setFormer(carId, former) }

    /** To samo przy rozstaniu, razem ze spłatą kredytu ([payOff]) albo bez niej; wszystko albo nic. */
    suspend fun part(carId: Long, former: Former, payOff: EarlyRepayment?, today: LocalDate) = changeFormer(carId, former) { dao.part(carId, former, payOff, today) }

    private suspend fun changeFormer(carId: Long, former: Former?, change: suspend () -> Unit) {
        // Poprawka dawnego auta nie zmienia tego, które jest właśnie oglądane
        val leaving = car.first()?.let { it.id == carId && it.former == null } == true
        changingCars(carId) { change() }
        if (former != null && leaving) select(cars.first().find { it.former == null }?.id ?: carId)
    }

    /** Usuwa auto z telefonu razem z całą historią. Kopii nie rusza; obecny stan odkłada wcześniej ten, kto usuwa. */
    suspend fun deleteCar(carId: Long) {
        changingCars(carId) { dao.deleteCar(carId) }
        // Numer może kiedyś dostać następne auto
        if (settings.selectedCar == carId) select(cars.first().firstOwned()?.id ?: 0)
    }

    suspend fun save(entry: Entry): Long = changingCars(entry.carId) { dao.saveAndDivide(entry) }

    /** Rata ze zmienioną kwotą; [lasting] mówi, że następne są takie same, a [typedInterest], że odsetki wpisano ręcznie. */
    suspend fun saveInstallment(entry: Expense, lasting: Boolean, typedInterest: Boolean) = changingCars(entry.carId) { dao.saveInstallment(entry, lasting, typedInterest) }

    /** Zwraca usunięty wpis, żeby można go było przywrócić przez [save]. */
    suspend fun delete(id: Long): Entry? {
        val entry = dao.entry(id)?.toEntry() ?: return null
        changingCars(entry.carId) { dao.deleteAndDivide(entry) }
        return entry
    }

    suspend fun save(reminder: Reminder): Long = changingCars(reminder.carId) { dao.save(reminder.toRow()) }

    suspend fun markNotified(id: Long, stage: ReminderStage) = changingCars(dao.carOfReminder(id)) { dao.markNotified(id, stage.name) }

    suspend fun deleteReminder(id: Long) = changingCars(dao.carOfReminder(id)) { dao.deleteReminder(id) }

    /** Zapisuje raty i od razu dodaje te, które już minęły. [corrected]: dotychczasowa liczba rat była pomyłką. */
    suspend fun save(loan: Loan, today: LocalDate, divide: Divide = Divide.NONE, corrected: Boolean = false) = changingCars(loan.carId) { dao.save(loan, today, divide, corrected = corrected) }

    /** Nadpłata albo spłata całości: wpis, raty i nowy podział późniejszych rat razem albo wcale. */
    suspend fun repayEarly(result: EarlyRepayment, today: LocalDate) = changingCars(result.loan.carId) { dao.repayEarly(result.loan, result.numbered, result.entry, today) }

    /** Ile kredytu wybranego auta zostało według banku po racie [number]; false, gdy nie da się tego pogodzić z wpłatami. */
    suspend fun confirmBalance(number: Int, leftGr: Long): Boolean = carId().let { id -> changingCars(id) { dao.confirmBalance(id, number, leftGr) } }

    /** Kończy raty; dodane wpisy zostają. */
    suspend fun deleteLoan(carId: Long) = changingCars(carId) { dao.deleteLoan(carId) }

    /** Dodaje raty, których dzień nadszedł, i zwraca nowe wpisy. Gdy nic nie ma do dodania, nie prosi o nową kopię. */
    suspend fun addDueInstallments(carId: Long, today: LocalDate): List<Entry> {
        val loan = dao.currentLoan(carId)?.toLoan() ?: return emptyList()
        // Po spłacie kredytu przed czasem termin następnej raty mija codziennie, a dodawać nie ma czego
        val due = loan.due(today, entriesOf(carId))
        return if (due.entries.isEmpty() && due.added == loan.added) emptyList() else changingCars(carId) { dao.addDueInstallments(carId, today) }
    }

    /** Stacje auta, do którego należy wpis [entryId]; bez numeru: wybranego. */
    suspend fun stations(entryId: Long? = null): List<String> = dao.stations(entryId?.let { entry(it) }?.carId ?: carId())

    /** Nowa podkategoria. Null, gdy nazwa jest pusta albo zajęta w tej samej kategorii. */
    suspend fun addCategory(name: String, parentId: Long): Category? {
        val clean = name.trim()
        if (!isFree(clean, parentId, null)) return null
        // Nieużywanej podkategorii nie ma w żadnej kopii; trafi do niej razem z pierwszym wpisem
        return Category(dao.insert(CategoryRow(0, clean, false, parentId)), clean, false, parentId)
    }

    /** Nowa podkategoria albo ta, która już ma taką nazwę. Null tylko przy pustej nazwie. */
    suspend fun addOrFindCategory(name: String, parentId: Long): Category? = addCategory(name, parentId)
        ?: categories.first().find { it.parentId == parentId && it.name.lowercase(POLISH) == name.trim().lowercase(POLISH) }

    suspend fun renameCategory(id: Long, name: String): Boolean {
        val clean = name.trim()
        val parentId = categories.first().find { it.id == id }?.parentId ?: return false
        return isFree(clean, parentId, id) && changingCars(*dao.carsUsing(id).toTypedArray()) { dao.rename(id, clean) } > 0
    }

    /** False, gdy kategoria jest wbudowana albo używana. */
    suspend fun deleteCategory(id: Long): Boolean = dao.categoryUses(id) == 0 && dao.deleteCategory(id) > 0

    /** Spójny stan z jednej chwili. */
    suspend fun snapshot(carId: Long): Snapshot? = dao.snapshot(carId)

    /** Zastępuje albo dodaje auta z kopii i zwraca ich numery. Przy błędzie nie zmienia niczego; innych aut nie rusza nigdy. */
    suspend fun restore(snapshots: List<Snapshot>): List<Long> = changing(snapshots.map { it.car.uid }.toSet()) { dao.restore(snapshots) }

    /** Dodaje wpisy z pliku i uzupełnia godziny w istniejących albo, przy błędzie, nie zmienia niczego. */
    suspend fun addAll(plan: ImportPlan) =
        changingCars(*(plan.add.map { it.carId } + plan.times.keys.mapNotNull { dao.entry(it)?.entry?.carId }).toTypedArray()) { dao.addAll(plan) }

    /** Zapisuje zmienione wpisy, wszystkie albo żaden. */
    suspend fun saveAll(entries: List<Entry>) = changingCars(*entries.map { it.carId }.toTypedArray()) { dao.saveAll(entries) }

    private suspend fun isFree(name: String, parentId: Long, exceptId: Long?): Boolean =
        name.isNotEmpty() && categories.first().none { it.parentId == parentId && it.id != exceptId && it.name.lowercase(POLISH) == name.lowercase(POLISH) }

    /**
     * Ślad przed zmianą i po niej. Pierwszy chroni przed awarią w połowie, drugi przed kopią, która odczytała
     * numer zmiany, zanim zmiana trafiła do bazy.
     */
    private suspend fun <T> changing(uids: Set<String>, change: suspend () -> T): T {
        mark(uids)
        // Po zapisie w bazie znacznik musi powstać, choćby ekran już zniknął
        return change().also { withContext(NonCancellable) { mark(uids) } }
    }

    private suspend fun mark(uids: Set<String>) = withContext(Dispatchers.IO) { uids.forEach { settings.of(it).markChanged(now()) } }

    private suspend fun <T> changingCars(vararg carIds: Long?, change: suspend () -> T): T =
        changing(carIds.toSet().mapNotNull { id -> id?.let { dao.uid(it) } }.toSet(), change)

    private companion object {
        val POLISH: Locale = Locale.forLanguageTag("pl")
    }
}

/** Null, gdy bazy nie dało się zmienić, na przykład przy pełnym telefonie; reszta aplikacji działa dalej. */
suspend fun <T : Any> quietly(change: suspend () -> T?): T? = try {
    change()
} catch (_: SQLException) {
    null
}
