package pl.autobudzet.core

import java.time.LocalDate

/** Odcinek od pełnego baku do pełnego. [volumeMl] to wszystko, co wlano po pierwszym z nich. */
data class Segment(val endEntryId: Long, val endDate: LocalDate, val km: Int, val volumeMl: Long, /** Tankowanie, od którego odcinek się zaczyna. */ val startEntryId: Long = 0) {
    val mlPer100Km: Long get() = per100Km(volumeMl, km.toLong())
}

object Consumption {
    /** Ważne odcinki w kolejności zdarzeń. Pominięte tankowanie i nowy licznik unieważniają odcinek, w którym wystąpiły. */
    fun segments(entries: List<Entry>, fuel: FuelType): List<Segment> {
        val result = mutableListOf<Segment>()
        var start: Refuel? = null
        var volume = 0L
        var broken = false
        var lastKm: Int? = null
        for (entry in entries.sortedWith(entryOrder)) {
            entry.odometerKm?.let { km ->
                if (lastKm.let { it != null && km < it }) broken = true
                lastKm = km
            }
            if (entry !is Refuel || entry.fuel != fuel) continue
            volume += entry.volumeMl
            if (entry.missedPrevious) broken = true
            if (!entry.full) continue
            val km = start?.let { entry.odometerKm - it.odometerKm } ?: 0
            if (!broken && km > 0) result += Segment(entry.id, entry.date, km, volume, start!!.id)
            start = entry
            volume = 0
            broken = false
        }
        return result
    }

    /** Suma litrów przez sumę kilometrów, w ml na 100 km. */
    fun average(segments: List<Segment>): Long? =
        if (segments.isEmpty()) null else per100Km(segments.sumOf { it.volumeMl }, segments.sumOf { it.km.toLong() })
}

private fun per100Km(volumeMl: Long, km: Long): Long = (volumeMl * 100 + km / 2) / km
