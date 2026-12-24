package pl.autobudzet.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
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
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.ImportPlan
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reading
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.rateNano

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
        state.markBackedUp(state.changeId, now)
    }

    @After fun close() = db.close()

    private val state get() = settings.of(Car.FIRST)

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
        val own = repo.addCategory("Winiety", 9000)!!
        val changes = listOf<suspend () -> Unit>(
            { repo.save(refuel) }, { repo.saveCar(car.copy(name = "Auto")) }, { repo.save(expense.category(own.id)) },
            { repo.renameCategory(own.id, "Inna") }, { repo.delete(entries().first().id) },
        )
        changes.forEachIndexed { i, change ->
            state.markBackedUp(state.changeId, now)
            assertNull(state.dirtySince)
            change()
            assertNotNull("zmiana $i", state.dirtySince)
        }
    }

    @Test fun `liczy się najstarsza niezapisana zmiana`() = runBlocking {
        val first = now
        repo.save(refuel)
        now = now.plusSeconds(3600)
        repo.save(expense)
        assertEquals(first, state.dirtySince)
    }

    @Test fun `zmiana zrobiona w trakcie kopii nie ginie`() = runBlocking {
        repo.save(refuel)
        val seen = state.changeId
        repo.save(expense)
        state.markBackedUp(seen, now)
        assertNotNull(state.dirtySince)
        assertEquals(now, state.lastBackupAt)
    }

    @Test fun `zastąpienie danych odtwarza dokładnie to, co w kopii`() = runBlocking {
        repo.save(refuel)
        val snapshot = Snapshot(
            car.copy(name = "Z kopii"), builtIn + Category(9020, "Winiety", false, parentId = 9000),
            listOf(service.copy(id = 7), expense.copy(id = 8).category(9020)),
        )
        repo.restore(listOf(snapshot))
        assertEquals(snapshot, repo.snapshot(1)!!.let { it.copy(entries = it.entries.sortedBy { e -> e.id }) })
    }

    @Test fun `nieudane zastąpienie zostawia stare dane`() = runBlocking {
        val id = repo.save(refuel)
        val broken = Snapshot(car.copy(name = "Z kopii"), builtIn, listOf(expense.copy(id = 8).category(555)))
        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repo.restore(listOf(broken)) } }
        assertEquals(listOf(refuel.copy(id = id)), entries())
        assertEquals("Moje auto", repo.car.first()!!.name)
        assertEquals(builtIn.size, repo.categories.first().size)
    }

    @Test fun `termin można dodać, zmienić i usunąć, a każda zmiana czeka na kopię`() = runBlocking {
        val reminder = Reminder(0, 1, "Olej i filtr", LocalDate.of(2027, 12, 3), 98790, 12, 15000)
        val id = repo.save(reminder)
        assertEquals(now, state.dirtySince)
        repo.save(reminder.copy(id = id, notified = ReminderStage.EARLY))
        assertEquals(listOf(reminder.copy(id = id, notified = ReminderStage.EARLY)), repo.reminders.first())
        state.markBackedUp(state.changeId, now)
        repo.deleteReminder(id)
        assertEquals(emptyList<Reminder>(), repo.reminders.first())
        assertEquals(now, state.dirtySince)
    }

    @Test fun `nieudane zastąpienie zostawia też terminy`() = runBlocking {
        val id = repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null))
        val broken = Snapshot(car, emptyList(), listOf(expense.copy(id = 8).category(555)), listOf(Reminder(9, 1, "Inny", null, 90000, null, null)))
        assertTrue(runCatching { repo.restore(listOf(broken)) }.isFailure)
        assertEquals(listOf(id), repo.reminders.first().map { it.id })
        repo.restore(listOf(broken.copy(entries = emptyList())))
        assertEquals(broken.reminders, repo.reminders.first())
    }

    private val loan = Loan(1, 124500, YearMonth.of(2026, 10), day = 23, count = 5)

    @Test fun `raty dochodzą w swoim dniu, raz, i bez godziny`() = runBlocking {
        val today = LocalDate.of(2026, 12, 22)
        repo.save(loan, today)
        assertEquals(listOf("2026-10-23", "2026-11-23"), entries().map { it.date.toString() }.sorted())
        state.markBackedUp(state.changeId, now)
        assertEquals(emptyList<Entry>(), repo.addDueInstallments(1, today))
        assertNull("gdy nic nie doszło, kopia jest aktualna", state.dirtySince)
        val added = repo.addDueInstallments(1, today.plusDays(1)).single()
        assertEquals(entries().single { it.date == today.plusDays(1) }, added)
        assertEquals(null to now, added.time to state.dirtySince)
        repo.delete(added.id)
        assertEquals("usunięta rata nie wraca", emptyList<Entry>(), repo.addDueInstallments(1, today.plusDays(1)))
        assertEquals(3, repo.loan.first()!!.added)
    }

    @Test fun `błąd w połowie dodawania rat nie zostawia ani wpisów, ani zmienionego licznika`() = runBlocking {
        repo.save(loan, LocalDate.of(2026, 10, 1))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER awaria BEFORE INSERT ON expense_items WHEN NEW.description = '2 z 5' BEGIN SELECT RAISE(ABORT, 'test'); END")
        assertTrue(runCatching { repo.addDueInstallments(1, LocalDate.of(2026, 12, 23)) }.isFailure)
        assertEquals(emptyList<Entry>(), entries())
        assertEquals(0, repo.loan.first()!!.added)
    }

    @Test fun `raty trafiają do kopii, wracają z niej i dają się zakończyć`() = runBlocking {
        repo.save(loan, LocalDate.of(2026, 11, 1))
        val snapshot = repo.snapshot(1)!!
        assertEquals(loan.copy(added = 1), snapshot.loan)
        repo.deleteLoan(1)
        assertEquals(null to 1, repo.loan.first() to entries().size)
        repo.restore(listOf(snapshot))
        assertEquals(snapshot, repo.snapshot(1))
        repo.restore(listOf(snapshot.copy(loan = null)))
        assertNull("starsza kopia nie zna rat", repo.loan.first())
        repo.save(loan, LocalDate.of(2026, 10, 1))
        repo.saveCar(car.copy(name = "Inna nazwa"))
        assertEquals("poprawienie auta nie kasuje rat", 5, repo.loan.first()!!.count)
    }

    @Test fun `zapisuje godzinę dokładnie taką, jaką dostało, także pustą`() = runBlocking {
        val id = repo.save(expense.copy(time = LocalTime.of(17, 42)))
        assertEquals(LocalTime.of(17, 42), entries().single().time)
        val deleted = repo.delete(id)!!
        repo.save(deleted)
        assertEquals("cofnięcie usunięcia", listOf(deleted), entries())
        repo.save(expense.copy(id = id))
        assertNull("usunięta godzina nie wraca", entries().single().time)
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
        assertEquals("import czeka na kopię", now, state.dirtySince)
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
        val before = state.changeId
        repo.save(refuel)
        // Kopia, która odczytała numer w trakcie zapisu, nie może uznać tej zmiany za skopiowaną
        state.markBackedUp(before + 1, now)
        assertNotNull(state.dirtySince)
    }

    private suspend fun second() = repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 150000, uid = "b"))
    private val other get() = settings.of("b")

    @Test fun `nowe auto jest od razu wybrane, a każde ma swoje wpisy, terminy, raty i stacje`() = runBlocking {
        val first = repo.save(refuel)
        repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null))
        repo.save(loan, LocalDate.of(2026, 10, 1))
        val id = second()
        assertEquals("Drugie" to id, repo.car.first()!!.name to repo.carId())
        assertEquals(emptyList<Entry>(), entries())
        assertEquals(listOf(emptyList<Reminder>(), emptyList<String>(), null), listOf(repo.reminders.first(), repo.stations(), repo.loan.first()))
        repo.save(expense.copy(carId = id))
        assertEquals(listOf(id), entries().map { it.carId })
        assertEquals("Drugie", repo.current.first()!!.car.name)
        repo.select(1)
        assertEquals(listOf(first), entries().map { it.id })
        assertEquals(5, repo.loan.first()!!.count)
        assertEquals(2, repo.allEntries.first().size)
        assertEquals(listOf("Moje auto", "Drugie"), repo.cars.first().map { it.name })
    }

    @Test fun `zmiana w jednym aucie nie prosi o kopię drugiego`() = runBlocking {
        val id = second()
        val own = repo.addCategory("Narty", BuiltInCategories.ACCESSORIES)!!
        repo.save(expense.copy(carId = id).category(own.id))
        assertNull(state.dirtySince)
        assertNotNull(other.dirtySince)
        other.markBackedUp(other.changeId, now)
        repo.renameCategory(own.id, "Narty i kijki")
        assertEquals("nazwę widać tylko w kopii auta, które jej używa", null to now, state.dirtySince to other.dirtySince)
        assertEquals(listOf("Narty i kijki"), repo.snapshot(id)!!.categories.filter { !it.builtIn }.map { it.name })
        assertEquals(emptyList<Category>(), repo.snapshot(1)!!.categories.filter { !it.builtIn })
    }

    @Test fun `odtworzenie auta nie rusza drugiego, choć numery wpisów, terminów i kategorii są te same`() = runBlocking {
        val narty = repo.addCategory("Narty", BuiltInCategories.ACCESSORIES)!!
        repo.save(refuel)
        repo.save(expense.category(narty.id))
        val reminder = Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null)
        repo.save(reminder)
        repo.save(loan, LocalDate.of(2026, 10, 1))
        val before = repo.snapshot(1)!!
        val copy = Snapshot(
            Car(1, "Z kopii", FuelType.DIESEL, 5, uid = "b"), builtIn + Category(narty.id, "Box", false, BuiltInCategories.ACCESSORIES) + Category(narty.id + 1, "NARTY", false, BuiltInCategories.ACCESSORIES),
            listOf(service.copy(id = 2), expense.copy(id = 1).category(narty.id), expense.copy(id = 3).category(narty.id + 1)),
            listOf(reminder.copy(id = 1, name = "OC")), loan.copy(count = 7),
        )
        val id = repo.restore(listOf(copy)).single()
        assertEquals("pierwsze auto jest nietknięte", before, repo.snapshot(1))
        val restored = repo.snapshot(id)!!
        val names = restored.categories.associate { it.id to it.name }
        assertEquals("kolejność zostaje", listOf("Box", "Wymiana oleju", "Narty"), restored.entries.sortedBy { it.id }.map { names[(it as Expense).items[0].categoryId] })
        assertEquals(listOf("OC") to 7, restored.reminders.map { it.name } to restored.loan!!.count)
        assertEquals("pasująca podkategoria nie jest dublowana", builtIn.size + 2, repo.categories.first().size)
        repo.restore(listOf(copy))
        assertEquals("drugi raz zastępuje, a nie dokłada", 3 to 2, repo.entriesOf(id).size to repo.cars.first().size)
    }

    @Test fun `odtworzenie kilku aut udaje się w całości albo wcale`() = runBlocking {
        repo.save(refuel)
        val before = repo.snapshot(1)
        val good = Snapshot(car.copy(name = "Z kopii"), builtIn, listOf(service.copy(id = 7)))
        val broken = Snapshot(Car(2, "Drugie", FuelType.DIESEL, 0, uid = "b"), builtIn, listOf(expense.copy(id = 8).category(555)))
        assertTrue(runCatching { repo.restore(listOf(good, broken)) }.isFailure)
        assertEquals(before to 1, repo.snapshot(1) to repo.cars.first().size)
    }

    @Test fun `dwa auta nie mogą mieć tego samego stałego numeru`() = runBlocking {
        second()
        assertTrue(runCatching { second() }.isFailure)
        assertEquals(2, repo.cars.first().size)
    }

    @Test fun `każda zmiana w drugim aucie prosi o kopię tylko jego, także gdy wybrane jest pierwsze`() = runBlocking {
        val id = second()
        repo.select(1)
        val entry = repo.save(expense.copy(carId = id))
        val reminder = Reminder(0, id, "OC", LocalDate.of(2027, 1, 5), null, 12, null)
        val saved = repo.save(reminder)
        val changes = listOf<suspend () -> Unit>(
            { repo.delete(entry) }, { repo.save(reminder.copy(id = saved, name = "AC")) }, { repo.markNotified(saved, ReminderStage.EARLY) }, { repo.deleteReminder(saved) },
            { repo.save(loan.copy(carId = id), LocalDate.of(2026, 10, 1)) }, { repo.addDueInstallments(id, LocalDate.of(2026, 10, 23)) },
            { repo.saveAll(repo.entriesOf(id)) }, { repo.addAll(ImportPlan(emptyList(), emptyList(), emptyList(), mapOf(repo.entriesOf(id).first().id to LocalTime.NOON))) },
            { repo.addAll(ImportPlan(listOf(expense.copy(carId = id)), emptyList(), emptyList())) }, { repo.deleteLoan(id) },
        )
        changes.forEachIndexed { i, change ->
            other.markBackedUp(other.changeId, now)
            change()
            assertNotNull("zmiana $i", other.dirtySince)
            assertNull("zmiana $i", state.dirtySince)
        }
    }

    private val credit = Credit(500000, LocalDate.of(2026, 10, 23), rateNano(500000, 124500, 5)!!)
    private fun own() = Expense(0, 0, LocalDate.of(2026, 10, 1), null, listOf(ExpenseItem(BuiltInCategories.OWN_PAYMENT, 2500000)))

    @Test fun `zakup zapisuje się razem z autem, wpłatą i podzielonymi ratami`() = runBlocking {
        val new = Car(0, "Drugie", FuelType.DIESEL, 5, uid = "b", now = Reading(900, LocalDate.of(2026, 12, 22)), bought = Bought(3000000, LocalDate.of(2026, 10, 1)))
        val id = repo.savePurchase(new, listOf(own()), loan.copy(carId = 0, credit = credit), divide = Divide.NONE, today = LocalDate.of(2026, 12, 22))
        val saved = repo.snapshot(id)!!
        assertEquals(new.copy(id = id) to id, saved.car to repo.carId())
        assertEquals(listOf(listOf(2002L), listOf(2003L, 2006L), listOf(2003L, 2006L)), saved.entries.sortedBy { it.date }.map { e -> (e as Expense).items.map { it.categoryId } })
        assertEquals(credit to 2, saved.loan!!.credit to saved.loan.added)
        assertEquals("pierwsze auto bez zmian", 0, repo.entriesOf(1).size)
        val other = repo.restore(listOf(saved.copy(car = saved.car.copy(uid = "c", name = "Trzecie")))).single()
        assertEquals("wszystko wraca z kopii", saved.car.now to credit, repo.snapshot(other)!!.run { car.now to loan!!.credit })
    }

    @Test fun `błąd w połowie zapisu zakupu nie zostawia auta bez zakupu`() = runBlocking {
        val broken = own().copy(items = listOf(ExpenseItem(555, 1)))
        assertTrue(runCatching { repo.savePurchase(Car(0, "Drugie", FuelType.DIESEL, 5, uid = "b"), listOf(broken), null, Divide.NONE, LocalDate.of(2026, 12, 22)) }.isFailure)
        assertEquals(listOf(1L) to 1L, repo.cars.first().map { it.id } to repo.carId())
    }

    @Test fun `po spłacie kredytu przed czasem codzienne sprawdzenie nie prosi o kopię`() = runBlocking {
        repo.save(loan.copy(credit = credit), LocalDate.of(2026, 10, 23))
        repo.save(expense.copy(date = LocalDate.of(2026, 11, 1)).category(BuiltInCategories.INSTALLMENT).amount(900000))
        state.markBackedUp(state.changeId, now)
        assertEquals(emptyList<Entry>(), repo.addDueInstallments(1, LocalDate.of(2026, 12, 23)))
        assertNull(state.dirtySince)
        assertEquals(1, repo.loan.first()!!.added)
    }

    @Test fun `dawne auto zachowuje wszystko i przestaje być wybierane, a cofnięcie przywraca je takie, jakie było`() = runBlocking {
        val id = second()
        repo.save(expense.copy(carId = id))
        repo.save(loan.copy(carId = id, credit = credit), LocalDate.of(2026, 10, 1))
        val reminder = repo.save(Reminder(0, id, "OC", LocalDate.of(2027, 1, 5), null, 12, null))
        val before = repo.snapshot(id)!!
        repo.markNotified(reminder, ReminderStage.DUE)
        other.markBackedUp(other.changeId, now)
        val former = Former(LocalDate.of(2026, 12, 20))
        repo.setFormer(id, former)
        assertEquals("wybrane jest teraz obecne auto", 1L, repo.carId())
        assertEquals("także plan rat, kredyt i oprocentowanie", before.loan to before.entries, repo.snapshot(id)!!.run { loan to entries })
        assertEquals(former, repo.snapshot(id)!!.car.former)
        assertEquals("trafi do kopii", now, other.dirtySince)
        assertNull(state.dirtySince)
        repo.select(id)
        assertEquals("nadal można je obejrzeć", id, repo.carId())
        repo.setFormer(id, null)
        assertEquals("po cofnięciu nic nie zginęło, a o terminach przypomni od nowa", before, repo.snapshot(id))
    }

    @Test fun `poprawianie zakupu i rat dawnego auta nie dodaje rat, których nikt nie płaci`() = runBlocking {
        val id = second()
        val plan = loan.copy(carId = id, credit = credit)
        repo.save(plan, LocalDate.of(2026, 10, 1))
        val before = repo.entriesOf(id).size
        repo.setFormer(id, Former(LocalDate.of(2026, 10, 5)))
        val car = repo.snapshot(id)!!.car
        val stored = repo.snapshot(id)!!.loan!!
        repo.savePurchase(car.copy(bought = Bought(7000000, LocalDate.of(2026, 1, 3))), emptyList(), stored, Divide.UNDIVIDED, LocalDate.of(2026, 12, 22))
        repo.save(stored, LocalDate.of(2026, 12, 22))
        assertEquals(before to stored, repo.entriesOf(id).size to repo.snapshot(id)!!.loan)
        repo.setFormer(id, Former(LocalDate.of(2026, 10, 5), repaying = true))
        repo.save(stored, LocalDate.of(2026, 12, 22))
        assertEquals("spłacane dalej dochodzą", true, repo.entriesOf(id).size > before)
    }

    @Test fun `gdy auto przechodzi do dawnych, widać pierwsze z obecnych, a bez obecnych to samo`() = runBlocking {
        val id = second()
        settings.selectedCar = 0
        assertEquals(1L, repo.carId())
        repo.setFormer(1, Former(LocalDate.of(2026, 12, 21)))
        assertEquals(id, repo.carId())
        repo.setFormer(id, Former(LocalDate.of(2026, 12, 22), repaying = true))
        assertEquals(id, repo.carId())
        settings.selectedCar = 0
        repo.setFormer(id, null)
        assertEquals("bez wyboru pierwsze z obecnych", id, repo.carId())
    }

    @Test fun `usunięcie auta kasuje tylko jego dane, a wybrane zostaje inne`() = runBlocking {
        repo.save(refuel)
        repo.save(Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null))
        repo.save(loan, LocalDate.of(2026, 10, 1))
        val first = repo.snapshot(1)
        val id = second()
        repo.save(expense.copy(carId = id))
        repo.save(Reminder(0, id, "OC", LocalDate.of(2027, 1, 5), null, 12, null))
        repo.save(loan.copy(carId = id), LocalDate.of(2026, 10, 1))
        repo.deleteCar(id)
        assertEquals("pierwsze auto jest nietknięte", first, repo.snapshot(1))
        assertEquals(listOf(1L) to 1L, repo.cars.first().map { it.id } to repo.carId())
        assertEquals(1, repo.allEntries.first().size)
        assertEquals("nic nie zostało po usuniętym", listOf(0, 0, null), listOf(repo.entriesOf(id).size, repo.remindersOf(id).size, repo.snapshot(id)))
        repo.deleteCar(1)
        assertNull(repo.car.first())
        assertEquals("następne auto nie dziedziczy niczego", emptyList<Entry>(), repo.saveCar(Car(0, "Nowe", FuelType.DIESEL, 5, uid = "c")).let { repo.entriesOf(it) })
    }
}
