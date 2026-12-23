package pl.autobudzet.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.autobudzet.core.Entry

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

    @Query("SELECT station FROM entries WHERE station IS NOT NULL GROUP BY station ORDER BY MAX(date) DESC, MAX(id) DESC")
    abstract suspend fun stations(): List<String>

    @Query("SELECT COUNT(*) FROM entries WHERE categoryId = :id")
    abstract suspend fun categoryUses(id: Long): Int

    @Upsert
    abstract suspend fun put(car: CarRow)

    @Insert
    abstract suspend fun insert(category: CategoryRow): Long

    @Query("UPDATE categories SET name = :name WHERE id = :id AND builtIn = 0")
    abstract suspend fun rename(id: Long, name: String): Int

    @Query("DELETE FROM categories WHERE id = :id AND builtIn = 0")
    abstract suspend fun deleteCategory(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putRow(entry: EntryRow): Long

    @Insert
    protected abstract suspend fun insertItems(items: List<ServiceItemRow>)

    @Query("DELETE FROM service_items WHERE entryId = :id")
    protected abstract suspend fun deleteItems(id: Long)

    @Query("DELETE FROM entries WHERE id = :id")
    abstract suspend fun deleteEntry(id: Long)

    @Query("DELETE FROM entries")
    protected abstract suspend fun clearEntries()

    @Query("DELETE FROM categories")
    protected abstract suspend fun clearCategories()

    @Query("DELETE FROM cars")
    protected abstract suspend fun clearCars()

    /** Wpis razem z pozycjami serwisu albo wcale. */
    @Transaction
    open suspend fun save(entry: Entry): Long {
        val id = putRow(entry.toRow())
        deleteItems(id)
        insertItems(entry.itemRows(id))
        return id
    }

    @Transaction
    open suspend fun replaceAll(snapshot: Snapshot) {
        clearEntries()
        clearCategories()
        clearCars()
        put(snapshot.car.toRow())
        snapshot.categories.forEach { insert(it.toRow()) }
        snapshot.entries.forEach { save(it) }
    }
}
