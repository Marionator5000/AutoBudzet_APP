package pl.autobudzet.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.ui.OfflineApp
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType

/** Uszkodzony plik bazy: Android go kasuje, ale kopia ma zostać, a aplikacja ma się otworzyć i wiedzieć, co zaszło. */
@RunWith(RobolectricTestRunner::class)
@Config(application = OfflineApp::class)
class DamagedDatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsStore(context)
    private val file: File get() = context.getDatabasePath("autobudzet.db")
    private val kept get() = file.parentFile!!.listFiles().orEmpty().filter { it.name.startsWith("uszkodzona-") && it.name.endsWith(".db") }

    private fun fill() {
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, settings)
        runBlocking {
            repo.saveCar(Car(0, "Auto", FuelType.BENZYNA, 0, uid = "a"))
            repeat(30) { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 1), null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 100L + it, "x".repeat(200))))) }
        }
        db.close()
    }

    private fun damage() {
        RandomAccessFile(file, "rw").use { it.write(ByteArray(4096) { 7 }) }
        File(file.path + "-wal").delete()
    }

    private fun cars(): Int = AppDatabase.open(context).let { db -> runBlocking { EntryRepository(db, settings).cars.first().size }.also { db.close() } }

    @Test fun `uszkodzony plik zostaje obok, a aplikacja zaczyna z pustą bazą`() {
        fill()
        assertFalse(KeepDamaged.happened(context, settings))
        damage()
        val bytes = file.readBytes()
        assertEquals(0, cars())
        assertTrue(KeepDamaged.happened(context, settings))
        assertArrayEquals("ten sam plik, bajt w bajt", bytes, kept.single().readBytes())
        assertEquals("następne otwarcie jest już zwykłe", 0, cars())
        assertEquals(1, kept.size)
    }

    @Test fun `gdy auto znowu jest, o dawnym uszkodzeniu już nie słychać, a o nowym tak`() {
        fill(); damage()
        assertEquals(0, cars())
        KeepDamaged.settle(context, settings)
        assertFalse(KeepDamaged.happened(context, settings))
        assertEquals("plik zostaje", 1, kept.size)
        Thread.sleep(3)
        damage()
        assertEquals(0, cars())
        assertTrue(KeepDamaged.happened(context, settings))
    }

    @Test fun `odłożone są najwyżej trzy uszkodzone pliki`() {
        repeat(5) {
            assertEquals(0, cars())
            damage()
            Thread.sleep(3)
        }
        assertEquals(0, cars())
        assertEquals(3, kept.size)
    }
}
