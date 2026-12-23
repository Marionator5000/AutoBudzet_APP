package pl.autobudzet.app.daily

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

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

    @Test fun `wyłączone powiadomienia nie przepadają`() {
        add(LocalDate.of(2026, 12, 25))
        allowed = false
        check()
        assertEquals(ReminderStage.NONE, stage())
        allowed = true
        assertEquals(listOf("Przegląd jutro|25.12.2026"), check(now.plusDays(1)))
    }

    @Test fun `następne sprawdzenie jest o najbliższej dziewiątej`() {
        val day = LocalDate.of(2026, 12, 23)
        assertEquals(Duration.ofMinutes(1), untilNextNine(day.atTime(8, 59)))
        assertEquals(Duration.ofHours(24), untilNextNine(day.atTime(9, 0)))
        assertEquals(Duration.ofHours(10), untilNextNine(day.atTime(23, 0)))
    }
}
