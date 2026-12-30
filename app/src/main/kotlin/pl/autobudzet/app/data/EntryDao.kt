package pl.autobudzet.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import pl.autobudzet.core.Category
import pl.autobudzet.core.Divide
import pl.autobudzet.core.EarlyRepayment
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.Former
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reviewed
import pl.autobudzet.core.changeInstallment
import pl.autobudzet.core.confirm
import pl.autobudzet.core.divideAgain
import pl.autobudzet.core.due
import pl.autobudzet.core.installmentsUntil
import pl.autobudzet.core.numbered
import pl.autobudzet.core.retyped
import pl.autobudzet.core.startingEarlier

@Dao
abstract class EntryDao {
    @Query("SELECT * FROM cars ORDER BY id")
    abstract fun cars(): Flow<List<CarRow>>

    @Query("SELECT uid FROM cars WHERE id = :id")
    abstract suspend fun uid(id: Long): String?

    @Query("SELECT id FROM cars WHERE uid = :uid")
    protected abstract suspend fun carId(uid: String): Long?

    @Query("SELECT COALESCE(MAX(id), 0) + 1 FROM cars")
    protected abstract suspend fun nextCarId(): Long

    @Query("SELECT * FROM categories ORDER BY id")
    abstract fun categories(): Flow<List<CategoryRow>>

    @Transaction
    @Query("SELECT * FROM entries WHERE carId = :carId")
    abstract fun entries(carId: Long): Flow<List<EntryWithItems>>

    @Transaction
    @Query("SELECT * FROM entries")
    abstract fun allEntries(): Flow<List<EntryWithItems>>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :id")
    abstract suspend fun entry(id: Long): EntryWithItems?

    @Query("SELECT * FROM reminders WHERE carId = :carId ORDER BY id")
    abstract fun reminders(carId: Long): Flow<List<ReminderRow>>

    @Query("SELECT * FROM reminders WHERE carId = :carId ORDER BY id")
    abstract suspend fun currentReminders(carId: Long): List<ReminderRow>

    @Query("SELECT * FROM reminders ORDER BY id")
    abstract fun allReminders(): Flow<List<ReminderRow>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    abstract suspend fun reminder(id: Long): ReminderRow?

