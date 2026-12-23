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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

    private fun backup(kind: BackupKind = BackupKind.DZIENNA, force: Boolean = false) = runBlocking { manager.backup(kind, force) }
    private fun entries() = runBlocking { repo.entries.first() }.sortedBy { it.id }

    @Test fun `udana kopia jest w folderze, ma czytelną nazwę i całą treść`() {
        fill()
        assertEquals(BackupResult.Done, backup())
        val file = drive.files.single()
        assertEquals("autobudzet-2026-12-23-1840.json", file.name)
        val content = (BackupFormat.read(file.bytes) as ReadResult.Ok).content
        assertEquals(entries(), content.entries.sortedBy { it.id })
        assertEquals(now, settings.lastBackupAt)
        assertNull(settings.dirtySince)
    }

    @Test fun `kopia przed aktualizacją ma dopisek w nazwie i powstaje nawet bez zmian`() {
        fill()
        backup()
        assertEquals(BackupResult.NothingToDo, backup())
        assertEquals(BackupResult.Done, backup(BackupKind.AKTUALIZACJA, force = true))
        assertEquals("autobudzet-2026-12-23-1840-przed-aktualizacja.json", drive.files.last().name)
        assertEquals("AKTUALIZACJA", drive.files.last().kind)
    }

    @Test fun `pusta aplikacja nie robi kopii nawet na żądanie`() {
        assertEquals(BackupResult.NothingToDo, backup(force = true))
        runBlocking { repo.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000)) }
        assertEquals(BackupResult.NothingToDo, backup(force = true))
        assertTrue(drive.files.isEmpty())
    }

    private fun oldBackups(count: Int) =
        (1..count).forEach { drive.addFile("autobudzet-stara-$it.json", "DZIENNA", now.minus(Duration.ofDays(it.toLong()))) }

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
        assertNull(settings.lastBackupAt)
        assertNotNull(settings.dirtySince)
    }

    @Test fun `zerwane połączenie nie usuwa starych kopii i nie udaje sukcesu`() {
        fill()
        oldBackups(10)
        drive.dropConnectionOnUpload = true
        assertEquals(BackupResult.Failed("Brak połączenia z internetem."), backup())
        assertEquals(10, drive.files.size)
        assertNull(settings.lastBackupAt)
        assertNotNull(settings.dirtySince)
    }

    @Test fun `zmiana zrobiona w trakcie wysyłania czeka na następną kopię`() {
        fill()
        drive.onUpload = { runBlocking { repo.delete(1) } }
        assertEquals(BackupResult.Done, backup())
        assertNotNull(settings.dirtySince)
        drive.onUpload = {}
        assertEquals(BackupResult.Done, backup())
        assertNull(settings.dirtySince)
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
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(drive.files.single().id) })
        assertEquals(before, entries())
        assertEquals("Moje auto", runBlocking { repo.car.first() }!!.name)
        val saved = (BackupFormat.read(safety.listFiles()!!.single().readBytes()) as ReadResult.Ok).content
        assertEquals("Inne", saved.car.name)
        assertEquals(6, saved.entries.size)
    }

    @Test fun `po odtworzeniu dane są zgodne z kopią, więc nie czekają na następną`() {
        fill()
        backup()
        runBlocking { repo.delete(1); manager.restore(drive.files.single().id) }
        assertNull(settings.dirtySince)
        assertEquals(now, settings.lastBackupAt)
    }

    @Test fun `odtworzenie w świeżej aplikacji nie wymaga auta`() {
        fill()
        backup()
        val bytes = drive.files.single().bytes
        db.clearAllTables()
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(drive.addFile("autobudzet-x.json", "DZIENNA", now, bytes).id) })
        assertEquals(8, entries().size)
    }

    @Test fun `uszkodzona i za nowa kopia nie zmieniają bazy`() {
        fill()
        val before = entries()
        val damaged = drive.addFile("autobudzet-a.json", "DZIENNA", now, "{".toByteArray())
        val tooNew = drive.addFile("autobudzet-b.json", "DZIENNA", now, """{"formatVersion":6,"appVersion":10}""".toByteArray())
        assertEquals(RestoreResult.Damaged, runBlocking { manager.restore(damaged.id) })
        assertEquals(RestoreResult.TooNew, runBlocking { manager.restore(tooNew.id) })
        drive.failWith = 500
        assertTrue(runBlocking { manager.restore(damaged.id) } is RestoreResult.Failed)
        assertEquals(before, entries())
        assertEquals(emptyList<LocalCopy>(), manager.localCopies())
    }

    @Test fun `terminy wracają z kopii razem z wpisami`() {
        fill()
        val reminder = Reminder(0, 1, "OC/AC", LocalDate.of(2027, 10, 27), null, 12, null)
        val id = runBlocking { repo.save(reminder) }
        backup()
        runBlocking { repo.deleteReminder(id) }
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(drive.files.single().id) })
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
        drive.addFile("autobudzet-pelna.json", "DZIENNA", now.minus(Duration.ofDays(60)), entries = 200)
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
        runBlocking { manager.restore(id); manager.restore(id) }
        assertEquals(8, entries().size)
        val copies = manager.localCopies()
        assertEquals(listOf(8, 9), copies.map { it.entryCount })
        settings.reviewCategories = false
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(copies.last().name) })
        assertEquals(mine, entries())
        assertEquals("propozycje kategorii można obejrzeć jeszcze raz", true, settings.reviewCategories)
        assertNotNull("odzyskany stan czeka na nową kopię", settings.dirtySince)
    }

    @Test fun `raty wracają z kopii na Dysku i z kopii w telefonie, a zaległe dojdą jeszcze dziś`() {
        fill()
        val loan = Loan(1, 124500, YearMonth.of(2027, 1), 10, 60)
        runBlocking { repo.save(loan, LocalDate.of(2026, 12, 23)) }
        backup()
        runBlocking { repo.deleteLoan() }
        settings.lastDailyCheck = LocalDate.of(2026, 12, 23)
        assertEquals(RestoreResult.Done, runBlocking { manager.restore(drive.files.single().id) })
        assertEquals(loan, runBlocking { repo.loan.first() })
        assertNull(settings.lastDailyCheck)
        assertEquals(RestoreResult.Done, runBlocking { manager.restoreLocal(manager.localCopies().last().name) })
        assertNull("stan sprzed odtworzenia nie miał rat", runBlocking { repo.loan.first() })
    }
}
