package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Rodzaj pracy przy aucie; [mainId] daje jej kolor. */
enum class WorkKind(val mainId: Long) { SERVICE(BuiltInCategories.SERVICE), INSPECTION(BuiltInCategories.INSURANCE), TYRES(BuiltInCategories.TYRES) }

/** Wycieraczki i żarówki są w „Eksploatacji”, a też mówią, co przy aucie robiono; myjnia nie. */
private val smallJobs = setOf(6003L, 6004L)

/** Null przy wszystkim, co nie jest pracą przy aucie: paliwie, parkingach, polisie. */
fun ExpenseItem.workKind(categories: List<Category>): WorkKind? = when {
    categoryId == BuiltInCategories.INSPECTION -> WorkKind.INSPECTION
    categoryId in smallJobs -> WorkKind.SERVICE
    else -> when (mainId(categoryId, categories)) {
        BuiltInCategories.SERVICE -> WorkKind.SERVICE
        BuiltInCategories.TYRES -> WorkKind.TYRES
        else -> null
    }
}

/** Praca przy aucie na wykresie licznika. [exact] jest fałszem, gdy wpis nie ma przebiegu i wyliczono go z sąsiednich odczytów. */
data class OdometerEvent(val entryId: Long, val date: LocalDate, val km: Int, val exact: Boolean, val title: String, val amountGr: Long, val kind: WorkKind)

/** Stan licznika od pierwszego odczytu do ostatniego. [perDay] i [perYear] są puste, gdy dni jest za mało. */
data class OdometerHistory(val readings: List<Reading>, val events: List<OdometerEvent>, val km: Int, val perDay: Int?, val perYear: Int?)

private const val ENOUGH_DAYS = 28

/** Null, dopóki licznik nie ma dwóch różnych odczytów. */
fun odometerHistory(car: Car, entries: List<Entry>, categories: List<Category>): OdometerHistory? {
    val readings = readings(car, entries)
    // Spadek to nowy licznik, więc nie zmniejsza przejechanych kilometrów
    val km = readings.zipWithNext { a, b -> (b.km - a.km).coerceAtLeast(0) }.sum()
    if (km == 0) return null
    val days = ChronoUnit.DAYS.between(readings.first().date, readings.last().date)
    val names = categories.associateBy { it.id }
    val events = entries.filterIsInstance<Expense>().sortedWith(entryOrder).mapNotNull { entry ->
        val work = entry.items.mapNotNull { item -> item.workKind(categories)?.let { it to item } }.ifEmpty { return@mapNotNull null }
        // Gdy na fakturze jest kilka rodzajów, kolor daje najdroższy
        val kind = work.groupBy({ it.first }, { it.second.amountGr }).maxBy { it.value.sum() }.key
        val at = entry.odometerKm ?: between(readings, entry.date) ?: return@mapNotNull null
        val counted = entry.copy(items = work.map { it.second })
        OdometerEvent(entry.id, entry.date, at, entry.odometerKm != null, History.title(counted, names), counted.amountGr, kind)
    }
    val perDay = if (days < ENOUGH_DAYS) null else km.toDouble() / days
    return OdometerHistory(readings, events, km, perDay?.roundToInt(), perDay?.let { (it * 365.25 / 10).roundToInt() * 10 })
}

/** Przebieg w dniu bez odczytu, gdy odczyty są przed nim i po nim. */
private fun between(readings: List<Reading>, date: LocalDate): Int? {
    val before = readings.lastOrNull { it.date <= date } ?: return null
    val after = readings.firstOrNull { it.date >= date } ?: return null
    val days = ChronoUnit.DAYS.between(before.date, after.date)
    if (days == 0L || after.km < before.km) return before.km
    return before.km + ((after.km - before.km) * ChronoUnit.DAYS.between(before.date, date) / days).toInt()
}
