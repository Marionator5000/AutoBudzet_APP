package pl.autobudzet.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.CsvRow
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EntryRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var repo: EntryRepository
    private var now = Instant.parse("2026-12-23T08:00:00Z")

    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 80000, "Marka", "Model", 2018, "XX 00000", "VIN0", 50000)
    private val refuel = Refuel(0, 1, LocalDate.of(2026, 12, 21), 84320, 26813, 6080, 44100, FuelType.BENZYNA, "Przy obwodnicy", true, false)
    private val expense = Expense(0, 1, LocalDate.of(2026, 12, 14), null, 3500, 3, "Program 2")
    private val service = Service(0, 1, LocalDate.of(2026, 12, 3), 83790, "Warsztat", listOf(ServiceItem("Olej", 26900), ServiceItem("Filtr", 4030)))

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).addCallback(AppDatabase.SEED).allowMainThreadQueries().build()
        settings = SettingsStore(context)
        repo = EntryRepository(db, settings) { now }
        runBlocking { repo.saveCar(car) }
        settings.markBackedUp(settings.changeId, now)
    }

    @After fun close() = db.close()

    private fun entries(): List<Entry> = runBlocking { repo.entries.first() }

    @Test fun `każdy rodzaj wpisu wraca bez utraty pola`() = runBlocking {
        val ids = listOf(refuel, expense, service).map { repo.save(it) }
        assertEquals(
            setOf(refuel.copy(id = ids[0]), expense.copy(id = ids[1]), service.copy(id = ids[2])), entries().toSet(),
        )
        assertEquals(car, repo.car.first())
    }

    @Test fun `edycja zmienia wpis zamiast dodawać drugi`() = runBlocking {
        val id = repo.save(service)
        repo.save(service.copy(id = id, items = listOf(ServiceItem("Klocki", 18000))))
        assertEquals(listOf(ServiceItem("Klocki", 18000)), (entries().single() as Service).items)
    }

    @Test fun `usunięty wpis można przywrócić z tym samym numerem`() = runBlocking {
        val id = repo.save(service)
        val deleted = repo.delete(id)!!
        assertEquals(emptyList<Entry>(), entries())
        repo.save(deleted)
        assertEquals(service.copy(id = id), entries().single())
        assertNull(repo.delete(999))
    }

    @Test fun `podpowiada stacje od ostatnio używanej, bez powtórzeń`() = runBlocking {
        repo.save(refuel.copy(station = "A", date = LocalDate.of(2026, 10, 1)))
        repo.save(refuel.copy(station = "B", date = LocalDate.of(2026, 11, 1)))
        repo.save(refuel.copy(station = "A", date = LocalDate.of(2026, 12, 1)))
        repo.save(refuel.copy(station = null))
        assertEquals(listOf("A", "B"), repo.stations())
    }

    @Test fun `na początku są wbudowane kategorie`() = runBlocking {
        assertEquals(
            listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne"),
            repo.categories.first().map { it.name },
        )
        assertTrue(repo.categories.first().all { it.builtIn })
    }

    @Test fun `własna kategoria nie może powtarzać nazwy`() = runBlocking {
        assertEquals("Winiety", repo.addCategory("  Winiety ")!!.name)
        assertNull(repo.addCategory("winiety"))
        assertNull(repo.addCategory("MYJNIA"))
        assertNull(repo.addCategory("  "))
        assertEquals(9, repo.categories.first().size)
    }

    @Test fun `usuwa tylko własną, nieużywaną kategorię`() = runBlocking {
        val used = repo.addCategory("Winiety")!!
        val unused = repo.addCategory("Kosmetyki")!!
        repo.save(expense.copy(categoryId = used.id))
        assertFalse(repo.deleteCategory(used.id))
        assertFalse(repo.deleteCategory(1))
        assertTrue(repo.deleteCategory(unused.id))
    }

    @Test fun `zmienia nazwę własnej kategorii, ale nie na zajętą`() = runBlocking {
        val own = repo.addCategory("Winiety")!!
        assertTrue(repo.renameCategory(own.id, "Winiety zagraniczne"))
        assertFalse(repo.renameCategory(own.id, "Parking"))
        assertEquals("Winiety zagraniczne", repo.categories.first().last().name)
    }

    @Test fun `każda zmiana zostawia ślad, że potrzebna jest kopia`() = runBlocking {
        val changes = listOf<suspend () -> Unit>(
            { repo.save(refuel) }, { repo.saveCar(car.copy(name = "Auto")) }, { repo.addCategory("Winiety") },
            { repo.renameCategory(9, "Inna") }, { repo.deleteCategory(9) }, { repo.delete(entries().first().id) },
        )
        changes.forEachIndexed { i, change ->
            settings.markBackedUp(settings.changeId, now)
            assertNull(settings.dirtySince)
            change()
            assertNotNull("zmiana $i", settings.dirtySince)
        }
    }

    @Test fun `liczy się najstarsza niezapisana zmiana`() = runBlocking {
        val first = now
        repo.save(refuel)
        now = now.plusSeconds(3600)
        repo.save(expense)
        assertEquals(first, settings.dirtySince)
    }

    @Test fun `zmiana zrobiona w trakcie kopii nie ginie`() = runBlocking {
        repo.save(refuel)
        val seen = settings.changeId
        repo.save(expense)
        settings.markBackedUp(seen, now)
        assertNotNull(settings.dirtySince)
        assertEquals(now, settings.lastBackupAt)
    }

    @Test fun `zastąpienie danych odtwarza dokładnie to, co w kopii`() = runBlocking {
        repo.save(refuel)
        val snapshot = Snapshot(
            car.copy(name = "Z kopii"), listOf(Category(1, "OC/AC", true), Category(20, "Winiety", false)),
            listOf(service.copy(id = 7), expense.copy(id = 8, categoryId = 20)),
        )
        repo.replaceAll(snapshot)
        assertEquals(snapshot, repo.snapshot()!!.let { it.copy(entries = it.entries.sortedBy { e -> e.id }) })
    }

    @Test fun `nieudane zastąpienie zostawia stare dane`() = runBlocking {
        val id = repo.save(refuel)
        val broken = Snapshot(car.copy(name = "Z kopii"), listOf(Category(1, "OC/AC", true)), listOf(expense.copy(id = 8, categoryId = 555)))
        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repo.replaceAll(broken) } }
        assertEquals(listOf(refuel.copy(id = id)), entries())
        assertEquals("Moje auto", repo.car.first()!!.name)
        assertEquals(8, repo.categories.first().size)
    }

    @Test fun `termin można dodać, zmienić i usunąć, a każda zmiana czeka na kopię`() = runBlocking {
        val reminder = Reminder(0, 1, "Olej i filtr", LocalDate.of(2027, 12, 3), 98790, 12, 15000)
        val id = repo.save(reminder)
        assertEquals(now, settings.dirtySince)
        repo.save(reminder.copy(id = id, notified = ReminderStage.EARLY))
        assertEquals(listOf(reminder.copy(id = id, notified = ReminderStage.EARLY)), repo.reminders.first())
        settings.markBackedUp(settings.changeId, now)
        repo.deleteReminder(id)
        assertEquals(emptyList<Reminder>(), repo.reminders.first())
        assertEquals(now, settings.dirtySince)
    }

    @Test fun `nieudane zastąpienie zostawia też terminy`() = runBlocking {
        val id = repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null))
        val broken = Snapshot(car, emptyList(), listOf(expense.copy(id = 8, categoryId = 555)), listOf(Reminder(9, 1, "Inny", null, 90000, null, null)))
        assertTrue(runCatching { repo.replaceAll(broken) }.isFailure)
        assertEquals(listOf(id), repo.reminders.first().map { it.id })
        repo.replaceAll(broken.copy(entries = emptyList()))
        assertEquals(broken.reminders, repo.reminders.first())
    }

    @Test fun `nowy wpis z dziś dostaje bieżącą godzinę, a poprawiany zachowuje swoją`() = runBlocking {
        val today = LocalDate.of(2026, 12, 23)
        val local = LocalDateTime.ofInstant(now, ZoneId.systemDefault()).toLocalTime()
        val id = repo.save(expense.copy(date = today))
        assertEquals(local, entries().single().time)
        now = now.plusSeconds(3600)
        repo.save(expense.copy(id = id, date = today, amountGr = 4000))
        assertEquals(expense.copy(id = id, date = today, amountGr = 4000, time = local), entries().single())
        val deleted = repo.delete(id)!!
        repo.save(deleted)
        assertEquals("cofnięcie usunięcia", listOf(deleted), entries())
        repo.delete(id)
        repo.save(expense)
        assertEquals("wpis wstecz nie zgaduje godziny", null, entries().single().time)
    }

    @Test fun `import uzupełnia godziny we wpisach, które już są`() = runBlocking {
        val id = repo.save(expense)
        repo.addAll(listOf(CsvRow(refuel.copy(time = LocalTime.of(7, 40)), null)), mapOf(id to LocalTime.of(18, 29)))
        assertEquals(setOf(LocalTime.of(7, 40), LocalTime.of(18, 29)), entries().map { it.time }.toSet())
        assertEquals(2, entries().size)
    }

    @Test fun `import dodaje wpisy i brakujące kategorie, a znane rozpoznaje mimo wielkości liter`() = runBlocking {
        repo.save(refuel)
        repo.addAll(
            listOf(CsvRow(expense.copy(categoryId = 0), "MYJNIA"), CsvRow(expense.copy(categoryId = 0), "Akcesoria"), CsvRow(expense.copy(categoryId = 0), "akcesoria"), CsvRow(service, null)),
        )
        assertEquals(5, entries().size)
        val own = repo.categories.first().single { !it.builtIn }
        assertEquals("Akcesoria", own.name)
        assertEquals(listOf(3L, own.id, own.id), entries().filterIsInstance<Expense>().map { it.categoryId })
        assertEquals("import czeka na kopię", now, settings.dirtySince)
    }

    @Test fun `błąd w połowie importu nie zostawia części wpisów`() = runBlocking {
        val result = runCatching { repo.addAll(listOf(CsvRow(expense.copy(categoryId = 0), "Akcesoria"), CsvRow(refuel.copy(carId = 99), null))) }
        assertTrue(result.isFailure)
        assertEquals(emptyList<Entry>(), entries())
        assertEquals(8, repo.categories.first().size)
    }

    @Test fun `poprawienie paliwa auta poprawia też wcześniejsze tankowania`() = runBlocking {
        repo.save(refuel)
        repo.save(expense)
        repo.saveCar(car.copy(fuel = FuelType.DIESEL))
        assertEquals(listOf(FuelType.DIESEL), entries().filterIsInstance<Refuel>().map { it.fuel })
    }

    @Test fun `zmiana jest odnotowana także po zapisie do bazy`() = runBlocking {
        val before = settings.changeId
        repo.save(refuel)
        // Kopia, która odczytała numer w trakcie zapisu, nie może uznać tej zmiany za skopiowaną
        settings.markBackedUp(before + 1, now)
        assertNotNull(settings.dirtySince)
    }
}
