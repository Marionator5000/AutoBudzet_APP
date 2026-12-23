package pl.autobudzet.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.due

@Dao
abstract class EntryDao {
    @Query("SELECT * FROM cars ORDER BY id LIMIT 1")
    abstract fun car(): Flow<CarRow?>

    @Query("SELECT * FROM categories ORDER BY id")
    abstract fun categories(): Flow<List<CategoryRow>>

    @Transaction
    @Query("SELECT * FROM entries")
    abstract fun entries(): Flow<List<EntryWithItems>>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :id")
    abstract suspend fun entry(id: Long): EntryWithItems?

    @Query("SELECT * FROM reminders ORDER BY id")
    abstract fun reminders(): Flow<List<ReminderRow>>

    @Query("SELECT * FROM reminders ORDER BY id")
    protected abstract suspend fun currentReminders(): List<ReminderRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun save(reminder: ReminderRow): Long

    /** Tylko to jedno pole, żeby nie nadpisać terminu poprawianego w tej samej chwili. */
    @Query("UPDATE reminders SET notified = :stage WHERE id = :id")
    abstract suspend fun markNotified(id: Long, stage: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    abstract suspend fun deleteReminder(id: Long)

    @Query("DELETE FROM reminders")
    protected abstract suspend fun clearReminders()

    @Query("SELECT * FROM loans LIMIT 1")
    abstract fun loan(): Flow<LoanRow?>

    @Query("SELECT * FROM loans LIMIT 1")
    protected abstract suspend fun currentLoan(): LoanRow?

    @Upsert
    protected abstract suspend fun putLoan(loan: LoanRow)

    @Query("DELETE FROM loans")
    abstract suspend fun deleteLoan()

    /** Wpisy i licznik razem albo wcale, więc przerwane dodawanie nie zgubi raty ani jej nie powtórzy. */
    @Transaction
    open suspend fun addDueInstallments(today: LocalDate, creating: Boolean = false): List<Entry> {
        val loan = currentLoan()?.toLoan() ?: return emptyList()
        val due = loan.due(today, currentEntries().map { it.toEntry() }, creating)
        if (due.added != loan.added) putLoan(loan.copy(added = due.added).toRow())
        return due.entries.map { it.copy(id = save(it)) }
    }

    @Transaction
    open suspend fun save(loan: Loan, today: LocalDate) {
        val creating = currentLoan() == null
        putLoan(loan.toRow())
        addDueInstallments(today, creating)
    }

    @Query("SELECT station FROM entries WHERE station IS NOT NULL GROUP BY station ORDER BY MAX(date) DESC, MAX(id) DESC")
    abstract suspend fun stations(): List<String>

    @Query("SELECT COUNT(*) FROM expense_items WHERE categoryId = :id")
    abstract suspend fun categoryUses(id: Long): Int

    @Upsert
    protected abstract suspend fun putCar(car: CarRow)

    @Query("UPDATE entries SET fuel = :fuel WHERE carId = :carId AND fuel IS NOT NULL")
    protected abstract suspend fun setFuel(carId: Long, fuel: String)

    /** Auto ma jedno paliwo, więc poprawienie go dotyczy też wcześniejszych tankowań; inaczej spalanie by się rozjechało. */
    @Transaction
    open suspend fun save(car: CarRow) {
        putCar(car)
        setFuel(car.id, car.fuel)
    }

    @Transaction
    open suspend fun snapshot(): Snapshot? {
        val car = currentCar() ?: return null
        return Snapshot(
            car.toCar(), currentCategories().map { it.toCategory() }, currentEntries().map { it.toEntry() }, currentReminders().map { it.toReminder() },
            currentLoan()?.toLoan(),
        )
    }

    @Query("SELECT * FROM cars ORDER BY id LIMIT 1")
    protected abstract suspend fun currentCar(): CarRow?

    @Query("SELECT * FROM categories ORDER BY id")
    protected abstract suspend fun currentCategories(): List<CategoryRow>

    @Transaction
    @Query("SELECT * FROM entries")
    protected abstract suspend fun currentEntries(): List<EntryWithItems>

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

    @Query("DELETE FROM entries")
    protected abstract suspend fun clearEntries()

    @Query("DELETE FROM categories")
    protected abstract suspend fun clearCategories()

    @Query("DELETE FROM cars")
    protected abstract suspend fun clearCars()

    /** Wpis razem z pozycjami albo wcale. */
    @Transaction
    open suspend fun save(entry: Entry): Long {
        val id = putRow(entry.toRow())
        deleteItems(id)
        insertItems(entry.itemRows(id))
        return id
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

    @Transaction
    open suspend fun replaceAll(snapshot: Snapshot) {
        clearReminders()
        deleteLoan()
        clearEntries()
        clearCategories()
        clearCars()
        putCar(snapshot.car.toRow())
        snapshot.categories.forEach { insert(it.toRow()) }
        snapshot.entries.forEach { save(it) }
        snapshot.reminders.forEach { save(it.toRow()) }
        snapshot.loan?.let { putLoan(it.toRow()) }
    }
}
