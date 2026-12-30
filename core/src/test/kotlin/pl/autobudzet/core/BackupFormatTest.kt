package pl.autobudzet.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFormatTest {
    private val at = Instant.parse("2026-12-23T18:40:05Z")
    private val content = BackupContent(
        car = Car(1, "Moje auto „żółte”", FuelType.BENZYNA, 80000, "Marka", null, 2018, "XX 00000", null, 50500, now = Reading(81000, day("12-01")), bought = Bought(8500000, day("01-03")), former = Former(day("12-22"), repaying = true, saleGr = 7200000, km = 84500)),
        categories = BuiltInCategories.all + Category(9001, "Winiety", false, parentId = 9000),
        entries = listOf(
            refuel(1, "12-21", 84320, 44.1).copy(station = "Przy obwodnicy", missedPrevious = true, full = false),
            expense(2, "12-14", category = 9001, km = 84000, description = "Czechy"), expense(3, "12-15").copy(time = LocalTime.of(14, 18)),
            service(4, "12-03", 83790, "Olej" to 26900L, "Filtr" to 4030L).copy(place = "Warsztat"),
        ),
        createdAt = at,
        reminders = listOf(
            Reminder(1, 1, "OC/AC", day("10-27"), null, 12, null), Reminder(4, 1, "Olej i filtr", day("12-30"), 90000, 12, 15000, ReminderStage.EARLY),
        ),
        loan = Loan(1, 124500, YearMonth.of(2026, 1), day = 31, count = 60, added = 12, credit = Credit(6000000, day("01-31"), 7483000, listOf(BankBalance(6, 5500000, 747000), BankBalance(12, 5011990, 1494000)))),
    )

    private fun write(content: BackupContent = this.content) =
        BackupFormat.write(content.car, content.categories, content.entries, appVersion = 3, at = content.createdAt, reminders = content.reminders, loan = content.loan)

    private fun text() = write().decodeToString()

    /** Tak czyta się kopię sprzed jednego ubezpieczenia. */
    private fun BackupContent.withPolicies() = copy(entries = entries.map { entry -> if (entry is Expense) entry.copy(items = entry.items.map(OldInsurance::upgrade)) else entry })

    @Test
    fun `odczyt oddaje dokładnie to, co zapisano`() = assertEquals(ReadResult.Ok(content), BackupFormat.read(write()))

    @Test
    fun `plik jest zwykłym tekstem z polskimi literami`() {
        assertTrue(text().contains("Moje auto „żółte”"))
        assertTrue(text().contains("\"formatVersion\": 14"))
    }

    @Test
    fun `nieznane pole nie psuje odczytu`() =
        assertEquals(ReadResult.Ok(content), BackupFormat.read(text().replaceFirst("{", "{\"nowe\": 5,").toByteArray()))

    @Test
    fun `kopia z nowszej wersji jest rozpoznana, nawet gdy reszta wygląda inaczej`() {
        assertEquals(ReadResult.TooNew(appVersion = 500), BackupFormat.read("""{"formatVersion": ${BackupFormat.VERSION + 1}, "appVersion": 500, "auta": []}""".toByteArray()))
    }

    @Test
    fun `kopie z wersji 1-3 dostają nowe kategorie, a kwoty, daty i opisy zostają`() {
        val old = """
            {"formatVersion": 3, "appVersion": 8, "createdAt": "2026-12-23T18:40:05Z",
             "car": {"id": 1, "name": "Moje auto", "fuel": "BENZYNA", "startOdometerKm": 0, "make": null, "model": null, "year": null, "plate": null, "vin": null, "tankMl": null},
             "categories": [{"id": 1, "name": "OC/AC", "builtIn": true}, {"id": 6, "name": "Opony", "builtIn": true}, {"id": 8, "name": "Inne", "builtIn": true}, {"id": 12, "name": "Dywaniki", "builtIn": false}],
             "entries": [
               {"id": 2, "carId": 1, "kind": "wydatek", "date": "2026-12-14", "odometerKm": null, "amountGr": 3500, "categoryId": 1},
               {"id": 3, "carId": 1, "kind": "wydatek", "date": "2026-12-15", "odometerKm": 84000, "amountGr": 120000, "categoryId": 6, "description": "Zimowe", "time": "14:18"},
               {"id": 4, "carId": 1, "kind": "wydatek", "date": "2026-12-16", "odometerKm": null, "amountGr": 7700, "categoryId": 12},
               {"id": 5, "carId": 1, "kind": "serwis", "date": "2026-12-17", "odometerKm": 84100, "amountGr": 30930, "workshop": "U Jana", "items": [{"name": "Olej", "amountGr": 26900}, {"name": "Filtr", "amountGr": 4030}]}]}
        """
        val expected = BackupContent(
            Car(1, "Moje auto", FuelType.BENZYNA, 0), BuiltInCategories.all + Category(12, "Dywaniki", false, parentId = 9000),
            listOf(
                expense(2, "12-14", category = 3001, description = "OC, AC"), expense(3, "12-15", 120000, category = 5000, km = 84000, description = "Zimowe").copy(time = LocalTime.of(14, 18)),
                expense(4, "12-16", 7700, category = 12), service(5, "12-17", 84100, "Olej" to 26900L, "Filtr" to 4030L).copy(place = "U Jana"),
            ),
            at, oldCategories = true,
        )
        assertEquals(ReadResult.Ok(expected), BackupFormat.read(old.toByteArray()))
        val oldest = old.replace("\"formatVersion\": 3", "\"formatVersion\": 1").replace(", \"time\": \"14:18\"", "")
        assertEquals(expected.entries.map { it.withTime(null) }, (BackupFormat.read(oldest.toByteArray()) as ReadResult.Ok).content.entries)
    }

    @Test
    fun `kopia z wersji 4 nie ma rat, a kategorie zostają bez zmian`() {
        val old = text().replace("\"formatVersion\": 14", "\"formatVersion\": 4").replace(Regex(""",\s*"loan": \{.*?]\s*}""", RegexOption.DOT_MATCHES_ALL), "")
        assertEquals(false, old.contains("loan"))
        assertEquals(ReadResult.Ok(content.copy(loan = null).withPolicies()), BackupFormat.read(old.toByteArray()))
    }

    @Test
    fun `kopia z wersji 7 ma pięć podkategorii ubezpieczenia, a po odczytaniu jedną`() {
        val scopes = listOf(3001L to "OC, AC", 3002L to "OC", 3003L to "AC", 3004L to "Assistance", 3005L to "NNW")
        fun copy(version: Int) = write(content.copy(entries = scopes.mapIndexed { i, (id, _) -> expense(i + 1L, "12-14", 100L + i, category = id) })).decodeToString().replace("\"formatVersion\": 14", "\"formatVersion\": $version").toByteArray()
        fun items(bytes: ByteArray) = (BackupFormat.read(bytes) as ReadResult.Ok).content.entries.map { (it as Expense).items.single() }
        assertEquals(scopes.mapIndexed { i, (_, text) -> ExpenseItem(3001, 100L + i, text) }, items(copy(7)))
        assertEquals("w nowej kopii brak zakresu to brak zakresu", ExpenseItem(3001, 100), items(copy(BackupFormat.VERSION)).first())
    }

    @Test
    fun `kopia z wersji 9 nie zna ceny sprzedaży`() {
        val old = Regex(""",\s*"(saleGr|endKm)": \d+""").replace(text().replace("\"formatVersion\": 14", "\"formatVersion\": 9"), "")
        assertEquals(false, old.contains("saleGr"))
        assertEquals(ReadResult.Ok(content.copy(car = content.car.copy(former = Former(day("12-22"), repaying = true)))), BackupFormat.read(old.toByteArray()))
    }

    @Test
    fun `kopia z wersji 6 nie zna zakupu, przebiegu teraz ani kwoty kredytu`() {
        val old = Regex(""",\s*"(nowKm|nowDate|priceGr|boughtOn|formerSince|stillRepaying|saleGr|endKm|creditGr|creditFrom|rateNano)": ("[^"]*"|\d+|true)""").replace(text().replace("\"formatVersion\": 14", "\"formatVersion\": 6"), "")
        assertEquals(false, old.contains("rateNano") || old.contains("nowKm"))
        assertEquals(ReadResult.Ok(content.copy(car = content.car.copy(now = null, bought = null, former = null), loan = content.loan!!.copy(credit = null)).withPolicies()), BackupFormat.read(old.toByteArray()))
        assertEquals("połowa danych o zakupie", ReadResult.Damaged, BackupFormat.read(Regex(""",\s*"boughtOn": "[^"]*"""").replace(text(), "").toByteArray()))
    }

    @Test
    fun `numer auta wraca z kopii, a starsza kopia należy do pierwszego auta`() {
        val other = content.copy(car = content.car.copy(uid = "abc"))
        assertEquals(ReadResult.Ok(other), BackupFormat.read(write(other)))
        val old = write(other).decodeToString().replace("\"formatVersion\": 14", "\"formatVersion\": 5").replace(Regex(""",\s*"uid": "abc""""), "")
        assertEquals(false, old.contains("uid"))
        assertEquals(ReadResult.Ok(content.withPolicies()), BackupFormat.read(old.toByteArray()))
    }

    @Test
    fun `ucięty, pusty i obcy plik są uszkodzone`() {
        val bytes = write()
        assertEquals(ReadResult.Damaged, BackupFormat.read(bytes.copyOf(bytes.size / 2)))
        assertEquals(ReadResult.Damaged, BackupFormat.read(ByteArray(0)))
        assertEquals(ReadResult.Damaged, BackupFormat.read("""{"proba":"AutoBudżet 0.001"}""".toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("BENZYNA", "WODA").toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("auto-1", "../auto").toByteArray()))
        assertEquals(ReadResult.Damaged, BackupFormat.read(text().replace("2026-12-21", "2026-13-41").toByteArray()))
    }

    @Test
    fun `godzina terminu przechodzi przez kopię, a w starszej jej nie ma`() {
        val reminder = Reminder(4, 1, "Badanie techniczne", LocalDate.of(2027, 1, 4), null, 12, null, time = LocalTime.of(18, 30))
        fun file(reminder: Reminder) = BackupFormat.write(content.car, content.categories, emptyList(), 38, content.createdAt, listOf(reminder)).decodeToString()
        fun read(text: String) = (BackupFormat.read(text.toByteArray()) as ReadResult.Ok).content.reminders.single()
        assertEquals(reminder, read(file(reminder)))
        val old = file(reminder).replace("\"formatVersion\": 14", "\"formatVersion\": 12").replace(Regex(""",\s*"time": "18:30""""), "")
        assertTrue("time" !in old)
        assertEquals(reminder.copy(time = null), read(old))
    }

    @Test
    fun `wartość auta przechodzi przez kopię, a w starszej jej nie ma`() {
        val car = content.car.copy(worth = Worth(3400000, LocalDate.of(2026, 12, 28)))
        fun file(car: Car) = BackupFormat.write(car, content.categories, emptyList(), 38, content.createdAt).decodeToString()
        fun read(text: String) = (BackupFormat.read(text.toByteArray()) as ReadResult.Ok).content.car
        assertEquals(car, read(file(car)))
        val old = file(car).replace("\"formatVersion\": 14", "\"formatVersion\": 13").replace(Regex(""",\s*"worthGr": 3400000,\s*"worthOn": "2026-12-28""""), "")
        assertTrue("worth" !in old)
        assertEquals(content.car, read(old))
    }
}
