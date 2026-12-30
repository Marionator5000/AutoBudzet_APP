package pl.autobudzet.app.daily

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.currentMileage
import pl.autobudzet.core.headline
import pl.autobudzet.core.plural
import pl.autobudzet.core.status
import pl.autobudzet.core.whenText

/** [tag] i [id] sprawiają, że nowsze powiadomienie o tym samym zastępuje starsze. */
data class Notice(val tag: String, val id: Int, val title: String, val text: String, val open: String)

private val NINE: LocalTime = LocalTime.of(9, 0)

/** Ile naprawdę minie do najbliższej dziewiątej; w dniu zmiany czasu to godzina mniej albo więcej. */
fun untilNextNine(now: ZonedDateTime): Duration {
    val today = now.with(NINE)
    return Duration.between(now, if (now < today) today else today.plusDays(1))
}

/** Raz dziennie dodaje raty i sprawdza terminy wszystkich aut. [notify] zwraca false, gdy powiadomienia są wyłączone. */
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
        val cars = repository.cars.first()
        cars.forEach { car ->
            // Przy jednym aucie nazwa niczego nie wyjaśnia
            val prefix = if (cars.size > 1) "${car.name}: " else ""
            // Raty dawnego auta mogą trwać dalej, ale o przebieg i terminy nie ma już co pytać
            val former = car.former
            if (former == null || former.repaying) tellInstallments(repository.addDueInstallments(car.id, today), prefix, if (former != null) "Auto jest już dawne, a raty dochodzą dalej." else "Inna kwota albo nowy przebieg? Dotknij, żeby poprawić.")
            if (former != null) return@forEach
            val mileage = currentMileage(car, repository.entriesOf(car.id), today)
            repository.remindersOf(car.id).map { it.status(mileage, today) }.filter { it.stage > it.reminder.notified }.forEach { status ->
                val reminder = status.reminder
                val shown = notify(
                    Notice(Notifications.REMINDER_TAG, reminder.id.toInt(), status.headline(), prefix + reminder.whenText(), Notifications.REMINDERS + car.id),
                )
                if (shown) repository.markNotified(reminder.id, status.stage)
            }
        }
        settings.lastDailyCheck = today
    }

    /** Po kilku ratach naraz jest jedno powiadomienie, przy ostatniej. */
    private fun tellInstallments(added: List<Entry>, prefix: String, text: String) {
        val last = added.lastOrNull() ?: return
        val total = "${Numbers.money(added.sumOf { it.amountGr })} zł"
        val title = if (added.size == 1) "Dodano ratę $total" else "Dodano ${plural(added.size, "ratę", "raty", "rat")}, razem $total"
        val _ = notify(Notice(Notifications.INSTALLMENT_TAG, last.id.toInt(), title, prefix + text, Notifications.ENTRY + last.id))
    }
}
