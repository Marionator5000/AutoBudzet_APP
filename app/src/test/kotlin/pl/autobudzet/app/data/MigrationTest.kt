package pl.autobudzet.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.core.Car
import pl.autobudzet.core.Category
import pl.autobudzet.core.Expense
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import pl.autobudzet.core.Service
import pl.autobudzet.core.ServiceItem
import java.io.File
import java.time.LocalDate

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

    @Test fun `wersja 2 przechodzi na obecną bez utraty wpisów i terminów`() {
        keepsEntriesFrom(2, "INSERT INTO reminders VALUES (4, 1, 'OC/AC', '2027-10-27', NULL, 12, NULL, 'EARLY')") { reminders ->
            assertEquals(listOf(Reminder(4, 1, "OC/AC", LocalDate.of(2027, 10, 27), null, 12, null, ReminderStage.EARLY)), reminders)
        }
    }

    private fun keepsEntriesFrom(version: Int, extra: String? = null, check: (List<Reminder>) -> Unit = {}) = runBlocking {
        createOld(version) {
            execSQL("INSERT INTO cars VALUES (1, 'Moje auto', 'BENZYNA', 80000, 'Marka', NULL, 2018, NULL, NULL, 50000)")
            execSQL("INSERT INTO categories VALUES (3, 'Myjnia', 1), (12, 'Dywaniki', 0)")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, priceMilli, volumeMl, fuel, station, full, missedPrevious) VALUES (5, 1, 'TANKOWANIE', '2026-12-21', 84320, 26813, 6080, 44100, 'BENZYNA', 'Przy obwodnicy', 1, 0)")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, categoryId, description) VALUES (6, 1, 'WYDATEK', '2026-12-14', NULL, 3500, 12, 'Gumowe')")
            execSQL("INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, workshop) VALUES (7, 1, 'SERWIS', '2026-12-03', 83790, 30930, NULL)")
            execSQL("INSERT INTO service_items VALUES (7, 0, 'Olej', 26900), (7, 1, 'Filtr', 4030)")
            extra?.let(::execSQL)
        }
        val db = AppDatabase.open(context)
        val repo = EntryRepository(db, SettingsStore(context))
        val snapshot = repo.snapshot()!!
        assertEquals(Car(1, "Moje auto", FuelType.BENZYNA, 80000, "Marka", null, 2018, null, null, 50000), snapshot.car)
        assertEquals(listOf(Category(3, "Myjnia", true), Category(12, "Dywaniki", false)), snapshot.categories)
        assertEquals(
            listOf(
                Refuel(5, 1, LocalDate.of(2026, 12, 21), 84320, 26813, 6080, 44100, FuelType.BENZYNA, "Przy obwodnicy", true, false),
                Expense(6, 1, LocalDate.of(2026, 12, 14), null, 3500, 12, "Gumowe"),
                Service(7, 1, LocalDate.of(2026, 12, 3), 83790, null, listOf(ServiceItem("Olej", 26900), ServiceItem("Filtr", 4030))),
            ),
            snapshot.entries,
        )
        check(snapshot.reminders)
        val reminder = Reminder(0, 1, "Przegląd", LocalDate.of(2027, 1, 5), null, 12, null)
        val id = repo.save(reminder)
        assertEquals(snapshot.reminders + reminder.copy(id = id), repo.reminders.first())
        db.close()
    }
}
