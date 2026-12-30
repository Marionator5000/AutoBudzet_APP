package pl.autobudzet.app.daily

import android.app.AlarmManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import pl.autobudzet.app.ui.OfflineApp
import pl.autobudzet.core.Car
import pl.autobudzet.core.Former
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.Reminder
import pl.autobudzet.core.ReminderStage

@RunWith(RobolectricTestRunner::class)
@Config(application = OfflineApp::class)
class ReminderAlarmTest {
    private val app = ApplicationProvider.getApplicationContext<OfflineApp>()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val evening = LocalDateTime.of(2027, 1, 4, 18, 30)
    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun `budzik jest jeden, dokładny i działa też, gdy telefon śpi`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        ReminderAlarm(app).set(evening.minusDays(7))
        ReminderAlarm(app).set(evening)
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(listOf<Any>(millis(evening), AlarmManager.RTC_WAKEUP, true), listOf(alarm.triggerAtMs, alarm.type, alarm.isAllowWhileIdle))
        assertEquals("dokładnie, bez okna", 0L, alarm.windowLengthMs)
        ReminderAlarm(app).set(null)
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test fun `bez zgody na dokładny budzik jest zwykły, a nie awaria`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        ReminderAlarm(app).set(evening)
        assertEquals(millis(evening), alarms.scheduledAlarms.single().triggerAtMs)
    }

    @Test fun `obudzona aplikacja przypomina i umawia następny raz`() {
        val today = LocalDate.now()
        val id = runBlocking {
            app.repository.saveCar(Car(1, "Moje auto", FuelType.BENZYNA, 80000))
            app.repository.save(Reminder(0, 1, "Próba", today, null, null, null, ReminderStage.EARLY, LocalTime.MIDNIGHT))
            app.repository.save(Reminder(0, 1, "Daleki", today.plusDays(40), null, null, null, time = LocalTime.of(18, 30)))
        }
        // Tak jak budzi telefon: przez rozesłany komunikat, żeby sprawdzić też jego zakończenie
        app.sendBroadcast(Intent(app, ReminderReceiver::class.java))
        waitFor { alarms.peekNextScheduledAlarm() != null }
        val reminders = runBlocking { app.repository.allReminders.first() }
        assertEquals(listOf(ReminderStage.DUE, ReminderStage.NONE), reminders.map { it.notified })
        assertEquals("tydzień przed dalekim", id to millis(today.plusDays(33).atTime(18, 30)), reminders.last().id to alarms.peekNextScheduledAlarm()!!.triggerAtMs)
    }

    @Test fun `zapis, usunięcie i powrót auta z dawnych od razu przestawiają budzik`() {
        val day = LocalDate.now().plusDays(40)
        val car = Car(1, "Moje auto", FuelType.BENZYNA, 80000)
        runBlocking { app.repository.saveCar(car) }
        app.watchReminders()
        fun next() = alarms.peekNextScheduledAlarm()?.triggerAtMs
        val id = runBlocking { app.repository.save(Reminder(0, 1, "Przegląd", day, null, null, null, time = LocalTime.of(18, 30))) }
        waitFor { next() == millis(day.minusDays(7).atTime(18, 30)) }
        runBlocking { app.repository.saveCar(car.copy(former = Former(LocalDate.now()))) }
        waitFor { next() == null }
        runBlocking { app.repository.saveCar(car) }
        waitFor { next() == millis(day.minusDays(7).atTime(18, 30)) }
        runBlocking { app.repository.deleteReminder(id) }
        waitFor { next() == null }
    }

    @Test fun `w powtórzonej godzinie zmiany czasu budzik nie wskazuje przeszłości`() {
        val before = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
        try {
            // Druga 2:30 tej nocy, już w czasie zimowym
            val now = Instant.parse("2027-10-31T01:30:00Z")
            ReminderAlarm(app).set(LocalDateTime.of(2027, 10, 31, 2, 45), now)
            assertEquals(Instant.parse("2027-10-31T01:45:00Z").toEpochMilli(), alarms.scheduledAlarms.single().triggerAtMs)
        } finally {
            TimeZone.setDefault(before)
        }
    }

    private fun waitFor(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!done()) {
            assertTrue("budzik się nie przestawił", System.currentTimeMillis() < deadline)
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
    }
}
