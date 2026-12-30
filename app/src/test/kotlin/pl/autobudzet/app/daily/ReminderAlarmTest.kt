package pl.autobudzet.app.daily

import android.app.AlarmManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import pl.autobudzet.app.ui.OfflineApp
import pl.autobudzet.core.Car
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
        ReminderReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val deadline = System.currentTimeMillis() + 5_000
        while (alarms.peekNextScheduledAlarm() == null && System.currentTimeMillis() < deadline) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        val reminders = runBlocking { app.repository.allReminders.first() }
        assertEquals(listOf(ReminderStage.DUE, ReminderStage.NONE), reminders.map { it.notified })
        assertEquals("tydzień przed dalekim", id to millis(today.plusDays(33).atTime(18, 30)), reminders.last().id to alarms.peekNextScheduledAlarm()!!.triggerAtMs)
    }
}
