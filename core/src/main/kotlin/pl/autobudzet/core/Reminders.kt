package pl.autobudzet.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Jak blisko jest termin; w [Reminder.notified] znaczy, o czym telefon już powiadomił. */
enum class ReminderStage { NONE, EARLY, DUE }

/** Ma datę, przebieg albo jedno i drugie; liczy się to, co nastąpi pierwsze. */
data class Reminder(
    val id: Long,
    val carId: Long,
    val name: String,
    val date: LocalDate?,
    val odometerKm: Int?,
    val repeatMonths: Int?,
    val repeatKm: Int?,
    val notified: ReminderStage = ReminderStage.NONE,
    /** O której przypomnieć; puste, dopóki nikt nie wybrał, i wtedy to [USUAL_TIME]. */
    val time: LocalTime? = null,
) {
    val at: LocalTime get() = time ?: USUAL_TIME
}

/** Zwykła pora przypomnień i dodawania rat. */
val USUAL_TIME: LocalTime = LocalTime.of(9, 0)

/** Przewidywany przebieg i tempo w metrach na dzień; tempa nie ma, gdy danych jest za mało albo auto stało. */
data class Mileage(val km: Int, val perDay: Int?)

/** [daysLeft] jest puste, gdy nie wiadomo, kiedy auto dojedzie do przebiegu. [estimated] oznacza dni policzone z tempa jazdy. */
data class ReminderStatus(
    val reminder: Reminder,
    val daysLeft: Int?,
    val kmLeft: Int?,
    val estimated: Boolean,
    val stage: ReminderStage,
    val overdue: Boolean,
)

private const val PACE_DAYS = 90L
private const val SHORTEST_PACE_DAYS = 14
private const val EARLY_DAYS = 7
private const val EARLY_KM = 300
private const val SAME_ANNIVERSARY_DAYS = 30L

/** Odczyty licznika od najstarszego: z wpisów i ten podany przy dodawaniu auta. Tego samego dnia nowszy jest wpis. */
internal fun readings(car: Car, entries: List<Entry>): List<Reading> =
    (listOfNotNull(car.now) + entries.filter { it.odometerKm != null }.sortedWith(entryOrder).map { Reading(it.odometerKm!!, it.date) }).sortedBy { it.date }

/** Ostatni znany przebieg. */
fun lastKm(car: Car, entries: List<Entry>): Int = readings(car, entries).lastOrNull()?.km ?: car.startOdometerKm

/** Najlepsza znana odpowiedź na pytanie, ile auto ma teraz; bez żadnego odczytu to przebieg początkowy. */
fun currentMileage(car: Car, entries: List<Entry>, today: LocalDate): Mileage = estimateMileage(car, entries, today) ?: Mileage(car.startOdometerKm, null)

/** Ostatni odczyt powiększony o tempo z 90 dni przed nim. Null, gdy nie ma żadnego odczytu. */
fun estimateMileage(car: Car, entries: List<Entry>, today: LocalDate): Mileage? {
    val readings = readings(car, entries)
    val last = readings.lastOrNull() ?: return null
    val recent = readings.filter { it.date >= last.date.minusDays(PACE_DAYS) }
    val days = days(recent.first().date, last.date)
    // Spadek to nowy licznik, więc nie zmniejsza przejechanych kilometrów
    val driven = recent.zipWithNext { a, b -> (b.km - a.km).coerceAtLeast(0) }.sum()
    if (days < SHORTEST_PACE_DAYS || driven == 0) return Mileage(last.km, null)
    val perDay = (driven * 1000L / days).toInt()
    return Mileage(last.km + (perDay.toLong() * days(last.date, today).coerceAtLeast(0) / 1000).toInt(), perDay)
}

fun Reminder.status(mileage: Mileage?, today: LocalDate): ReminderStatus {
    val byDate = date?.let { days(today, it) }
    val kmLeft = if (odometerKm != null && mileage != null) odometerKm - mileage.km else null
    val byKm = when {
        kmLeft == null -> null
        kmLeft <= 0 -> 0
        mileage?.perDay == null -> null
        else -> ((kmLeft * 1000L + mileage.perDay - 1) / mileage.perDay).toInt()
    }
    return ReminderStatus(
        reminder = this,
        daysLeft = listOfNotNull(byDate, byKm).minOrNull(),
        kmLeft = kmLeft,
        estimated = byKm != null && (byDate == null || byKm < byDate),
        stage = when {
            byDate != null && byDays(byDate) == ReminderStage.DUE || kmLeft != null && kmLeft <= 0 -> ReminderStage.DUE
            byDate != null && byDays(byDate) == ReminderStage.EARLY || kmLeft != null && kmLeft <= EARLY_KM -> ReminderStage.EARLY
            else -> ReminderStage.NONE
        },
        overdue = byDate != null && byDate < 0 || kmLeft != null && kmLeft < 0,
    )
}

