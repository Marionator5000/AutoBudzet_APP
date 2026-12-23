package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

sealed interface OdometerWarning {
    data class BelowPrevious(val km: Int) : OdometerWarning
    data class AboveNext(val km: Int) : OdometerWarning

    /** Pierwszy odczyt niższy niż przebieg podany w danych auta. */
    data class BelowStart(val km: Int) : OdometerWarning

    /** Za duży skok od poprzedniego odczytu. */
    data class TooFar(val drivenKm: Int, val days: Int) : OdometerWarning

    /** Poprawny wpis wstecz; to informacja, a nie błąd. */
    data class Old(val kmAgo: Int) : OdometerWarning
}

object OdometerCheck {
    private const val ALWAYS_FINE_KM = 1000L
    private const val USUAL_KM_PER_DAY = 50L

    /** Porównuje przebieg z najbliższym wcześniejszym i późniejszym dniem. Ostrzega, ale niczego nie zabrania. */
    fun check(km: Int, date: LocalDate, editedId: Long?, entries: List<Entry>, startKm: Int? = null): OdometerWarning? {
        val readings = readings(entries, editedId)
        val previous = readings.lastOrNull { it.date < date }
        val next = readings.firstOrNull { it.date > date }
        val newest = readings.lastOrNull()
        val base = readings.lastOrNull { it.date < date || it.date == date && it.km <= km }
        return when {
            previous != null && km < previous.km -> OdometerWarning.BelowPrevious(previous.km)
            next != null && km > next.km -> OdometerWarning.AboveNext(next.km)
            newest == null -> if (startKm != null && km < startKm) OdometerWarning.BelowStart(startKm) else null
            base != null && isTooFar(km, date, base, readings) -> OdometerWarning.TooFar(km - base.km, days(base.date, date))
            km < newest.km -> OdometerWarning.Old(newest.km - km)
            else -> null
        }
    }

    /** Ostatni odczyt licznika przed wpisem z tej daty i o tym przebiegu. */
    fun previous(km: Int, date: LocalDate, editedId: Long?, entries: List<Entry>): Int? =
        readings(entries, editedId).lastOrNull { it.date < date || it.date == date && it.km <= km }?.km

    private class Reading(val date: LocalDate, val km: Int)

    private fun readings(entries: List<Entry>, editedId: Long?): List<Reading> =
        entries.filter { it.id != editedId }.sortedWith(entryOrder).mapNotNull { entry -> entry.odometerKm?.let { Reading(entry.date, it) } }

    /** Ponad 1000 km i ponad dwa razy zwykłe tempo z 90 dni; bez dwóch tygodni danych przyjmuje 50 km dziennie. */
    private fun isTooFar(km: Int, date: LocalDate, previous: Reading, readings: List<Reading>): Boolean {
        val driven = (km - previous.km).toLong()
        if (driven <= ALWAYS_FINE_KM) return false
        val recent = readings.filter { it.date <= previous.date && it.date >= previous.date.minusDays(90) }
        val span = ChronoUnit.DAYS.between(recent.first().date, previous.date)
        val usual = (previous.km - recent.first().km).toLong()
        val (paceKm, paceDays) = if (span >= 14 && usual > 0) usual to span else USUAL_KM_PER_DAY to 1L
        return driven * paceDays > 2 * paceKm * days(previous.date, date)
    }

    private fun days(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt().coerceAtLeast(1)
}
