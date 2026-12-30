package pl.autobudzet.app.daily

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.autobudzet.app.data.EntryRepository
import pl.autobudzet.app.data.SettingsStore
import pl.autobudzet.core.Car
import pl.autobudzet.core.Entry
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.USUAL_TIME
import pl.autobudzet.core.currentMileage
import pl.autobudzet.core.headline
import pl.autobudzet.core.nextCheck
import pl.autobudzet.core.plural
import pl.autobudzet.core.stageNow
import pl.autobudzet.core.status
import pl.autobudzet.core.whenText

/** [tag] i [id] sprawiają, że nowsze powiadomienie o tym samym zastępuje starsze. */
data class Notice(val tag: String, val id: Int, val title: String, val text: String, val open: String)

/** Ile naprawdę minie do najbliższej dziewiątej; w dniu zmiany czasu to godzina mniej albo więcej. */
fun untilNextNine(now: ZonedDateTime): Duration {
    val today = now.with(USUAL_TIME)
    return Duration.between(now, if (now < today) today else today.plusDays(1))
}

/**
 * Raz dziennie dodaje raty, a o wybranej godzinie przypomina o terminach wszystkich aut. [notify] zwraca false, gdy powiadomienia są wyłączone,
 * a [wake] umawia najbliższe sprawdzenie; z pustą wartością nie ma na co czekać.
 */
class DailyCheck(
    private val repository: EntryRepository,
    private val settings: SettingsStore,
    private val notify: (Notice) -> Boolean,
    private val wake: (LocalDateTime?) -> Unit = {},
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    // Praca w tle i otwarcie aplikacji mogą trafić na tę samą chwilę
    private val mutex = Mutex()

    /** Raty raz dziennie, od 9:00, a terminy za każdym razem: każdy sam wie, od której godziny wolno mu się odezwać. */
    suspend fun runIfDue() = mutex.withLock {
        val now = now()
        if (now.toLocalTime() >= USUAL_TIME && settings.lastDailyCheck != now.toLocalDate()) installments(now.toLocalDate())
        reminders(now)
    }

    /** Sprawdza wszystko od razu, bez patrzenia na godzinę. */
    suspend fun run() = mutex.withLock {
        val now = now()
        installments(now.toLocalDate())
        reminders(now, now.toLocalDate().atTime(LocalTime.MAX))
    }

    /** Przy jednym aucie nazwa niczego nie wyjaśnia. */
    private suspend fun eachCar(check: suspend (Car, String) -> Unit) = repository.cars.first().let { cars -> cars.forEach { check(it, if (cars.size > 1) "${it.name}: " else "") } }

    private suspend fun installments(today: LocalDate) {
        eachCar { car, prefix ->
            // Raty dawnego auta mogą trwać dalej, ale o przebieg i terminy nie ma już co pytać
            val former = car.former
            if (former == null || former.repaying) tellInstallments(repository.addDueInstallments(car.id, today), prefix, if (former != null) "Auto jest już dawne, a raty dochodzą dalej." else "Inna kwota albo nowy przebieg? Dotknij, żeby poprawić.")
        }
        settings.lastDailyCheck = today
    }

    /** [until]: o czym wolno przypomnieć, jak gdyby była już ta godzina. */
    private suspend fun reminders(now: LocalDateTime, until: LocalDateTime = now) {
        val next = mutableListOf<LocalDateTime>()
        eachCar { car, prefix ->
            if (car.former != null) return@eachCar
            val mileage = currentMileage(car, repository.entriesOf(car.id), now.toLocalDate())
            repository.remindersOf(car.id).forEach { reminder ->
                val stage = reminder.stageNow(mileage, until)
                val told = stage > reminder.notified && notify(
                    Notice(Notifications.REMINDER_TAG, reminder.id.toInt(), reminder.status(mileage, now.toLocalDate()).headline(), prefix + reminder.whenText(), Notifications.REMINDERS + car.id),
                )
                if (told) repository.markNotified(reminder.id, stage)
                (if (told) reminder.copy(notified = stage) else reminder).nextCheck(now)?.let(next::add)
            }
        }
        wake(next.minOrNull())
    }

    /** Po kilku ratach naraz jest jedno powiadomienie, przy ostatniej. */
    private fun tellInstallments(added: List<Entry>, prefix: String, text: String) {
        val last = added.lastOrNull() ?: return
        val total = "${Numbers.money(added.sumOf { it.amountGr })} zł"
        val title = if (added.size == 1) "Dodano ratę $total" else "Dodano ${plural(added.size, "ratę", "raty", "rat")}, razem $total"
        val _ = notify(Notice(Notifications.INSTALLMENT_TAG, last.id.toInt(), title, prefix + text, Notifications.ENTRY + last.id))
    }
}
