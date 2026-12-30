package pl.autobudzet.app.daily

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.launch
import pl.autobudzet.app.AutoBudzetApp

/** Budzik telefonu na najbliższe przypomnienie. Praca w tle potrafi się spóźnić o godziny, a przypomnienie ma przyjść o wybranej porze. */
class ReminderAlarm(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Jest zawsze jeden, więc nowa godzina zastępuje poprzednią; pusta go wyłącza. */
    @SuppressLint("MissingPermission", "ScheduleExactAlarm") // canScheduleExactAlarms sprawdza zgodę tuż przed
    fun set(at: LocalDateTime?, now: Instant = Instant.now()) {
        val wake = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) return alarms.cancel(wake)
        // Gdy jesienią ta sama godzina jest dwa razy, a pierwsza już minęła, chodzi o drugą
        val millis = at.atZone(ZoneId.systemDefault()).let { if (it.toInstant() < now) it.withLaterOffsetAtOverlap() else it }.toInstant().toEpochMilli()
        // Bez zgody na dokładny budzik telefon sam wybiera chwilę, zwykle kilka minut później
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, wake)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, wake)
        }
    }
}

/** Budzi się o porze przypomnienia, a także po włączeniu telefonu, aktualizacji i zmianie zegara, bo wtedy budziki znikają albo wskazują inną chwilę. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Własny budzik nie ma nazwy, a telefon przysyła tylko te
        if (intent.action != null && intent.action !in ACTIONS) return
        val app = context.applicationContext as AutoBudzetApp
        val pending = goAsync()
        app.background.launch {
            try {
                app.checkReminders()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")
    }
}
