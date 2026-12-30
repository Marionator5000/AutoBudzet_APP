package pl.autobudzet.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.core.BackupFormat
import pl.autobudzet.core.BankBalance
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Divide
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.OldInsurance
import pl.autobudzet.core.ReadResult
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.Worth
import pl.autobudzet.core.rateNano

/** Baza założona dokładnie tak, jak zrobiła to starsza wersja aplikacji, otwierana przez obecną. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun createOld(version: Int, fill: SQLiteDatabase.() -> Unit) {
        val schema = JSONObject(File("schemas/pl.autobudzet.app.data.AppDatabase/$version.json").readText()).getJSONObject("database")
        val path = context.getDatabasePath("autobudzet.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            schema.getJSONArray("entities").objects().forEach { table ->
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                run(table.getString("createSql"))
                table.optJSONArray("indices")?.objects()?.forEach { run(it.getString("createSql")) }
            }
            schema.getJSONArray("setupQueries").let { queries -> (0 until queries.length()).forEach { db.execSQL(queries.getString(it)) } }
            db.fill()
            db.version = version
        }
    }

    @Test fun `wersja 1 przechodzi na obecną bez utraty wpisów`() = keepsEntriesFrom(1)

    @Test fun `wersja 2 przechodzi na obecną bez utraty wpisów i terminów`() = keepsEntriesFrom(2)

    @Test fun `wersja 3 przechodzi na obecną bez utraty wpisów, terminów i godzin`() = keepsEntriesFrom(3)

    private fun keepsEntriesFrom(version: Int) = runBlocking {
        val time = if (version >= 3) LocalTime.of(14, 18) else null
        createOld(version) {
            execSQL("INSERT INTO cars VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'Marka', NULL, 2018, NULL, NULL, 50000)")
            listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne").forEach {
                execSQL("INSERT INTO categories (name, builtIn) VALUES (?, 1)", arrayOf(it))
            }
            execSQL("INSERT INTO categories VALUES (12, 'Dywaniki', 0)")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, priceMilli, volumeMl, fuel, station, full, missedPrevious) VALUES (5, 1, 'TANKOWANIE', '2026-12-21', 84320, 26813, 6080, 44100, 'BENZYNA', 'Przy obwodnicy', 1, 0)")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, categoryId, description) VALUES (6, 1, 'WYDATEK', '2026-12-14', NULL, 3500, 12, 'Gumowe')")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, workshop) VALUES (7, 1, 'SERWIS', '2026-12-03', 83790, 30930, 'U Jana')")
            execSQL("INSERT INTO service_items VALUES (7, 1, 'Filtr', 4030), (7, 0, 'Olej', 26900)")
            for (category in 1..8) {
                execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, categoryId) VALUES (${20 + category}, 1, 'WYDATEK', '2026-11-0$category', ${83000 + category}, ${100 * category}, $category)")
            }
            if (version >= 2) execSQL("INSERT INTO reminders VALUES (4, 1, 'OC/AC', '2027-10-27', NULL, 12, NULL, 'EARLY')")
            if (version >= 3) execSQL("UPDATE entries SET time = '14:18'")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val snapshot = repo.snapshot(1)!!
        assertEquals(Car(1, "Moje auto", FuelType.BENZYNA, 80000, "Marka", null, 2018, null, null, 50000), snapshot.car)
        assertEquals((BuiltInCategories.all + Category(12, "Dywaniki", false, parentId = 9000)).toSet(), snapshot.categories.toSet())
        fun expense(id: Long, date: LocalDate, km: Int?, vararg items: ExpenseItem) = Expense(id, 1, date, km, items.toList(), time = time)
        val simple = listOf(3001L, 7001L, 6005L, 7003L, 7006L, 5000L, 3006L, 9000L)
            .mapIndexed { i, id -> expense(21L + i, LocalDate.of(2026, 11, i + 1), 83001 + i, ExpenseItem(id, 100L * (i + 1), if (id == BuiltInCategories.POLICY) "OC, AC" else null)) }
        assertEquals(
            listOf(
                Refuel(5, 1, LocalDate.of(2026, 12, 21), 84320, 26813, 6080, 44100, FuelType.BENZYNA, "Przy obwodnicy", true, false, time),
                expense(6, LocalDate.of(2026, 12, 14), null, ExpenseItem(12, 3500, "Gumowe")),
                expense(7, LocalDate.of(2026, 12, 3), 83790, ExpenseItem(4000, 26900, "Olej"), ExpenseItem(4000, 4030, "Filtr")).copy(place = "U Jana"),
            ) + simple,
            snapshot.entries,
        )
        assertEquals(if (version >= 2) listOf(4L) else emptyList(), snapshot.reminders.map { it.id })
        if (version == 3) assertEquals("odtworzenie starej kopii daje dokładnie to samo", snapshot, oldBackup())
        assertEquals("nowy wpis nie dostaje numeru starego", 29, repo.save(simple.first().copy(id = 0)))
        assertEquals("baza jest spójna", 0, db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.count })
        db.close()
    }

    @Test fun `wersja 4 przechodzi na obecną bez zmian, a raty da się dodać`() = runBlocking {
        createOld(4) {
            execSQL("INSERT INTO cars VALUES (1, 'Moje auto', 'BENZYNA', 80000, NULL, NULL, NULL, NULL, NULL, NULL)")
            BuiltInCategories.all.forEach { execSQL("INSERT INTO categories VALUES (?, ?, 1, ?)", arrayOf<Any?>(it.id, it.name, it.parentId)) }
            execSQL("INSERT INTO categories VALUES (9001, 'Narty', 0, 8000)")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, place, time) VALUES (7, 1, 'WYDATEK', '2026-12-03', 83790, 30930, 'U Jana', '14:18')")
            execSQL("INSERT INTO expense_items VALUES (7, 1, 9001, 4030, NULL), (7, 0, 4002, 26900, '5W30')")
            execSQL("INSERT INTO reminders VALUES (4, 1, 'OC/AC', '2027-10-27', NULL, 12, NULL, 'EARLY')")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val entry = Expense(7, 1, LocalDate.of(2026, 12, 3), 83790, listOf(ExpenseItem(4002, 26900, "5W30"), ExpenseItem(9001, 4030)), "U Jana", LocalTime.of(14, 18))
        val snapshot = repo.snapshot(1)!!
        assertEquals(listOf(entry) to null, snapshot.entries to snapshot.loan)
        assertEquals(BuiltInCategories.all.size + 1 to listOf(4L), snapshot.categories.size to snapshot.reminders.map { it.id })
        repo.save(Loan(1, 124500, YearMonth.of(2026, 12), 10, 3), LocalDate.of(2026, 12, 23))
        assertEquals(1 to 2, repo.loan.first()!!.added to repo.entries.first().size)
        assertEquals("baza jest spójna", 0, db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.count })
        db.close()
    }

    @Test fun `wersja 5 przechodzi na obecną, a jej auto zostaje pierwsze i zachowuje stan kopii`() = runBlocking {
        createOld(5) {
            execSQL("INSERT INTO cars VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'Marka', 'Model', 2018, 'XX 00000', 'VIN0', 50000)")
            BuiltInCategories.all.forEach { execSQL("INSERT INTO categories VALUES (?, ?, 1, ?)", arrayOf<Any?>(it.id, it.name, it.parentId)) }
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr) VALUES (7, 1, 'WYDATEK', '2026-12-03', 83790, 26900)")
            execSQL("INSERT INTO expense_items VALUES (7, 0, 4002, 26900, '5W30')")
            execSQL("INSERT INTO reminders VALUES (4, 1, 'OC/AC', '2027-10-27', NULL, 12, NULL, 'EARLY')")
            execSQL("INSERT INTO loans VALUES (1, 124500, '2026-01', 10, 60, 12)")
        }
        // Tak zapisywała to wersja 0.015
        context.getSharedPreferences("ustawienia", Context.MODE_PRIVATE).edit().putLong("ostatnia-kopia", 1000).putLong("zmiany-od", 2000).putLong("numer-zmiany", 9).putBoolean("nowe-kategorie", false).commit()
        val settings = SettingsStore(context)
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, settings)
        val car = Car(1, "Moje auto", FuelType.BENZYNA, 80000, "Marka", "Model", 2018, "XX 00000", "VIN0", 50000, uid = "auto-1")
        assertEquals(car, repo.car.first())
        assertEquals(listOf(Expense(7, 1, LocalDate.of(2026, 12, 3), 83790, listOf(ExpenseItem(4002, 26900, "5W30")))), repo.entries.first())
        assertEquals(listOf(4L) to Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, 12), repo.reminders.first().map { it.id } to repo.loan.first())
        settings.of(car.uid).run { assertEquals(listOf(1000L, 2000L, 9L, false), listOf(lastBackupAt!!.toEpochMilli(), dirtySince!!.toEpochMilli(), changeId, reviewCategories)) }
        assertEquals(2L, repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 0, uid = "b")))
        assertEquals("baza jest spójna", 0, db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.count })
        db.close()
    }

    @Test fun `wersja 6 przechodzi na obecną, a zakupu i kwoty kredytu jeszcze nie zna`() = runBlocking {
        createOld(6) {
            execSQL("INSERT INTO cars VALUES (1, 'Moje auto', 'BENZYNA', 80000, NULL, NULL, NULL, NULL, NULL, NULL, 'auto-1'), (2, 'Drugie', 'DIESEL', 5, NULL, NULL, NULL, NULL, NULL, NULL, 'b')")
            BuiltInCategories.all.filter { it.id != BuiltInCategories.INTEREST }.forEach { execSQL("INSERT INTO categories VALUES (?, ?, 1, ?)", arrayOf<Any?>(it.id, it.name, it.parentId)) }
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr) VALUES (7, 1, 'WYDATEK', '2026-01-10', 80100, 124500)")
            execSQL("INSERT INTO expense_items VALUES (7, 0, 2003, 124500, '1 z 60')")
            execSQL("INSERT INTO loans VALUES (1, 124500, '2026-01', 10, 60, 1)")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        assertEquals(listOf(Car(1, "Moje auto", FuelType.BENZYNA, 80000), Car(2, "Drugie", FuelType.DIESEL, 5, uid = "b")), repo.cars.first())
        val loan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, 1)
        assertEquals(loan, repo.loan.first())
        val credit = Credit(6000000, LocalDate.of(2026, 1, 10), rateNano(6000000, 124500, 60)!!)
        repo.save(loan.copy(credit = credit), LocalDate.of(2026, 1, 20), divide = Divide.UNDIVIDED)
        assertEquals("nowa podkategoria już jest", listOf(ExpenseItem(2003, 79586, "1 z 60"), ExpenseItem(2006, 44914)), (repo.entries.first().single() as Expense).items)
        assertEquals(credit, repo.loan.first()!!.credit)
        db.close()
    }

    @Test fun `wersja 7 - pięć podkategorii ubezpieczenia staje się jedną, a reszta bez zmian`() = runBlocking {
        val old = listOf(3001L to "OC i AC", 3002L to "OC", 3003L to "AC", 3004L to "Assistance", 3005L to "NNW", 3006L to "Badanie techniczne")
        val items = listOf(3001L to null, 3002L to " PZU ", 3003L to "ac", 3004L to "", 3005L to "Warta; rata 1", 3006L to "OC", 3001L to "OC", 3002L to "Oc", 9050L to "moje")
        createOld(7) {
            execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1')")
            execSQL("INSERT INTO categories VALUES (3000, 'Ubezpieczenie i formalności', 1, NULL)")
            old.forEach { (id, name) -> execSQL("INSERT INTO categories VALUES (?, ?, 1, 3000)", arrayOf<Any?>(id, name)) }
            execSQL("INSERT INTO categories VALUES (9050, 'Ubezpieczenie', 0, 3000)")
            items.forEachIndexed { i, (id, text) ->
                execSQL("INSERT INTO entries (id, carId, kind, date, amountGr) VALUES (${i + 1}, 1, 'WYDATEK', '2026-01-0${i + 1}', ${100 + i})")
                execSQL("INSERT INTO expense_items VALUES (${i + 1}, 0, $id, ${100 + i}, ?)", arrayOf<Any?>(text))
            }
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val now = repo.entries.first().sortedBy { it.id }.map { (it as Expense).items.single() }
        assertEquals(listOf("OC, AC", "OC; PZU", "AC", "Assistance", "NNW; Warta; rata 1", "OC", "OC, AC; OC", "OC", "moje"), now.map { it.description })
        assertEquals(listOf(3001L, 3001L, 3001L, 3001L, 3001L, 3006L, 3001L, 3001L, 3001L) to (100L..108L).toList(), now.map { it.categoryId } to now.map { it.amountGr })
        assertEquals("baza robi to samo co odczyt dawnej kopii", items.dropLast(1).map { (id, text) -> OldInsurance.upgrade(ExpenseItem(id, 0, text)).run { categoryId to description } }, now.dropLast(1).map { it.categoryId to it.description })
        assertEquals("dawnych podkategorii i drugiej o tej nazwie już nie ma", BuiltInCategories.all.toSet(), repo.categories.first().toSet())
        assertEquals("baza jest spójna", 0, db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { it.count })
        db.close()
    }

    @Test fun `wersja 8 przechodzi na obecną, a jej auta są nadal obecne`() = runBlocking {
        createOld(8) {
            execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid, priceGr, boughtOn) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1', 8500000, '2025-12-03')")
            execSQL("INSERT INTO reminders VALUES (4, 1, 'OC/AC', '2027-10-27', NULL, 12, NULL, 'EARLY')")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        assertEquals(Car(1, "Moje auto", FuelType.BENZYNA, 80000, bought = Bought(8500000, LocalDate.of(2025, 12, 3))), repo.car.first())
        assertEquals(1, repo.reminders.first().size)
        db.close()
    }

    @Test fun `wersja 9 przechodzi na obecną, a dawne auto nie ma ceny sprzedaży`() = runBlocking {
        createOld(9) {
            execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid, formerSince, stillRepaying) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1', '2026-12-20', 1), (2, 'Drugie', 'DIESEL', 5, 'b', NULL, NULL)")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        assertEquals(listOf(Former(LocalDate.of(2026, 12, 20), repaying = true), null), repo.cars.first().map { it.former })
        val sold = Former(LocalDate.of(2026, 12, 21), saleGr = 7200000, km = 84500)
        repo.setFormer(1, sold)
        assertEquals(sold, repo.cars.first()[0].former)
        db.close()
    }

    @Test fun `wersja 10 przechodzi na obecną, a kredyt nie ma jeszcze kwoty z banku`() = runBlocking {
        createOld(10) {
            execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1')")
            execSQL("INSERT INTO loans VALUES (1, 124500, '2026-01', 10, 60, 12, 6000000, '2026-01-10', NULL)")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val loan = Loan(1, 124500, YearMonth.of(2026, 1), 10, 60, 12, Credit(6000000, LocalDate.of(2026, 1, 10)))
        assertEquals(loan, repo.loan(1).first())
        val confirmed = loan.copy(credit = loan.credit!!.copy(bank = listOf(BankBalance(6, 5500000, 747000), BankBalance(12, 5011990, 1494000))))
        repo.save(confirmed, LocalDate.of(2026, 12, 26))
        assertEquals(confirmed, repo.loan(1).first())
        db.close()
    }

    /** Kopia zrobiona przez wersję 0.008 z tych samych danych. */
    private fun oldBackup(): Snapshot {
        val names = listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne")
            .mapIndexed { i, name -> """{"id": ${i + 1}, "name": "$name", "builtIn": true}""" } + """{"id": 12, "name": "Dywaniki", "builtIn": false}"""
        fun entry(id: Int, kind: String, date: String, km: Int?, amount: Int, rest: String) =
            """{"id": $id, "carId": 1, "kind": "$kind", "date": "$date", "odometerKm": $km, "amountGr": $amount, "time": "14:18", $rest}"""
        val entries = listOf(
            entry(5, "tankowanie", "2026-12-21", 84320, 26813, """"priceMilli": 6080, "volumeMl": 44100, "fuel": "BENZYNA", "station": "Przy obwodnicy", "full": true, "missedPrevious": false"""),
            entry(6, "wydatek", "2026-12-14", null, 3500, """"categoryId": 12, "description": "Gumowe""""),
            entry(7, "serwis", "2026-12-03", 83790, 30930, """"workshop": "U Jana", "items": [{"name": "Olej", "amountGr": 26900}, {"name": "Filtr", "amountGr": 4030}]"""),
        ) + (1..8).map { entry(20 + it, "wydatek", "2026-11-0$it", 83000 + it, 100 * it, """"categoryId": $it""") }
        val file = """
            {"formatVersion": 3, "appVersion": 8, "createdAt": "2026-12-23T18:40:05Z",
             "car": {"id": 1, "name": "Moje auto", "fuel": "BENZYNA", "startOdometerKm": 80000, "make": "Marka", "model": null, "year": 2018, "plate": null, "vin": null, "tankMl": 50000},
             "categories": [${names.joinToString()}], "entries": [${entries.joinToString()}],
             "reminders": [{"id": 4, "carId": 1, "name": "OC/AC", "date": "2027-10-27", "odometerKm": null, "repeatMonths": 12, "repeatKm": null, "notified": "EARLY"}]}
        """
        val content = (BackupFormat.read(file.toByteArray()) as ReadResult.Ok).content
        val other = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).addCallback(AppDatabase.SEED).build()
        return try {
            runBlocking { EntryRepository(other, SettingsStore(context)).run { restore(listOf(Snapshot(content.car, content.categories, content.entries, content.reminders))); snapshot(1)!! } }
        } finally {
            other.close()
        }
    }

    /** Osobny test na końcu, bo klasa zakłada tę samą bazę od nowa. */
    @Test fun `termin z wersji 0_037 zostaje i dostaje zwykłą godzinę`() = runBlocking {
        createOld(11) {
            execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1')")
            execSQL("INSERT INTO reminders VALUES (4, 1, 'Próba', '2026-12-31', NULL, NULL, NULL, 'NONE')")
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val old = Reminder(4, 1, "Próba", LocalDate.of(2026, 12, 31), null, null, null)
        assertEquals(listOf(old), repo.reminders.first())
        assertEquals(LocalTime.of(9, 0), old.at)
        repo.save(old.copy(time = LocalTime.of(18, 30)))
        assertEquals(LocalTime.of(18, 30), repo.allReminders.first().single().time)
        db.close()
    }

    @Test fun `auto z wersji 0_038 zostaje, a wartość można mu dopisać`() = runBlocking {
        createOld(12) { execSQL("INSERT INTO cars (id, name, fuel, startOdometerKm, uid, priceGr, boughtOn) VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'auto-1', 5390000, '2025-01-02')") }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val old = repo.cars.first().single()
        assertEquals(5390000L to null, old.bought!!.priceGr to old.worth)
        val worth = Worth(3400000, LocalDate.of(2026, 12, 28))
        repo.setWorth(1, worth)
        assertEquals(old.copy(worth = worth), repo.cars.first().single())
        repo.setWorth(1, null)
        assertEquals(old, repo.cars.first().single())
        db.close()
    }
}
