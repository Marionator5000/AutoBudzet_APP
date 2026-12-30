package pl.autobudzet.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EntryTrashTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).addCallback(AppDatabase.SEED).allowMainThreadQueries().build()
    private val repo = EntryRepository(db, SettingsStore(context))
    private val trash = EntryTrash(repo, CoroutineScope(Dispatchers.Unconfined))

    @Before fun car() = runBlocking<Unit> { repo.saveCar(Car(1, "Auto", FuelType.BENZYNA, 0)) }

    @After fun close() = db.close()

    private fun deleteOne(categoryId: Long = 7001): Expense = runBlocking {
        val id = repo.save(Expense(0, 1, today, null, listOf(ExpenseItem(categoryId, 100))))
        trash.delete(id)
        withTimeout(5_000) { trash.last.first { it != null } } as Expense
    }

    @Test fun `cofnięcie przywraca wpis`() {
        val entry = deleteOne()
        trash.undo()
        runBlocking { withTimeout(5_000) { repo.entries.first { it == listOf(entry) } } }
        assertNull(trash.last.value)
    }

    @Test fun `cofnięcie, którego nie da się wykonać, nie wywraca aplikacji i nie gubi wpisu`() {
        val category = runBlocking { repo.addCategory("Winiety", 9000)!! }
        val entry = deleteOne(category.id)
        runBlocking { repo.deleteCategory(category.id) }
        trash.undo()
        runBlocking { withTimeout(5_000) { trash.last.first { it == entry } } }
        assertEquals(emptyList<Any>(), runBlocking { repo.entries.first() })
    }

    @Test fun `usunięcie, które skończyło się po opróżnieniu kosza, niczego już nie proponuje`() {
        val id = runBlocking { repo.save(Expense(0, 1, today, null, listOf(ExpenseItem(7001, 100)))) }
        trash.delete(id)
        trash.clear()
        runBlocking { withTimeout(5_000) { repo.entries.first { it.isEmpty() } } }
        Thread.sleep(100)
        assertNull(trash.last.value)
    }

    @Test fun `opróżnienie kosza zapomina wpis`() {
        deleteOne()
        trash.clear()
        assertNull(trash.last.value)
    }
}
