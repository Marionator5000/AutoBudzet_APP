package pl.autobudzet.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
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
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage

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
    private val expense = Expense(0, 1, LocalDate.of(2026, 12, 14), null, listOf(ExpenseItem(BuiltInCategories.CAR_WASH, 3500, "Program 2")))
    private val service = Expense(0, 1, LocalDate.of(2026, 12, 3), 83790, listOf(ExpenseItem(4002, 26900, "5W30"), ExpenseItem(4003, 4030)), "Warsztat")
    private fun Expense.amount(gr: Long) = copy(items = listOf(items.single().copy(amountGr = gr)))
    private fun Expense.category(id: Long) = copy(items = listOf(items.single().copy(categoryId = id)))
    private val builtIn = BuiltInCategories.all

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
        repo.save(service.copy(id = id, items = listOf(ExpenseItem(4004, 18000))))
        assertEquals(listOf(ExpenseItem(4004, 18000)), (entries().single() as Expense).items)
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
        assertEquals(builtIn, repo.categories.first())
    }

    @Test fun `własna kategoria nie może powtarzać nazwy`() = runBlocking {
        assertEquals("Winiety", repo.addCategory("  Winiety ", 9000)!!.name)
        assertNull(repo.addCategory("winiety", 9000))
        assertNull(repo.addCategory("MYJNIA", BuiltInCategories.UPKEEP))
        assertEquals("ta sama nazwa w innej kategorii jest dozwolona", 7000L, repo.addCategory("Winiety", BuiltInCategories.ROADS)?.parentId)
        assertNull(repo.addCategory("  ", 9000))
        assertEquals(builtIn.size + 2, repo.categories.first().size)
    }

    @Test fun `usuwa tylko własną, nieużywaną kategorię`() = runBlocking {
        val used = repo.addCategory("Winiety", BuiltInCategories.ROADS)!!
        val unused = repo.addCategory("Bilety", BuiltInCategories.ROADS)!!
        repo.save(expense.category(used.id))
        assertFalse(repo.deleteCategory(used.id))
        assertFalse(repo.deleteCategory(BuiltInCategories.PARKING))
        assertTrue(repo.deleteCategory(unused.id))
    }

    @Test fun `zmienia nazwę własnej kategorii, ale nie na zajętą`() = runBlocking {
        val own = repo.addCategory("Winiety", BuiltInCategories.ROADS)!!
        assertTrue(repo.renameCategory(own.id, "Winiety zagraniczne"))
        assertFalse(repo.renameCategory(own.id, "Parking"))
        assertEquals("Winiety zagraniczne", repo.categories.first().last().name)
    }

    @Test fun `każda zmiana zostawia ślad, że potrzebna jest kopia`() = runBlocking {
        val changes = listOf<suspend () -> Unit>(
            { repo.save(refuel) }, { repo.saveCar(car.copy(name = "Auto")) }, { repo.addCategory("Winiety", 9000) },
            { repo.renameCategory(9001, "Inna") }, { repo.deleteCategory(9001) }, { repo.delete(entries().first().id) },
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
            car.copy(name = "Z kopii"), builtIn + Category(9020, "Winiety", false, parentId = 9000),
            listOf(service.copy(id = 7), expense.copy(id = 8).category(9020)),
        )
        repo.replaceAll(snapshot)
        assertEquals(snapshot, repo.snapshot()!!.let { it.copy(entries = it.entries.sortedBy { e -> e.id }) })
    }

    @Test fun `nieudane zastąpienie zostawia stare dane`() = runBlocking {
        val id = repo.save(refuel)
        val broken = Snapshot(car.copy(name = "Z kopii"), builtIn, listOf(expense.copy(id = 8).category(555)))
        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repo.replaceAll(broken) } }
        assertEquals(listOf(refuel.copy(id = id)), entries())
        assertEquals("Moje auto", repo.car.first()!!.name)
        assertEquals(builtIn.size, repo.categories.first().size)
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
        val broken = Snapshot(car, emptyList(), listOf(expense.copy(id = 8).category(555)), listOf(Reminder(9, 1, "Inny", null, 90000, null, null)))
        assertTrue(runCatching { repo.replaceAll(broken) }.isFailure)
        assertEquals(listOf(id), repo.reminders.first().map { it.id })
        repo.replaceAll(broken.copy(entries = emptyList()))
        assertEquals(broken.reminders, repo.reminders.first())
    }

    private val loan = Loan(1, 124500, YearMonth.of(2026, 10), day = 23, count = 5)

    @Test fun `raty dochodzą w swoim dniu, raz, i bez godziny`() = runBlocking {
        val today = LocalDate.of(2026, 12, 22)
        repo.save(loan, today)
        assertEquals(listOf("2026-10-23", "2026-11-23"), entries().map { it.date.toString() }.sorted())
        settings.markBackedUp(settings.changeId, now)
        assertEquals(emptyList<Entry>(), repo.addDueInstallments(today))
        assertNull("gdy nic nie doszło, kopia jest aktualna", settings.dirtySince)
        val added = repo.addDueInstallments(today.plusDays(1)).single()
        assertEquals(entries().single { it.date == today.plusDays(1) }, added)
        assertEquals(null to now, added.time to settings.dirtySince)
        repo.delete(added.id)
        assertEquals("usunięta rata nie wraca", emptyList<Entry>(), repo.addDueInstallments(today.plusDays(1)))
        assertEquals(3, repo.loan.first()!!.added)
    }

    @Test fun `błąd w połowie dodawania rat nie zostawia ani wpisów, ani zmienionego licznika`() = runBlocking {
        repo.save(loan, LocalDate.of(2026, 10, 1))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER awaria BEFORE INSERT ON expense_items WHEN NEW.description = '2 z 5' BEGIN SELECT RAISE(ABORT, 'test'); END")
        assertTrue(runCatching { repo.addDueInstallments(LocalDate.of(2026, 12, 23)) }.isFailure)
        assertEquals(emptyList<Entry>(), entries())
        assertEquals(0, repo.loan.first()!!.added)
    }

    @Test fun `raty trafiają do kopii, wracają z niej i dają się zakończyć`() = runBlocking {
        repo.save(loan, LocalDate.of(2026, 11, 1))
        val snapshot = repo.snapshot()!!
        assertEquals(loan.copy(added = 1), snapshot.loan)
        repo.deleteLoan()
        assertEquals(null to 1, repo.loan.first() to entries().size)
        repo.replaceAll(snapshot)
        assertEquals(snapshot, repo.snapshot())
        repo.replaceAll(snapshot.copy(loan = null))
        assertNull("starsza kopia nie zna rat", repo.loan.first())
        repo.save(loan, LocalDate.of(2026, 10, 1))
        repo.saveCar(car.copy(name = "Inna nazwa"))
        assertEquals("poprawienie auta nie kasuje rat", 5, repo.loan.first()!!.count)
    }

    @Test fun `nowy wpis z dziś dostaje bieżącą godzinę, a poprawiany zachowuje swoją`() = runBlocking {
        val today = LocalDate.of(2026, 12, 23)
        val local = LocalDateTime.ofInstant(now, ZoneId.systemDefault()).toLocalTime()
        val id = repo.save(expense.copy(date = today))
        assertEquals(local, entries().single().time)
        now = now.plusSeconds(3600)
        repo.save(expense.copy(id = id, date = today).amount(4000))
        assertEquals(expense.copy(id = id, date = today, time = local).amount(4000), entries().single())
        val deleted = repo.delete(id)!!
        repo.save(deleted)
        assertEquals("cofnięcie usunięcia", listOf(deleted), entries())
        repo.delete(id)
        repo.save(expense)
        assertEquals("wpis wstecz nie zgaduje godziny", null, entries().single().time)
    }

    @Test fun `import uzupełnia godziny we wpisach, które już są`() = runBlocking {
        val id = repo.save(expense)
        repo.addAll(ImportPlan(listOf(refuel.copy(time = LocalTime.of(7, 40))), emptyList(), emptyList(), mapOf(id to LocalTime.of(18, 29))))
        assertEquals(setOf(LocalTime.of(7, 40), LocalTime.of(18, 29)), entries().map { it.time }.toSet())
        assertEquals(2, entries().size)
    }

    private val narty = Category(-1, "Narty", false, parentId = BuiltInCategories.ACCESSORIES)

    @Test fun `import dodaje wpisy razem z nowymi podkategoriami`() = runBlocking {
        repo.save(refuel)
        repo.addAll(ImportPlan(listOf(expense, expense.category(-1), expense.category(-1), service), emptyList(), emptyList(), newCategories = listOf(narty)))
        assertEquals(5, entries().size)
        val own = repo.categories.first().single { !it.builtIn }
        assertEquals(narty.copy(id = own.id), own)
        assertEquals(listOf(BuiltInCategories.CAR_WASH, own.id, own.id), entries().filterIsInstance<Expense>().filter { it.items.size == 1 }.map { it.items.single().categoryId })
        assertEquals("import czeka na kopię", now, settings.dirtySince)
    }

    @Test fun `błąd w połowie importu nie zostawia części wpisów ani kategorii`() = runBlocking {
        val result = runCatching { repo.addAll(ImportPlan(listOf(expense.category(-1), refuel.copy(carId = 99)), emptyList(), emptyList(), newCategories = listOf(narty))) }
        assertTrue(result.isFailure)
        assertEquals(emptyList<Entry>(), entries())
        assertEquals(builtIn.size, repo.categories.first().size)
    }

    @Test fun `zmiana kategorii w wielu wpisach naraz udaje się w całości albo wcale`() = runBlocking {
        val first = repo.save(expense)
        val second = repo.save(service)
        val before = entries()
        assertTrue(runCatching { repo.saveAll(listOf(expense.copy(id = first).category(8001), service.copy(id = second, items = listOf(ExpenseItem(555, 1))))) }.isFailure)
        assertEquals(before, entries())
        repo.saveAll(listOf(expense.copy(id = first).category(8001)))
        assertEquals(8001L, (entries().first { it.id == first } as Expense).items.single().categoryId)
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
