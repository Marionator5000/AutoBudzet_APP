package pl.autobudzet.app.daily

import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage

class DailyCheckTest : FormTest() {
    private val settings = SettingsStore(ApplicationProvider.getApplicationContext())
    private var now = LocalDateTime.of(2026, 12, 23, 9, 0)
    private val shown = mutableListOf<String>()
    private var allowed = true
    private val check = DailyCheck(repo, settings, { notice -> if (allowed) shown += "${notice.title}|${notice.text}"; allowed }) { now }

    private fun check(at: LocalDateTime = now): List<String> {
        now = at
        shown.clear()
        runBlocking { check.runIfDue() }
        return shown.toList()
    }

    private fun add(date: LocalDate?, km: Int? = null) = runBlocking { repo.save(Reminder(0, 1, "Przegląd", date, km, 12, null)) }
    private fun stage() = runBlocking { repo.reminders.first().single().notified }

    @Test fun `powiadamia tydzień wcześniej i w dniu terminu, a nie codziennie`() {
        add(LocalDate.of(2026, 12, 31))
        assertEquals(emptyList<String>(), check())
        assertEquals(listOf("Przegląd za 7 dni|31.12.2026"), check(now.plusDays(1)))
        assertEquals(ReminderStage.EARLY, stage())
        for (day in 25..30) assertEquals(emptyList<String>(), check(LocalDateTime.of(2026, 12, day, 9, 5)))
        assertEquals(listOf("Przegląd dziś|31.12.2026"), check(LocalDateTime.of(2026, 12, 31, 9, 0)))
        assertEquals(emptyList<String>(), check(LocalDateTime.of(2027, 1, 1, 9, 0)))
    }

    @Test fun `pominięty dzień nadrabia przy najbliższej okazji, raz`() {
        add(LocalDate.of(2026, 12, 30))
        assertEquals("przed 9:00 cisza", emptyList<String>(), check(LocalDateTime.of(2026, 12, 27, 3, 0)))
        assertEquals(listOf("Przegląd za 3 dni|30.12.2026"), check(LocalDateTime.of(2026, 12, 27, 17, 40)))
        assertEquals(emptyList<String>(), check(LocalDateTime.of(2026, 12, 27, 17, 45)))
    }

    @Test fun `drugi raz tego samego dnia nie sprawdza`() {
        check()
        add(LocalDate.of(2026, 12, 24))
        assertEquals(emptyList<String>(), check(now.plusHours(3)))
        assertEquals(listOf("Przegląd dziś|24.12.2026"), check(now.plusDays(1)))
    }

    @Test fun `termin z przebiegiem korzysta z tempa jazdy`() {
        add(null, 84700)
        assertEquals(listOf("Przegląd za 291 km|84 700 km"), check())
    }