    @Query("SELECT carId FROM reminders WHERE id = :id")
    abstract suspend fun carOfReminder(id: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun save(reminder: ReminderRow): Long

    /** Tylko to jedno pole, żeby nie nadpisać terminu poprawianego w tej samej chwili. */
    @Query("UPDATE reminders SET notified = :stage WHERE id = :id")
    abstract suspend fun markNotified(id: Long, stage: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    abstract suspend fun deleteReminder(id: Long)

    @Query("DELETE FROM reminders WHERE carId = :carId")
    protected abstract suspend fun clearReminders(carId: Long)

    @Query("SELECT id FROM reminders")
    protected abstract suspend fun reminderIds(): List<Long>

    @Query("SELECT * FROM loans")
    abstract fun allLoans(): Flow<List<LoanRow>>

    @Query("UPDATE cars SET worthGr = :priceGr, worthOn = :date WHERE id = :id")
    abstract suspend fun putWorth(id: Long, priceGr: Long?, date: String?)

    @Query("SELECT * FROM loans WHERE carId = :carId")
    abstract fun loan(carId: Long): Flow<LoanRow?>

    @Query("SELECT * FROM loans WHERE carId = :carId")
    abstract suspend fun currentLoan(carId: Long): LoanRow?

    @Upsert
    protected abstract suspend fun putLoan(loan: LoanRow)

    @Query("DELETE FROM loans WHERE carId = :carId")
    abstract suspend fun deleteLoan(carId: Long)

    /** Wpisy i licznik razem albo wcale, więc przerwane dodawanie nie zgubi raty ani jej nie powtórzy. */
    @Transaction
    open suspend fun addDueInstallments(carId: Long, today: LocalDate, creating: Boolean = false, divide: Divide = Divide.NONE, after: LocalDate? = null, reviewed: Reviewed? = null, corrected: Boolean = false): List<Entry> {
        val loan = currentLoan(carId)?.toLoan() ?: return emptyList()
        val until = currentCar(carId)!!.toCar().installmentsUntil(today)
        val due = loan.due(until, currentEntries(carId).map { it.toEntry() }, creating, divide, after, reviewed, corrected)
        due.divided.forEach { save(it) }
        if (due.added != loan.added) putLoan(loan.copy(added = due.added).toRow())
        return due.entries.map { it.copy(id = save(it)) }
    }

    @Transaction
    open suspend fun save(loan: Loan, today: LocalDate, divide: Divide = Divide.NONE, reviewed: Reviewed? = null, corrected: Boolean = false) {
        val before = currentLoan(loan.carId)?.toLoan()
        if (before != null && before.amountGr != loan.amountGr) before.numbered(currentEntries(loan.carId).map { it.toEntry() }).forEach { save(it) }
        putLoan(loan.toRow())
        // Raty wpisane ręcznie dostają numery, żeby po zmianie kwoty nadal było wiadomo, które to są
        reviewed?.known?.forEach { (number, id) -> (entry(id)?.toEntry() as? Expense)?.numbered(number, loan.count)?.let { save(it) } }
        addDueInstallments(loan.carId, today, creating = before == null, divide, reviewed = reviewed, corrected = corrected)
    }

    /**
     * Nadpłata albo spłata całości [entry] razem ze zmianą rat i podziału tych, które są po niej. Raty, których dzień już nadszedł,
     * dochodzą najpierw i jeszcze po staremu, tak samo jak przed nadpłatą policzył to formularz.
     */
    @Transaction
    open suspend fun repayEarly(loan: Loan, numbered: List<Expense>, entry: Expense, today: LocalDate) {
        addDueInstallments(loan.carId, today)
        val added = currentLoan(loan.carId)?.added ?: return
        val stored = currentEntries(loan.carId).associateBy { it.entry.id }
        numbered.filter { it.id in stored }.forEach { save(it) }
        save(entry)
        putLoan(loan.copy(added = added).toRow())
        addDueInstallments(loan.carId, today, divide = Divide.ALL, after = entry.date)
    }

    /** Auto, wpisy o zakupie i raty: wszystko albo nic. Numer auta w [payments] i [loan] uzupełnia sam. */
    @Transaction
    open suspend fun savePurchase(car: CarRow, payments: List<Expense>, loan: Loan?, divide: Divide, today: LocalDate, reviewed: Reviewed? = null): Long {
        val id = save(car)
        payments.forEach { save(it.copy(carId = id)) }
        if (loan != null) save(loan.copy(carId = id), today, divide, reviewed)
        return id
    }

    @Query("SELECT station FROM entries WHERE carId = :carId AND station IS NOT NULL GROUP BY station ORDER BY MAX(date) DESC, MAX(id) DESC")
    abstract suspend fun stations(carId: Long): List<String>

    @Query("SELECT COUNT(*) FROM expense_items WHERE categoryId = :id")
    abstract suspend fun categoryUses(id: Long): Int

    @Query("SELECT DISTINCT carId FROM entries JOIN expense_items ON entryId = id WHERE categoryId = :id")
    abstract suspend fun carsUsing(id: Long): List<Long>

    @Insert
    protected abstract suspend fun insertCar(car: CarRow)

    @Upsert
    protected abstract suspend fun putCar(car: CarRow)

    @Query("UPDATE entries SET fuel = :fuel WHERE carId = :carId AND fuel IS NOT NULL")
    protected abstract suspend fun setFuel(carId: Long, fuel: String)

    /** Auto ma jedno paliwo, więc poprawienie go dotyczy też wcześniejszych tankowań; inaczej spalanie by się rozjechało. */
    @Transaction
    open suspend fun save(car: CarRow): Long {
        // Zwykłe wstawienie: zajęty numer ma być błędem, a nie po cichu pominiętym zapisem
        if (car.id == 0L) return nextCarId().also { insertCar(car.copy(id = it)) }
        putCar(car)
        setFuel(car.id, car.fuel)
        return car.id
    }

    @Query("UPDATE cars SET formerSince = :since, stillRepaying = :repaying, saleGr = :saleGr, endKm = :km WHERE id = :id")
    protected abstract suspend fun putFormer(id: Long, since: String?, repaying: Boolean?, saleGr: Long?, km: Int?)

    @Query("UPDATE reminders SET notified = 'NONE' WHERE carId = :carId")
    protected abstract suspend fun forgetNotified(carId: Long)

    /** Zmienia tylko te pola, żeby nie nadpisać poprawianych właśnie danych auta. Po powrocie auta o terminach trzeba przypomnieć od nowa. */
    @Transaction
    open suspend fun setFormer(id: Long, former: Former?) {
        putFormer(id, former?.since?.toString(), former?.repaying, former?.saleGr, former?.km)
        if (former == null) forgetNotified(id)
    }

    /** Rozstanie z autem razem ze spłatą jego kredytu ([payOff]), jeśli jakaś jest. */
    @Transaction
    open suspend fun part(id: Long, former: Former, payOff: EarlyRepayment?, today: LocalDate) {
        setFormer(id, former)
        // Do dnia rozstania, także przesuniętego na później, raty były jeszcze płacone
        addDueInstallments(id, today)
        if (payOff != null) repayEarly(payOff.loan, payOff.numbered, payOff.entry, today)
    }

    @Query("DELETE FROM cars WHERE id = :id")
    protected abstract suspend fun removeCar(id: Long)

    /** Auto razem ze wszystkim, co do niego należy; wszystko albo nic. */
    @Transaction
    open suspend fun deleteCar(id: Long) {
        clearReminders(id)
        deleteLoan(id)
        clearEntries(id)
        removeCar(id)
    }

    /** Jedno auto ze wszystkim, co do niego należy; z własnych podkategorii tylko te, których używa. */
    @Transaction
    open suspend fun snapshot(carId: Long): Snapshot? {
        val car = currentCar(carId) ?: return null
        val entries = currentEntries(carId).map { it.toEntry() }
        val used = entries.filterIsInstance<Expense>().flatMap { entry -> entry.items.map { it.categoryId } }.toSet()
        return Snapshot(
            car.toCar(), currentCategories().filter { it.builtIn || it.id in used }.map { it.toCategory() }, entries,
            currentReminders(carId).map { it.toReminder() }, currentLoan(carId)?.toLoan(),
        )
    }

    @Query("SELECT * FROM cars WHERE id = :id")
    protected abstract suspend fun currentCar(id: Long): CarRow?

    @Query("SELECT * FROM categories ORDER BY id")
    protected abstract suspend fun currentCategories(): List<CategoryRow>

    @Transaction
    @Query("SELECT * FROM entries WHERE carId = :carId")
    abstract suspend fun currentEntries(carId: Long): List<EntryWithItems>

    @Query("SELECT id FROM entries")
    protected abstract suspend fun entryIds(): List<Long>

    @Insert
    abstract suspend fun insert(category: CategoryRow): Long

    @Query("UPDATE categories SET name = :name WHERE id = :id AND builtIn = 0")
    abstract suspend fun rename(id: Long, name: String): Int

    @Query("DELETE FROM categories WHERE id = :id AND builtIn = 0")
    abstract suspend fun deleteCategory(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putRow(entry: EntryRow): Long

    @Insert
    protected abstract suspend fun insertItems(items: List<ExpenseItemRow>)

    @Query("DELETE FROM expense_items WHERE entryId = :id")
    protected abstract suspend fun deleteItems(id: Long)

    @Query("DELETE FROM entries WHERE id = :id")
    abstract suspend fun deleteEntry(id: Long)

    @Query("DELETE FROM entries WHERE carId = :carId")
    protected abstract suspend fun clearEntries(carId: Long)

    /** Wpis razem z pozycjami albo wcale. */
    @Transaction
    open suspend fun save(entry: Entry): Long {
        val id = putRow(entry.toRow())
        deleteItems(id)
        insertItems(entry.itemRows(id))
        return id
    }

    /** Zapis i usunięcie przez właściciela. Zmiana nadpłaty zmienia też podział późniejszych rat na kredyt i odsetki. */
    @Transaction
    open suspend fun saveAndDivide(entry: Entry): Long {
        val before = if (entry.id == 0L) null else entry(entry.id)?.toEntry()
        val id = save(entry)
        divideAgain(entry.carId, before, entry)
        if (before is Expense && entry is Expense && before.date != entry.date) {
            currentLoan(entry.carId)?.toLoan()?.let { loan -> loan.startingEarlier(currentEntries(entry.carId).map { it.toEntry() }).takeIf { it != loan }?.let { putLoan(it.toRow()) } }
        }
        // Odsetki wpisane ręcznie w jednej racie wyrównują pozostałe, żeby nadal zgadzało się z bankiem
        if (before is Expense && entry is Expense && before.items != entry.items) {
            currentLoan(entry.carId)?.toLoan()?.retyped(id, currentEntries(entry.carId).map { it.toEntry() })?.let { (loan, others) -> putLoan(loan.toRow()); others.forEach { save(it) } }
        }
        return id
    }

    /** Przyjmuje kwotę z banku; false, gdy nie da się jej pogodzić z wpłatami. */
    @Transaction
    open suspend fun confirmBalance(carId: Long, number: Int, leftGr: Long): Boolean {
        val confirmed = currentLoan(carId)?.toLoan()?.confirm(number, leftGr, currentEntries(carId).map { it.toEntry() }) ?: return false
        putLoan(confirmed.loan.toRow())
        confirmed.divided.forEach { save(it) }
        return true
    }

    /** Rata ze zmienioną kwotą, a z nią plan i raty, które zmieniają się tak samo. Gdy to nie rata obecnego planu, zapisuje sam wpis. */
    @Transaction
    open suspend fun saveInstallment(entry: Expense, lasting: Boolean, typedInterest: Boolean) {
        val change = currentLoan(entry.carId)?.toLoan()?.changeInstallment(entry, lasting, typedInterest, currentEntries(entry.carId).map { it.toEntry() })
        if (change == null) {
            save(entry)
        } else {
            (change.others + change.entry).forEach { save(it) }
            putLoan(change.loan.toRow())
        }
    }

    @Transaction
    open suspend fun deleteAndDivide(entry: Entry) {
        deleteEntry(entry.id)
        divideAgain(entry.carId, entry, null)
    }

    private suspend fun divideAgain(carId: Long, before: Entry?, after: Entry?) {
        val loan = currentLoan(carId)?.toLoan() ?: return
        val (changed, divided) = loan.divideAgain(before, after, currentEntries(carId).map { it.toEntry() }) ?: return
        if (changed != loan) putLoan(changed.toRow())
        divided.forEach { save(it) }
    }

    @Query("UPDATE entries SET time = :time WHERE id = :id AND time IS NULL")
    protected abstract suspend fun setTime(id: Long, time: String)

    /** Wszystkie wpisy z pliku albo żaden, razem z nowymi podkategoriami. */
    @Transaction
    open suspend fun addAll(plan: ImportPlan) {
        plan.times.forEach { (id, time) -> setTime(id, time.toString()) }
        val ids = plan.newCategories.associate { it.id to insert(it.copy(id = 0).toRow()) }
        plan.add.forEach { entry ->
            save(if (entry is Expense) entry.copy(items = entry.items.map { it.copy(categoryId = ids[it.categoryId] ?: it.categoryId) }) else entry)
        }
    }

    /** Wszystkie albo żaden. */
    @Transaction
    open suspend fun saveAll(entries: List<Entry>) = entries.forEach { save(it) }

    /** Zastępuje auta o tych samych numerach stałych, a pozostałe dodaje. Wszystkie albo żadne; innych aut nie rusza. */
    @Transaction
    open suspend fun restore(snapshots: List<Snapshot>): List<Long> = snapshots.map { restore(it) }

    private suspend fun restore(snapshot: Snapshot): Long {
        val known = carId(snapshot.car.uid)
        val id = known ?: nextCarId()
        val car = snapshot.car.copy(id = id).toRow()
        if (known == null) {
            insertCar(car)
        } else {
            clearReminders(id)
            deleteLoan(id)
            clearEntries(id)
            putCar(car)
        }
        val categories = addMissing(snapshot.categories.filterNot { it.builtIn })
        // Numery z kopii mogą należeć już do innego auta; wtedy wszystkie dostają nowe, w tej samej kolejności
        val keepEntries = entryIds().toSet().let { taken -> snapshot.entries.none { it.id in taken } }
        snapshot.entries.sortedBy { it.id }.forEach { save(it.moved(if (keepEntries) it.id else 0, id, categories)) }
        val keepReminders = reminderIds().toSet().let { taken -> snapshot.reminders.none { it.id in taken } }
        snapshot.reminders.sortedBy { it.id }.forEach { save(it.copy(id = if (keepReminders) it.id else 0, carId = id).toRow()) }
        snapshot.loan?.let { putLoan(it.copy(carId = id).toRow()) }
        return id
    }

    /** Dopisuje własne podkategorie, których tu nie ma, i zwraca, jaki numer ma teraz każda z nich. */
    private suspend fun addMissing(own: List<Category>): Map<Long, Long> {
        val existing = currentCategories()
        val taken = existing.map { it.id }.toMutableSet()
        return own.associate { category ->
            val same = existing.find { it.parentId == category.parentId && it.name.equals(category.name, ignoreCase = true) }
            category.id to (same?.id ?: insert(category.copy(id = if (category.id in taken) 0 else category.id).toRow()).also { taken += it })
        }
    }
}

private fun Entry.moved(id: Long, carId: Long, categories: Map<Long, Long>): Entry = when (this) {
    is Refuel -> copy(id = id, carId = carId)
    is Expense -> copy(id = id, carId = carId, items = items.map { it.copy(categoryId = categories[it.categoryId] ?: it.categoryId) })
}