private fun byDays(left: Int) = if (left <= 0) ReminderStage.DUE else if (left <= EARLY_DAYS) ReminderStage.EARLY else ReminderStage.NONE

/** O czym pora już powiadomić: data liczy się od wybranej godziny, a spóźnione przypomnienie nie budzi w nocy, tylko czeka do rana. */
fun Reminder.stageNow(mileage: Mileage?, now: LocalDateTime): ReminderStage {
    val byDate = if (date == null || now.toLocalTime() < minOf(at, USUAL_TIME)) ReminderStage.NONE else byDays(days((now - sinceMidnight).toLocalDate(), date))
    val byKm = if (now.toLocalTime() < at) ReminderStage.NONE else copy(date = null).status(mileage, now.toLocalDate()).stage
    return maxOf(byDate, byKm)
}

/** Najbliższa chwila po [now], w której [stageNow] może się zmienić; null, gdy o wszystkim już powiadomiono. */
fun Reminder.nextCheck(now: LocalDateTime): LocalDateTime? {
    if (notified == ReminderStage.DUE) return null
    fun next(time: LocalTime) = now.toLocalDate().atTime(time).let { if (it > now) it else it.plusDays(1) }
    val dates = date?.let { listOfNotNull(it.minusDays(EARLY_DAYS.toLong()).takeIf { notified == ReminderStage.NONE }, it).map { day -> day.atTime(at) } }.orEmpty()
    return listOfNotNull(
        dates.filter { it > now }.minOrNull(),
        // Pora minęła, a powiadomienia nie było: telefon był wyłączony albo była noc
        next(minOf(at, USUAL_TIME)).takeIf { dates.any { it <= now } },
        // Przebieg rośnie każdego dnia, więc trzeba go sprawdzać codziennie
        next(at).takeIf { odometerKm != null },
    ).minOrNull()
}

private val Reminder.sinceMidnight: Duration get() = Duration.between(LocalTime.MIDNIGHT, at)

/** „Olej i filtr za 6 dni”, „Przegląd dziś”, „OC/AC: 3 dni po terminie”. */
fun ReminderStatus.headline(): String {
    val name = reminder.name
    val byKm = kmLeft != null && (daysLeft == null || estimated)
    return when {
        daysLeft != null && daysLeft < 0 -> "$name: ${plural(-daysLeft, "dzień", "dni", "dni")} po terminie"
        kmLeft != null && kmLeft < 0 -> "$name: ${Numbers.km(-kmLeft)} km po terminie"
        kmLeft == 0 -> "$name teraz"
        daysLeft == 0 -> "$name dziś"
        byKm -> "$name za ${Numbers.km(kmLeft)} km"
        daysLeft == 1 -> "$name jutro"
        daysLeft != null -> "$name za ${plural(daysLeft, "dzień", "dni", "dni")}"
        else -> name
    }
}

/** „3.12.2027 lub 98 790 km”, a z wybraną godziną „3.12.2027, 18:30”. */
fun Reminder.whenText(): String = listOfNotNull(date?.let { listOfNotNull(Dates.full(it), time?.let(Dates::time)).joinToString(", ") }, odometerKm?.let { "${Numbers.km(it)} km" }).joinToString(" lub ")

fun sortReminders(list: List<ReminderStatus>): List<ReminderStatus> =
    list.sortedWith(compareBy<ReminderStatus> { !it.overdue }.thenBy { it.daysLeft ?: Int.MAX_VALUE }.thenBy { it.kmLeft ?: Int.MAX_VALUE }.thenBy { it.reminder.name })

/**
 * Termin po zrobieniu; null, gdy się nie powtarza. Sama data, na przykład polisa, zachowuje swój dzień w roku.
 * Gdy liczy się też przebieg albo termin był daleko, następny liczy się od dnia zrobienia.
 */
fun Reminder.next(doneOn: LocalDate, odometerKm: Int?): Reminder? {
    if (repeatMonths == null && repeatKm == null) return null
    val anniversary = date?.takeIf { repeatKm == null && this.odometerKm == null && doneOn in it.minusDays(SAME_ANNIVERSARY_DAYS)..it.plusDays(SAME_ANNIVERSARY_DAYS) }
    return copy(
        date = repeatMonths?.let { (anniversary ?: doneOn).plusMonths(it.toLong()) },
        odometerKm = repeatKm?.let { (odometerKm ?: this.odometerKm)?.plus(it) },
        notified = ReminderStage.NONE,
    )
}

private fun days(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt()