    @Test fun `przypomina o wszystkich autach, z nazwą, i mówi, które otworzyć`() {
        add(LocalDate.of(2026, 12, 24))
        val open = mutableListOf<String>()
        val second = runBlocking {
            val id = repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 150000, uid = "b"))
            repo.save(Reminder(0, id, "OC", LocalDate.of(2026, 12, 25), null, 12, null))
            repo.save(Loan(id, 50000, YearMonth.of(2026, 12), day = 23, count = 5), LocalDate.of(2026, 12, 22))
            repo.select(1)
            id
        }
        val check = DailyCheck(repo, settings, { shown += "${it.title}|${it.text}"; open += it.open; true }) { now }
        runBlocking { check.runIfDue() }
        val rate = runBlocking { repo.entriesOf(second).single().id }
        assertEquals(
            listOf("Przegląd jutro|Moje auto: 24.12.2026", "Dodano ratę 500,00 zł|Drugie: Inna kwota albo nowy przebieg? Dotknij, żeby poprawić.", "OC za 2 dni|Drugie: 25.12.2026"), shown,
        )
        assertEquals(listOf("terminy/1", "wpis/$rate", "terminy/$second"), open)
    }

    @Test fun `nowe auto bez wpisów też przypomina o terminie z przebiegiem`() {
        runBlocking {
            val id = repo.saveCar(Car(0, "Drugie", FuelType.DIESEL, 150000, uid = "b"))
            repo.save(Reminder(0, id, "Olej", null, 150200, null, null))
        }
        assertEquals(listOf("Olej za 200 km|Drugie: 150 200 km"), check())
    }

    @Test fun `o dawnym aucie nie przypomina, a jego raty dochodzą tylko wtedy, gdy są dalej spłacane`() {
        add(LocalDate.of(2026, 12, 24))
        runBlocking { repo.save(Loan(1, 50000, YearMonth.of(2026, 12), day = 23, count = 5), LocalDate.of(2026, 12, 22)) }
        val since = LocalDate.of(2026, 12, 20)
        runBlocking { repo.setFormer(1, Former(since, repaying = true)) }
        assertEquals(listOf("Dodano ratę 500,00 zł|Auto jest już dawne, a raty dochodzą dalej."), check())
        assertEquals("termin nie jest uznany za pokazany", ReminderStage.NONE, stage())
        runBlocking { repo.setFormer(1, Former(since)) }
        assertEquals(emptyList<String>(), check(LocalDateTime.of(2027, 1, 24, 9, 0)))
        runBlocking { repo.setFormer(1, null) }
        assertEquals("po cofnięciu dochodzi pominięta rata i wraca przypomnienie", 2, check(LocalDateTime.of(2027, 1, 25, 9, 0)).size)
    }

    @Test fun `termin pokazany przed rozstaniem przypomni się znowu po powrocie auta`() {
        add(LocalDate.of(2026, 12, 24))
        assertEquals(1, check().size)
        assertEquals(1, check(now.plusDays(1)).size)
        assertEquals(ReminderStage.DUE, stage())
        runBlocking { repo.setFormer(1, Former(LocalDate.of(2026, 12, 24))); repo.setFormer(1, null) }
        assertEquals(listOf("Przegląd: 1 dzień po terminie|24.12.2026"), check(now.plusDays(1)))
    }

    @Test fun `wyłączone powiadomienia nie przepadają`() {
        add(LocalDate.of(2026, 12, 25))
        allowed = false
        check()
        assertEquals(ReminderStage.NONE, stage())
        allowed = true
        assertEquals(listOf("Przegląd jutro|25.12.2026"), check(now.plusDays(1)))
    }

    @Test fun `w dniu raty dodaje ją i pyta o przebieg, a po przerwie pyta raz`() {
        runBlocking { repo.save(Loan(1, 124500, YearMonth.of(2026, 12), day = 24, count = 5), now.toLocalDate()) }
        assertEquals(emptyList<String>(), check())
        val ask = "Inna kwota albo nowy przebieg? Dotknij, żeby poprawić."
        assertEquals(listOf("Dodano ratę 1 245,00 zł|$ask"), check(now.plusDays(1)))
        assertEquals(emptyList<String>(), check(now.plusHours(2)))
        assertEquals(listOf("Dodano 3 raty, razem 3 735,00 zł|$ask"), check(LocalDateTime.of(2027, 3, 25, 9, 0)))
    }

    @Test fun `nadpłata wpisana w dniu raty nie zabiera samej raty`() {
        runBlocking {
            repo.save(Loan(1, 124500, YearMonth.of(2026, 12), day = 24, count = 5), now.toLocalDate())
            repo.save(expense(0, LocalDate.of(2026, 12, 24), 50000, BuiltInCategories.INSTALLMENT, "nadpłata"))
        }
        assertEquals(1, check(now.plusDays(1)).size)
        assertEquals(listOf(50000L, 124500L), entries().filter { it.date == LocalDate.of(2026, 12, 24) }.map { it.amountGr }.sorted())
    }

    @Test fun `rata dochodzi także przy wyłączonych powiadomieniach`() {
        runBlocking { repo.save(Loan(1, 124500, YearMonth.of(2026, 12), day = 24, count = 5), now.toLocalDate()) }
        allowed = false
        val before = entries().size
        check(now.plusDays(1))
        assertEquals(before + 1, entries().size)
    }

    @Test fun `następne sprawdzenie jest o najbliższej dziewiątej`() {
        fun until(day: LocalDate, hour: Int, minute: Int = 0) = untilNextNine(day.atTime(hour, minute).atZone(ZoneId.of("Europe/Warsaw")))
        val day = LocalDate.of(2026, 12, 23)
        assertEquals(Duration.ofMinutes(1), until(day, 8, 59))
        assertEquals(Duration.ofHours(24), until(day, 9))
        assertEquals(Duration.ofHours(10), until(day, 23))
        // Noc jest krótsza albo dłuższa o godzinę, a przypomnienie ma przyjść o dziewiątej na zegarze
        assertEquals("zmiana na czas letni", Duration.ofHours(23), until(LocalDate.of(2027, 3, 27), 9))
        assertEquals("zmiana na czas zimowy", Duration.ofHours(25), until(LocalDate.of(2027, 10, 30), 9))
    }
}
