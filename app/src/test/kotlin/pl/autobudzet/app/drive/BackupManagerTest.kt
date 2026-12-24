package pl.autobudzet.app.drive

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.data.AppDatabase
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.ReadResult
import pl.autobudzet.core.Reminder

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BackupManagerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).addCallback(AppDatabase.SEED).allowMainThreadQueries().build()
    private val settings = SettingsStore(context)
    private val now = Instant.parse("2026-12-23T17:40:00Z")
    private val repo = EntryRepository(db, settings) { now }
    private val drive = FakeDrive()
    private var auth: AuthResult = AuthResult.Token("token")
    private val forgotten = mutableListOf<String>()
    private val safety = File(context.filesDir, "przed-odtworzeniem")
    private lateinit var manager: BackupManager

    @Before fun start() {
        drive.server.start()
        drive.now = now
        manager = BackupManager(
            { auth }, { forgotten += it; auth = AuthResult.Token("token") }, DriveApi(OkHttpClient(), drive.server.url("/")),
            repo, settings, context.filesDir, appVersion = 4, { now }, ZoneId.of("Europe/Warsaw"),
        )
    }

    @After fun stop() {
        drive.server.close()
        db.close()
    }

    private fun fill() = runBlocking {
        repo.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000))
        sampleEntries.forEach { repo.save(it) }
    }

    private val state get() = settings.of(Car.FIRST)
    private fun backup(kind: BackupKind = BackupKind.DZIENNA, force: Boolean = false) = runBlocking { manager.backup(kind, force) }
    private fun entries() = runBlocking { repo.entries.first() }.sortedBy { it.id }

    @Test fun `udana kopia jest w folderze, ma czytelną nazwę i całą treść`() {
        fill()
        assertEquals(BackupResult.Done, backup())
        val file = drive.files.single()
        assertEquals("autobudzet-2026-12-23-1840.json", file.name)
        val content = (BackupFormat.read(file.bytes) as ReadResult.Ok).content
        assertEquals(entries(), content.entries.sortedBy { it.id })
        assertEquals(now, state.lastBackupAt)
        assertNull(state.dirtySince)
    }

    @Test fun `kopia przed aktualizacją ma dopisek w nazwie i powstaje nawet bez zmian`() {
        fill()
        backup()
        assertEquals(BackupResult.NothingToDo, backup())
        assertEquals(BackupResult.Done, backup(BackupKind.AKTUALIZACJA, force = true))
        assertEquals("autobudzet-2026-12-23-1840-przed-aktualizacja.json", drive.files.last().name)
        assertEquals("AKTUALIZACJA", drive.files.last().kind)
    }

    @Test fun `gdy usługi Google nie odpowiadają, kopia się kończy i nie blokuje następnej`() {
        fill()
        var silent = true
        val manager = BackupManager(
            { if (silent) awaitCancellation() else auth }, {}, DriveApi(OkHttpClient(), drive.server.url("/")), repo, settings, context.filesDir, appVersion = 4, { now }, tokenWait = 50,
        )
        assertEquals(
            BackupResult.Failed("Nie udało się połączyć z kontem Google: usługi Google nie odpowiadają."),
            runBlocking { withTimeout(5_000) { manager.backup(BackupKind.AKTUALIZACJA, force = true) } },
        )
        silent = false
        assertEquals(BackupResult.Done, runBlocking { manager.backup(BackupKind.AKTUALIZACJA, force = true) })
    }

    @Test fun `nieprzewidziany błąd kończy kopię i listę, a nie aplikację, i nie blokuje następnej kopii`() {
        fill()
        val noted = mutableListOf<Throwable>()
        // Taki dostęp psuje się dopiero przy wysyłaniu pytania
        var token = "a\nb"
        val manager = BackupManager({ AuthResult.Token(token) }, {}, DriveApi(OkHttpClient(), drive.server.url("/")), repo, settings, context.filesDir, appVersion = 4, { now }, note = { noted += it })
        val reason = "Nieoczekiwany błąd (IllegalArgumentException)."
        assertEquals(BackupResult.Failed(reason) to BackupList.Failed(reason), runBlocking { manager.backup(BackupKind.AKTUALIZACJA, force = true) to manager.list() })
        assertEquals(2, noted.size)
        token = "token"
        assertEquals(BackupResult.Done, runBlocking { manager.backup(BackupKind.AKTUALIZACJA, force = true) })
    }

    @Test fun `kopia na żądanie po nieprzewidzianym błędzie mówi o nim i da się powtórzyć`() {
        fill()
        val noted = mutableListOf<Throwable>()
        var broken = true
        val manager = BackupManager({ if (broken) throw SecurityException("x") else AuthResult.Token("token") }, {}, DriveApi(OkHttpClient(), drive.server.url("/")), repo, settings, context.filesDir, appVersion = 4, { now })
        runBlocking {
            val runner = BackupRunner(manager, settings, this, note = { noted += it })
            runner.start()
            assertEquals("Nieoczekiwany błąd (SecurityException).", runner.state.first { !it.busy }.message)
            broken = false
            runner.start()
            assertEquals("Kopia gotowa.", runner.state.first { !it.busy }.message)
        }
        assertEquals(1, noted.size)
    }

    @Test fun `gdy Google nie odpowie na usunięcie starego dostępu, kopia i tak się kończy`() {
        fill()
        val manager = BackupManager(
            { AuthResult.Token("przeterminowany") }, { awaitCancellation() }, DriveApi(OkHttpClient(), drive.server.url("/")), repo, settings, context.filesDir, appVersion = 4, { now },
            tokenWait = 50,
        )
        assertEquals(BackupResult.Failed::class, runBlocking { withTimeout(5_000) { manager.backup(BackupKind.DZIENNA) } }::class)
    }

    @Test fun `pusta aplikacja nie robi kopii nawet na żądanie`() {
        assertEquals(BackupResult.NothingToDo, backup(force = true))
        runBlocking { repo.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000)) }
        assertEquals(BackupResult.NothingToDo, backup(force = true))
        assertTrue(drive.files.isEmpty())
    }

    /** Pusta baza, jaką zakłada świeża aplikacja: bez aut, z wbudowanymi kategoriami. */
    private fun newPhone() {
        db.clearAllTables()
        AppDatabase.SEED.onOpen(db.openHelper.writableDatabase)
    }

    private fun oldBackups(count: Int, car: String? = Car.FIRST) =
        (1..count).forEach { drive.addFile("autobudzet-stara-$it.json", "DZIENNA", now.minus(Duration.ofDays(it.toLong())), car = car) }

    @Test fun `po udanej kopii znikają najstarsze ponad dziesięć`() {
        fill()
        oldBackups(10)
        backup()
        assertEquals(10, drive.files.size)
        assertFalse(drive.files.any { it.name == "autobudzet-stara-10.json" })
    }

    @Test fun `uszkodzone wysyłanie nie usuwa starych kopii i nie udaje sukcesu`() {
        fill()
        oldBackups(10)
        drive.corruptUploads = true
        assertTrue(backup() is BackupResult.Failed)
        assertEquals((1..10).map { "autobudzet-stara-$it.json" }.toSet(), drive.files.map { it.name }.toSet())
        assertNull(state.lastBackupAt)
        assertNotNull(state.dirtySince)
    }

    @Test fun `zerwane połączenie nie usuwa starych kopii i nie udaje sukcesu`() {
        fill()
        oldBackups(10)
        drive.dropConnectionOnUpload = true
        assertEquals(BackupResult.Failed("Brak połączenia z internetem."), backup())
        assertEquals(10, drive.files.size)
        assertNull(state.lastBackupAt)
        assertNotNull(state.dirtySince)
    }

    @Test fun `zmiana zrobiona w trakcie wysyłania czeka na następną kopię`() {
        fill()
        drive.onUpload = { runBlocking { repo.delete(1) } }
        assertEquals(BackupResult.Done, backup())
        assertNotNull(state.dirtySince)
        drive.onUpload = {}
        assertEquals(BackupResult.Done, backup())
        assertNull(state.dirtySince)
    }

    @Test fun `brak zgody jest zapamiętany i znika po udanej kopii`() {
        fill()
        auth = AuthResult.NeedsConsent(null)
        assertEquals(BackupResult.NeedsConsent, backup())
        assertTrue(settings.driveNeedsConsent)
        auth = AuthResult.Token("token")
        backup()
        assertFalse(settings.driveNeedsConsent)
    }

    @Test fun `odrzucony token jest wymieniany i kopia się udaje`() {
        fill()
        auth = AuthResult.Token("przeterminowany")
        assertEquals(BackupResult.Done, backup())
        assertEquals(listOf("przeterminowany"), forgotten)
    }

    @Test fun `pełny Dysk ma własny komunikat`() {
        fill()
        drive.failWith = 403
        drive.failReason = "storageQuotaExceeded"
        assertEquals(BackupResult.Failed("Na Dysku Google brakuje miejsca."), backup())
        drive.failReason = "accessNotConfigured"
        assertEquals(BackupResult.Failed("Dysk Google odmówił dostępu (accessNotConfigured)."), backup())
        assertEquals(false, settings.driveNeedsConsent)
        drive.failReason = "insufficientPermissions"
        assertEquals("trzeba połączyć ponownie", BackupResult.NeedsConsent, backup())
        assertEquals(true, settings.driveNeedsConsent)
        drive.failReason = null
        assertEquals(BackupResult.Failed("Dysk Google odmówił dostępu."), backup())
    }

    @Test fun `lista pokazuje tylko kopie aplikacji, od najnowszej`() {
        drive.addFile("proba.json", "DZIENNA", now)
        oldBackups(3)
        val list = runBlocking { manager.list() } as BackupList.Ok
        assertEquals((1..3).map { "autobudzet-stara-$it.json" }, list.files.map { it.name })
        drive.failWith = 500
        assertEquals(BackupList.Failed("Dysk Google odpowiedział błędem 500. Spróbuj później."), runBlocking { manager.list() })
        auth = AuthResult.NeedsConsent(null)
        assertEquals(BackupList.NeedsConsent, runBlocking { manager.list() })
    }

    @Test fun `odtworzenie przywraca wszystko i najpierw odkłada obecny stan`() {
        fill()
        val before = entries()
        backup()
        runBlocking { repo.delete(1); repo.delete(8); repo.saveCar(Car(1, "Inne", FuelType.DIESEL, 5)) }
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.single().id)) })
        assertEquals(before, entries())
        assertEquals("Moje auto", runBlocking { repo.car.first() }!!.name)
        val saved = (BackupFormat.read(safety.listFiles()!!.single().readBytes()) as ReadResult.Ok).content
        assertEquals("Inne", saved.car.name)
        assertEquals(6, saved.entries.size)
    }

    @Test fun `po odtworzeniu dane są zgodne z kopią, więc nie czekają na następną`() {
        fill()
        backup()
        runBlocking { repo.delete(1); manager.restore(listOf(drive.files.single().id)) }
        assertNull(state.dirtySince)
        assertEquals(now, state.lastBackupAt)
    }

    @Test fun `odtworzenie w świeżej aplikacji nie wymaga auta`() {
        fill()
        backup()
        val bytes = drive.files.single().bytes
        newPhone()
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.addFile("autobudzet-x.json", "DZIENNA", now, bytes).id)) })
        assertEquals(8, entries().size)
    }

    @Test fun `uszkodzona i za nowa kopia nie zmieniają bazy`() {
        fill()
        val before = entries()
        val damaged = drive.addFile("autobudzet-a.json", "DZIENNA", now, "{".toByteArray())
        val tooNew = drive.addFile("autobudzet-b.json", "DZIENNA", now, """{"formatVersion":${BackupFormat.VERSION + 1},"appVersion":10}""".toByteArray())
        assertEquals(RestoreResult.Damaged, runBlocking { manager.restore(listOf(damaged.id)) })
        assertEquals(RestoreResult.TooNew, runBlocking { manager.restore(listOf(tooNew.id)) })
        drive.failWith = 500
        assertTrue(runBlocking { manager.restore(listOf(damaged.id)) } is RestoreResult.Failed)
        assertEquals(before, entries())
        assertEquals(emptyList<LocalCopy>(), manager.localCopies())
    }

    @Test fun `terminy wracają z kopii razem z wpisami`() {
        fill()
        val reminder = Reminder(0, 1, "OC/AC", LocalDate.of(2027, 10, 27), null, 12, null)
        val id = runBlocking { repo.save(reminder) }
        backup()
        runBlocking { repo.deleteReminder(id) }
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.single().id)) })
        assertEquals(listOf(reminder.copy(id = id)), runBlocking { repo.reminders.first() })
    }

    @Test fun `stare kopie trafiają do kosza na Dysku, a nie znikają na zawsze`() {
        fill()
        oldBackups(10)
        backup()
        assertEquals(listOf("autobudzet-stara-10.json"), drive.trashed.map { it.name })
    }

    @Test fun `kopia na żądanie bez zmian nie zajmuje miejsca starszym`() {
        fill()
        backup()
        repeat(12) { assertEquals(BackupResult.UpToDate, backup(force = true)) }
        assertEquals(1, drive.files.size)
        drive.files.clear()
        assertEquals("kopie usunięte z Dysku robi od nowa", BackupResult.Done, backup(force = true))
    }

    @Test fun `świeża aplikacja nie wypycha pełnej historii`() {
        drive.addFile("autobudzet-pelna.json", "DZIENNA", now.minus(Duration.ofDays(60)), entries = 200, car = Car.FIRST)
        runBlocking { repo.saveCar(Car(1, "Nowe", FuelType.BENZYNA, 0)) }
        repeat(12) { day ->
            drive.now = now.plus(Duration.ofDays(day.toLong()))
            runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 1), null, listOf(ExpenseItem(3001, 100)))) }
            assertEquals(BackupResult.Done, backup())
        }
        val list = runBlocking { manager.list() } as BackupList.Ok
        assertEquals(200, list.files.last().entryCount)
        assertEquals(12, list.files.first().entryCount)
        assertEquals(11, list.files.size)
    }

    @Test fun `stan sprzed odtworzenia można odzyskać, także po kilku próbach`() {
        fill()
        backup()
        runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 22), null, listOf(ExpenseItem(3001, 777)))) }
        val mine = entries()
        val id = drive.files.single().id
        runBlocking { manager.restore(listOf(id)); manager.restore(listOf(id)) }
        assertEquals(8, entries().size)
        val copies = manager.localCopies()
        assertEquals(listOf(8, 9), copies.map { it.entryCount })
        state.reviewCategories = false
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(copies.last().name) })
        assertEquals(mine, entries())
        assertEquals("propozycje kategorii można obejrzeć jeszcze raz", true, state.reviewCategories)
        assertNotNull("odzyskany stan czeka na nową kopię", state.dirtySince)
    }

    @Test fun `raty wracają z kopii na Dysku i z kopii w telefonie, a zaległe dojdą jeszcze dziś`() {
        fill()
        val loan = Loan(1, 124500, YearMonth.of(2027, 1), 10, 60)
        runBlocking { repo.save(loan, LocalDate.of(2026, 12, 23)) }
        backup()
        runBlocking { repo.deleteLoan(1) }
        settings.lastDailyCheck = LocalDate.of(2026, 12, 23)
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.single().id)) })
        assertEquals(loan, runBlocking { repo.loan.first() })
        assertNull(settings.lastDailyCheck)
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(manager.localCopies().last().name) })
        assertNull("stan sprzed odtworzenia nie miał rat", runBlocking { repo.loan.first() })
    }

    /** Drugie auto z jednym wpisem; zostaje wybrane. */
    private fun second(name: String = "Drugie") = runBlocking {
        val id = repo.saveCar(Car(0, name, FuelType.DIESEL, 150000, uid = "b"))
        repo.save(Expense(0, id, LocalDate.of(2026, 12, 1), null, listOf(ExpenseItem(3001, 100))))
        id
    }

    @Test fun `każde auto ma kopię we własnym folderze, tylko gdy coś się w nim zmieniło`() {
        fill()
        val id = second()
        assertEquals(BackupResult.Done, backup())
        assertEquals(listOf("Moje auto", "Drugie"), drive.files.map { file -> drive.folders.single { it.id == file.parent }.name })
        assertEquals(listOf(8, 1), drive.files.map { (BackupFormat.read(it.bytes) as ReadResult.Ok).content.entries.size })
        runBlocking { repo.save(Expense(0, id, LocalDate.of(2026, 12, 2), null, listOf(ExpenseItem(3001, 200)))) }
        assertEquals(BackupResult.Done, backup())
        assertEquals(listOf(Car.FIRST, "b", "b"), drive.files.map { it.car })
        assertEquals("przed aktualizacją każde", BackupResult.Done, backup(BackupKind.AKTUALIZACJA, force = true))
        assertEquals(setOf(Car.FIRST, "b"), drive.files.filter { it.kind == "AKTUALIZACJA" }.map { it.car }.toSet())
    }

    @Test fun `limit dziesięciu liczy się osobno, a starszych kopii nie usuwa`() {
        fill()
        second()
        oldBackups(10, car = null)
        oldBackups(10, car = "b")
        backup()
        assertEquals(mapOf(null to 10, "b" to 10, Car.FIRST to 1), drive.files.groupingBy { it.car }.eachCount())
    }

    @Test fun `nieudana kopia jednego auta nie przeszkadza drugiemu, ale ją widać`() {
        fill()
        second()
        drive.corruptUploads = true
        drive.onUpload = { drive.corruptUploads = false }
        assertEquals(BackupResult.Failed("Moje auto: Plik na Dysku różni się od wysłanego. Spróbuj ponownie."), backup())
        assertNotNull(state.dirtySince)
        assertNull("drugie ma już kopię", settings.of("b").dirtySince)
        assertEquals("teraz tylko pierwsze", BackupResult.Done, backup())
        assertEquals(listOf("b", Car.FIRST), drive.files.map { it.car })
    }

    @Test fun `stara kopia dochodzi obok auta założonego w nowej wersji`() {
        fill()
        val old = drive.addFile("autobudzet-stara.json", "DZIENNA", now, String(runBlocking { backup(); drive.files.single().bytes }).replace("\"formatVersion\": 6", "\"formatVersion\": 5").replace(Regex(""",\s*"uid": "auto-1""""), "").toByteArray())
        newPhone()
        second("Nowe")
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(old.id)) })
        assertEquals(listOf("Nowe" to 1, "Moje auto" to 8), runBlocking { repo.cars.first().map { it.name to repo.entriesOf(it.id).size } })
        assertEquals("widać odtworzone", "Moje auto", runBlocking { repo.car.first() }!!.name)
    }

    @Test fun `odtworzenie jednego auta zostawia drugie, a obecny stan odkłada tylko temu pierwszemu`() {
        fill()
        val id = second()
        backup()
        runBlocking { repo.delete(1); repo.save(Expense(0, id, LocalDate.of(2026, 12, 2), null, listOf(ExpenseItem(3001, 200)))) }
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.first { it.car == Car.FIRST }.id)) })
        assertEquals(listOf(8, 2), runBlocking { listOf(1L, id).map { repo.entriesOf(it).size } })
        assertEquals(listOf(Car.FIRST to 7), manager.localCopies().map { it.car to it.entryCount })
        assertNotNull("zmiana drugiego dalej czeka na kopię", settings.of("b").dirtySince)
    }

    @Test fun `wszystkie auta naraz wracają na nowy telefon, a przy jednej uszkodzonej kopii żadne`() {
        fill()
        second()
        backup()
        val ids = drive.files.map { it.id }
        newPhone()
        val damaged = drive.addFile("autobudzet-a.json", "DZIENNA", now, "{".toByteArray())
        assertEquals(RestoreResult.Damaged, runBlocking { manager.restore(listOf(ids[0], damaged.id)) })
        assertEquals(0, runBlocking { repo.cars.first().size })
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(ids.reversed()) })
        assertEquals("kolejność aut zostaje", listOf("Moje auto" to 8, "Drugie" to 1), runBlocking { repo.cars.first().map { it.name to repo.entriesOf(it.id).size } })
        assertEquals(listOf(null, null), listOf(state.dirtySince, settings.of("b").dirtySince))
    }

    @Test fun `w telefonie zostaje pięć ostatnich stanów każdego auta, także te sprzed aktualizacji`() {
        fill()
        val id = second()
        backup()
        val bytes = drive.files.first().bytes
        safety.mkdirs()
        (1..3).forEach { File(safety, "%06d.json".format(it)).writeBytes(bytes) }
        runBlocking { manager.keepOnPhone(setOf(id)); repeat(4) { manager.keepOnPhone(setOf(1)) } }
        val copies = manager.localCopies()
        assertEquals(mapOf(Car.FIRST to 5, "b" to 1), copies.groupingBy { it.car }.eachCount())
        assertEquals(listOf("000003.json"), copies.map { it.name }.filter { '-' !in it }.sorted())
    }

    @Test fun `auto z samymi terminami albo ratami też ma kopię i jest odkładane przed zastąpieniem`() {
        fill()
        backup()
        val id = runBlocking {
            val id = repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 150000, uid = "b"))
            repo.save(Reminder(0, id, "OC", LocalDate.of(2027, 10, 27), null, 12, null))
            id
        }
        assertEquals(BackupResult.Done, backup())
        assertEquals("b" to "0", drive.files.last().run { car to entries })
        runBlocking { repo.save(Loan(id, 50000, YearMonth.of(2027, 1), 10, 5), LocalDate.of(2026, 12, 23)) }
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.last().id)) })
        assertEquals(listOf("OC") to null, runBlocking { repo.remindersOf(id).map { it.name } to repo.loan.first() })
        assertEquals("raty da się odzyskać", RestoreResult.Done, runBlocking { manager.restoreLocal(manager.localCopies().single { it.car == "b" }.name) })
        assertEquals(50000L, runBlocking { repo.loan.first() }!!.amountGr)
    }

    private fun delete(id: Long) = runBlocking { manager.keepBeforeDelete(id); repo.deleteCar(id) }

    @Test fun `usunięte auto wraca ze stanu odłożonego w telefonie i z kopii na Dysku, a jego kopii nikt nie kasuje`() {
        fill()
        val id = second()
        backup()
        runBlocking { repo.save(Expense(0, id, LocalDate.of(2026, 12, 2), null, listOf(ExpenseItem(3001, 200)))) }
        delete(id)
        repeat(12) { day ->
            drive.now = now.plus(Duration.ofDays(day.toLong()))
            runBlocking { repo.save(Expense(0, 1, LocalDate.of(2026, 12, 1), null, listOf(ExpenseItem(3001, 100)))) }
            assertEquals(BackupResult.Done, backup())
        }
        assertEquals("także przy sprzątaniu starych kopii pierwszego auta", 1, drive.files.count { it.car == "b" })
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(manager.localCopies().single().name) })
        fun second() = runBlocking { repo.cars.first().single { it.uid == "b" } }
        assertEquals("także zmiany, których nie było na Dysku", 2, runBlocking { repo.entriesOf(second().id).size })
        delete(second().id)
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(drive.files.single { it.car == "b" }.id)) })
        assertEquals(1, runBlocking { repo.entriesOf(second().id).size })
        assertEquals("pierwsze auto przez cały czas bez zmian", 20, runBlocking { repo.entriesOf(1).size })
    }

    @Test fun `auto sprzed obsługi kilku aut też wraca po usunięciu, z kopii w telefonie i z dawnej kopii`() {
        fill()
        backup()
        val old = drive.addFile("autobudzet-stara.json", "DZIENNA", now, drive.files.single().bytes)
        val before = entries()
        delete(1)
        assertNull(runBlocking { repo.car.first() })
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(manager.localCopies().single().name) })
        assertEquals(before, entries())
        delete(1)
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(listOf(old.id)) })
        assertEquals(before to Car.FIRST, entries() to runBlocking { repo.car.first() }!!.uid)
    }

    @Test fun `dane pustego auta też są odkładane przed usunięciem`() {
        val id = runBlocking { repo.saveCar(Car(0, "Puste", FuelType.DIESEL, 5, vin = "VIN0", uid = "b")) }
        delete(id)
        val copy = manager.localCopies().single()
        assertEquals("Puste" to 0, copy.carName to copy.entryCount)
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(copy.name) })
        assertEquals("VIN0", runBlocking { repo.car.first() }!!.vin)
    }
}
