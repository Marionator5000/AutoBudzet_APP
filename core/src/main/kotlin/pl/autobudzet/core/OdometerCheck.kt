package pl.autobudzet.core

import java.time.LocalDate

sealed interface OdometerWarning {
    data class BelowPrevious(val km: Int) : OdometerWarning
    data class AboveNext(val km: Int) : OdometerWarning
}

object OdometerCheck {
    /** Porównuje przebieg z najbliższym wcześniejszym i późniejszym dniem. Ostrzega, ale niczego nie zabrania. */
    fun check(km: Int, date: LocalDate, editedId: Long?, entries: List<Entry>): OdometerWarning? {
        val readings = entries.filter { it.odometerKm != null && it.id != editedId }.sortedWith(entryOrder)
        val previous = readings.lastOrNull { it.date < date }?.odometerKm
        val next = readings.firstOrNull { it.date > date }?.odometerKm
        return when {
            previous != null && km < previous -> OdometerWarning.BelowPrevious(previous)
            next != null && km > next -> OdometerWarning.AboveNext(next)
            else -> null
        }
    }

    /** Ostatni odczyt licznika przed wpisem z tej daty i o tym przebiegu. */
    fun previous(km: Int, date: LocalDate, editedId: Long?, entries: List<Entry>): Int? =
        entries.filter { it.id != editedId }.sortedWith(entryOrder)
            .lastOrNull { entry -> entry.odometerKm.let { it != null && (entry.date < date || entry.date == date && it <= km) } }
            ?.odometerKm
}
