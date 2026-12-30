package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {
    private val car = Car(1, "Auto", FuelType.BENZYNA, 150000)

    private val today = LocalDate.of(2026, 12, 23)
    private fun reminder(date: LocalDate? = null, km: Int? = null, months: Int? = null, repeatKm: Int? = null) =
        Reminder(1, 1, "Termin", date, km, months, repeatKm)

    private fun Reminder.at(km: Int? = 84390, perDay: Int? = 34200) = status(km?.let { Mileage(it, perDay) }, today)

    // Przewidywany przebieg

    @Test
    fun `przebieg rośnie w tempie z ostatnich 90 dni`() {
        val entries = listOf(refuel(1, "05-01", 60000), refuel(2, "09-17", 83420), refuel(3, "11-01", 83900), refuel(4, "12-16", 84320))
        assertEquals(Mileage(84390, 10000), estimateMileage(car, entries, today))
    }

    @Test
    fun `bez tempa zostaje ostatni odczyt`() {
        assertNull(estimateMileage(car, listOf(expense(1, "12-01")), today))
        assertEquals("bez odczytu liczy się początkowy", Mileage(150000, null), currentMileage(car, listOf(expense(1, "12-01")), today))
        assertEquals(Mileage(84320, null), estimateMileage(car, listOf(refuel(1, "12-01", 84320)), today))
        assertEquals("trzy dni to za mało na tempo", Mileage(84320, null), estimateMileage(car, listOf(refuel(1, "12-01", 83000), refuel(2, "12-04", 84320)), today))
        assertEquals("auto stało", Mileage(84320, null), estimateMileage(car, listOf(refuel(1, "10-01", 84320), expense(2, "12-04", km = 84320)), today))
    }

    @Test
    fun `nowy licznik nie daje ujemnego tempa`() {
        val entries = listOf(refuel(1, "11-01", 84000), refuel(2, "11-11", 84100), service(3, "11-12", 0, "Licznik" to 1L), refuel(4, "12-21", 300))
        assertEquals(Mileage(316, 8000), estimateMileage(car, entries, today))
    }

    // Ile zostało

    @Test
    fun `termin z datą`() {
        fun days(n: Long) = reminder(today.plusDays(n)).at().run { Triple(daysLeft, stage, overdue) }
        assertEquals(Triple(8, ReminderStage.NONE, false), days(8))
        assertEquals(Triple(7, ReminderStage.EARLY, false), days(7))
        assertEquals(Triple(1, ReminderStage.EARLY, false), days(1))
        assertEquals(Triple(0, ReminderStage.DUE, false), days(0))
        assertEquals(Triple(-1, ReminderStage.DUE, true), days(-1))
    }

    @Test
    fun `termin z przebiegiem`() {
        fun km(n: Int) = reminder(km = 84390 + n).at().run { Triple(kmLeft, stage, overdue) }
        assertEquals(Triple(301, ReminderStage.NONE, false), km(301))
        assertEquals(Triple(300, ReminderStage.EARLY, false), km(300))
        assertEquals(Triple(0, ReminderStage.DUE, false), km(0))
        assertEquals(Triple(-5, ReminderStage.DUE, true), km(-5))
        assertEquals(167 to true, reminder(km = 90070).at().run { daysLeft to estimated })
    }

    @Test
    fun `bez tempa albo odczytu nie zgaduje dni`() {
        assertEquals(ReminderStatus(reminder(km = 90000), null, 5610, false, ReminderStage.NONE, false), reminder(km = 90000).at(perDay = null))
        assertEquals(ReminderStatus(reminder(km = 90000), null, null, false, ReminderStage.NONE, false), reminder(km = 90000).at(km = null))
    }

    @Test
    fun `data i przebieg - liczy się bliższe`() {
        assertEquals(30 to false, reminder(today.plusDays(30), 90070).at().run { daysLeft to estimated })
        assertEquals(167 to true, reminder(today.plusDays(300), 90070).at().run { daysLeft to estimated })
        assertEquals(ReminderStage.EARLY, reminder(today.plusDays(300), 84600).at().stage)
        assertEquals("przebieg minął, choć data nie", Triple(0, ReminderStage.DUE, true), reminder(today.plusDays(300), 84300).at().run { Triple(daysLeft, stage, overdue) })
    }

    @Test
    fun `najpierw po terminie, potem najbliższe, na końcu bez znanej liczby dni`() {
        val late = reminder(today.minusDays(3)).at()
        val soon = reminder(today.plusDays(6)).at()
        val far = reminder(km = 90070).at()
        val unknown = reminder(km = 90000).at(perDay = null)
        assertEquals(listOf(late, soon, far, unknown), sortReminders(listOf(unknown, far, soon, late)))
    }

    // Następny termin

    @Test
    fun `polisa zachowuje swój dzień, także opłacona wcześniej`() {
        val policy = reminder(LocalDate.of(2026, 10, 27), months = 12).copy(notified = ReminderStage.DUE)
        val next = policy.copy(date = LocalDate.of(2027, 10, 27), notified = ReminderStage.NONE)
        assertEquals(next, policy.next(LocalDate.of(2026, 10, 20), null))
        assertEquals(next, policy.next(LocalDate.of(2026, 11, 20), null))
        assertEquals("ponad miesiąc obok liczy od zrobienia", LocalDate.of(2027, 12, 1), policy.next(LocalDate.of(2026, 12, 1), null)?.date)
        assertEquals(LocalDate.of(2027, 5, 1), policy.next(LocalDate.of(2026, 5, 1), null)?.date)
    }

    @Test
    fun `olej liczy się od dnia i przebiegu wymiany`() {
        val oil = reminder(LocalDate.of(2026, 12, 30), 90000, months = 12, repeatKm = 15000)
        assertEquals(reminder(LocalDate.of(2027, 12, 23), 99400, 12, 15000), oil.next(today, 84400))
        assertEquals("bez odczytu od planowanego przebiegu", 105000, oil.next(today, null)?.odometerKm)
    }

    @Test
    fun `koniec miesiąca i brak powtarzania`() {
        assertEquals(LocalDate.of(2027, 2, 28), reminder(LocalDate.of(2027, 1, 31), months = 1).next(LocalDate.of(2027, 1, 31), null)?.date)
        assertNull(reminder(today, 90000).next(today, 84400))
    }

    // Treść powiadomienia

    @Test
    fun `nagłówek mówi, ile zostało`() {
        fun headline(date: LocalDate? = null, km: Int? = null) = reminder(date, km).copy(name = "Olej").at().headline()
        assertEquals("Olej za 6 dni", headline(today.plusDays(6)))
        assertEquals("Olej jutro", headline(today.plusDays(1)))
        assertEquals("Olej dziś", headline(today))
        assertEquals("Olej: 1 dzień po terminie", headline(today.minusDays(1)))
        assertEquals("Olej: 3 dni po terminie", headline(today.minusDays(3)))
        assertEquals("Olej za 250 km", headline(today.plusDays(90), 84640))
        assertEquals("Olej za 5 dni", headline(today.plusDays(5), 84680))
        assertEquals("Olej: 1 200 km po terminie", headline(today.plusDays(90), 83190))
        assertEquals("Olej teraz", headline(km = 84390))
    }

    @Test
    fun `przebieg podany przy dodawaniu auta liczy się do pierwszego nowszego wpisu`() {
        val added = car.copy(now = Reading(151000, day("12-10")))
        assertEquals(Mileage(151000, null), estimateMileage(added, emptyList(), today))
        assertEquals("wpis sprzed dodania auta", 151000, lastKm(added, listOf(refuel(1, "11-01", 149000))))
        assertEquals("ten sam dzień", 151050, lastKm(added, listOf(refuel(1, "12-10", 151050))))
        assertEquals("nowszy", 151400, lastKm(added, listOf(refuel(1, "12-20", 151400))))
        assertEquals("bez niczego", 150000, lastKm(car, emptyList()))
        assertEquals("tempo także z tego odczytu", 20000, estimateMileage(added, listOf(refuel(1, "12-30", 151400)), day("12-30"))?.perDay)
    }

    private val evening = LocalTime.of(18, 30)
    private fun Reminder.stageAt(day: Long, hour: Int, minute: Int = 0) = stageNow(null, today.plusDays(day).atTime(hour, minute))

    @Test
    fun `przypomina od wybranej godziny, a bez niej od dziewiątej`() {
        val late = reminder(today).copy(time = evening)
        assertEquals(listOf(ReminderStage.EARLY, ReminderStage.EARLY, ReminderStage.DUE), listOf(late.stageAt(0, 9), late.stageAt(0, 18, 29), late.stageAt(0, 18, 30)))
        assertEquals("tydzień wcześniej o tej samej godzinie", listOf(ReminderStage.NONE, ReminderStage.EARLY), listOf(late.stageAt(-7, 18, 29), late.stageAt(-7, 18, 30)))
        val usual = reminder(today)
        assertEquals(listOf(ReminderStage.NONE, ReminderStage.DUE), listOf(usual.stageAt(0, 8, 59), usual.stageAt(0, 9)))
        assertEquals("wcześnie rano też można", ReminderStage.DUE, reminder(today).copy(time = LocalTime.of(5, 45)).stageAt(0, 5, 45))
        val km = reminder(km = 84390).copy(time = evening)
        fun kmStage(hour: Int) = km.stageNow(Mileage(84390, null), today.atTime(hour, 30))
        assertEquals(listOf(ReminderStage.NONE, ReminderStage.DUE), listOf(kmStage(10), kmStage(18)))
    }

    @Test
    fun `spóźnione przypomnienie nie budzi w nocy, tylko czeka do rana`() {
        val late = reminder(today).copy(time = LocalTime.of(22, 0), notified = ReminderStage.EARLY)
        assertEquals(listOf(ReminderStage.NONE, ReminderStage.DUE), listOf(late.stageAt(1, 3), late.stageAt(1, 9)))
        assertEquals("telefon włączony w nocy", today.plusDays(1).atTime(9, 0), late.nextCheck(today.plusDays(1).atTime(3, 0)))
    }

    @Test
    fun `najbliższe sprawdzenie jest dokładnie wtedy, gdy trzeba przypomnieć`() {
        val far = reminder(today.plusDays(30)).copy(time = evening)
        val now = today.atTime(12, 0)
        assertEquals(today.plusDays(23).atTime(evening), far.nextCheck(now))
        assertEquals("o tygodniu już powiadomiono", today.plusDays(30).atTime(evening), far.copy(notified = ReminderStage.EARLY).nextCheck(now))
        assertEquals("o wszystkim powiadomiono", null, far.copy(notified = ReminderStage.DUE).nextCheck(now))
        assertEquals("przebieg codziennie", today.atTime(evening), reminder(km = 90000).copy(time = evening).nextCheck(now))
        assertEquals("ta godzina już dziś była", today.plusDays(1).atTime(9, 0), reminder(km = 90000).nextCheck(now))
    }

    @Test
    fun `budząc się tylko o umówionych porach, przypomni dwa razy i ani minuty później`() {
        for (hour in 0..23) for (minute in listOf(0, 1, 59)) for (ahead in listOf(0L, 1L, 6L, 7L, 8L, 40L)) {
            val at = LocalTime.of(hour, minute)
            var reminder = reminder(today.plusDays(ahead)).copy(time = at)
            var now = today.atTime(0, 0)
            val told = mutableListOf<LocalDateTime>()
            var checks = 0
            while (true) {
                val stage = reminder.stageNow(null, now)
                if (stage > reminder.notified) { told += now; reminder = reminder.copy(notified = stage) }
                now = reminder.nextCheck(now) ?: break
                assertTrue("$at za $ahead dni kręci się w kółko", ++checks < 10)
            }
            assertEquals("$at za $ahead dni", today.plusDays(ahead).atTime(at), told.last())
            if (ahead >= 7) assertEquals("$at za $ahead dni", today.plusDays(ahead - 7).atTime(at), told.first())
        }
    }

    @Test
    fun `wybraną godzinę widać przy dacie i przechodzi ona na następny termin`() {
        val inspection = reminder(LocalDate.of(2027, 1, 4), months = 12).copy(time = evening)
        assertEquals("4.01.2027, 18:30", inspection.whenText())
        assertEquals("4.01.2027", inspection.copy(time = null).whenText())
        assertEquals(LocalDate.of(2028, 1, 4) to evening, inspection.next(LocalDate.of(2027, 1, 4), null)!!.run { date to time })
    }
}
