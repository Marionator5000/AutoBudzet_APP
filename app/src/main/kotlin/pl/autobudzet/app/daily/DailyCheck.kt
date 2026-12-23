package pl.autobudzet.app.daily

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.estimateMileage
import pl.autobudzet.core.headline
import pl.autobudzet.core.status
import pl.autobudzet.core.whenText
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** [tag] i [id] sprawiają, że nowsze powiadomienie o tym samym zastępuje starsze. */
data class Notice(val tag: String, val id: Int, val title: String, val text: String, val open: String)

private val NINE: LocalTime = LocalTime.of(9, 0)

fun untilNextNine(now: LocalDateTime): Duration {
    val today = now.toLocalDate().atTime(NINE)
    return Duration.between(now, if (now < today) today else today.plusDays(1))
}

/** Sprawdza raz dziennie, o czym przypomnieć. [notify] zwraca false, gdy powiadomienia są wyłączone. */
class DailyCheck(
    private val repository: EntryRepository,
    private val settings: SettingsStore,
    private val notify: (Notice) -> Boolean,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    // Praca w tle i otwarcie aplikacji mogą trafić na tę samą chwilę
    private val mutex = Mutex()

    /** Przed 9:00 nic nie robi, także gdy telefon spóźnił się o pół doby: nie powiadamia w nocy. */
    suspend fun runIfDue() = mutex.withLock {
        val now = now()
        if (now.toLocalTime() >= NINE && settings.lastDailyCheck != now.toLocalDate()) check(now)
    }

    suspend fun run() = mutex.withLock { check(now()) }

    private suspend fun check(now: LocalDateTime) {
        val today = now.toLocalDate()
        val mileage = estimateMileage(repository.entries.first(), today)
        repository.reminders.first().map { it.status(mileage, today) }.filter { it.stage > it.reminder.notified }.forEach { status ->
            val reminder = status.reminder
            val shown = notify(Notice(Notifications.REMINDER_TAG, reminder.id.toInt(), status.headline(), reminder.whenText(), Notifications.REMINDERS))
            if (shown) repository.markNotified(reminder.id, status.stage)
        }
        settings.lastDailyCheck = today
    }
}
