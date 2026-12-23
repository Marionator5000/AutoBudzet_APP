package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class BackupFormatTest {
    private val at = Instant.parse("2026-12-23T18:40:05Z")
    private val content = BackupContent(
        car = Car(1, "Moje auto „żółte”", FuelType.BENZYNA, 80000, "Marka", null, 2018, "XX 00000", null, 50500),
        categories = listOf(Category(1, "OC/AC", true), Category(9, "Winiety", false)),
        entries = listOf(
            refuel(1, "12-21", 84320, 44.1).copy(station = "Przy obwodnicy", missedPrevious = true, full = false),
            expense(2, "12-14", category = 9, km = 84000, description = "Czechy"), expense(3, "12-15").copy(time = LocalTime.of(14, 18)),
            service(4, "12-03", 83790, "Olej" to 26900L, "Filtr" to 4030L).copy(workshop = "Warsztat"),
        ),
        createdAt = at,
        reminders = listOf(
            Reminder(1, 1, "OC/AC", day("10-27"), null, 12, null), Reminder(4, 1, "Olej i filtr", day("12-30"), 90000, 12, 15000, ReminderStage.EARLY),
        ),
    )

    private fun write(content: BackupContent = this.content) =
        BackupFormat.write(content.car, content.categories, content.entries, appVersion = 3, at = content.createdAt, reminders = content.reminders)

    private fun text() = write().decodeToString()

    @Test
    fun `odczyt oddaje dokładnie to, co zapisano`() = assertEquals(ReadResult.Ok(content), BackupFormat.read(write()))

    @Test
    fun `plik jest zwykłym tekstem z polskimi literami`() {
        assertTrue(text().contains("Moje auto „żółte”"))
        assertTrue(text().contains("\"formatVersion\": 3"))
    }

    @Test
    fun `nieznane pole nie psuje odczytu`() =
        assertEquals(ReadResult.Ok(content), BackupFormat.read(text().replaceFirst("{", "{\"nowe\": 5,").toByteArray()))

    @Test
    fun `kopia z nowszej wersji jest rozpoznana, nawet gdy reszta wygląda inaczej`() {
        assertEquals(ReadResult.TooNew(appVersion = 500), BackupFormat.read("""{"formatVersion": 4, "appVersion": 500, "auta": []}""".toByteArray()))
    }

    @Test
    fun `kopia sprzed terminów odtwarza się bez nich`() {
        val old = """
            {"formatVersion": 1, "appVersion": 6, "createdAt": "2026-12-23T18:40:05Z",
             "car": {"id": 1, "name": "Moje auto", "fuel": "BENZYNA", "startOdometerKm": 0, "make": null, "model": null, "year": null, "plate": null, "vin": null, "tankMl": null},
             "categories": [{"id": 3, "name": "Myjnia", "builtIn": true}],
             "entries": [{"id": 2, "carId": 1, "kind": "wydatek", "date": "2026-12-14", "odometerKm": null, "amountGr": 3500, "categoryId": 3}]}
        """.toByteArray()
        val car = Car(1, "Moje auto", FuelType.BENZYNA, 0)
        assertEquals(ReadResult.Ok(BackupContent(car, listOf(Category(3, "Myjnia", true)), listOf(expense(2, "12-14", category = 3)), at)), BackupFormat.read(old))
    }

    @Test
    fun `ucięty, pusty i obcy plik są uszkodzone`() {
        val bytes = write()
        assertEquals(ReadResult.Damaged, BackupFormat.read(bytes.copyOf(bytes.size / 2)))
        assertEquals(ReadResult.Damaged, BackupFormat.read(ByteArray(0)))
        assertEquals(ReadResult.Damaged, BackupFormat.read("""{"proba":"AutoBudżet 0.001"}""".toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("BENZYNA", "WODA").toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("2026-12-21", "2026-13-41").toByteArray()))
    }
}
