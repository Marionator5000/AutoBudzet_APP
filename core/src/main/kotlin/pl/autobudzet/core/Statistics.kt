package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Okres razem z dniem pierwszym i ostatnim. */
data class Period(val from: LocalDate, val to: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = date in from..to

    companion object {
        fun month(month: YearMonth) = Period(month.atDay(1), month.atEndOfMonth())
        fun year(year: Int) = Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

data class ChartPoint(val date: LocalDate, val value: Long)

data class MonthCost(val month: YearMonth, val amountGr: Long)

data class GroupCost(val name: String, val amountGr: Long)

/** [km], [mlPer100Km] i [grPerKm] są puste, gdy danych jest za mało, żeby je policzyć. */
data class Stats(
    val totalGr: Long,
    val km: Int?,
    val mlPer100Km: Long?,
    val grPerKm: Long?,
    val months: List<MonthCost>,
    val consumption: List<ChartPoint>,
    val prices: List<ChartPoint>,
    val groups: List<GroupCost>,
)

object Statistics {
    fun build(entries: List<Entry>, categories: List<Category>, period: Period, today: LocalDate): Stats {
        val inPeriod = entries.filter { it.date in period }
        val total = inPeriod.sumOf { it.amountGr }
        val km = driven(entries, period)
        val segments = FuelType.entries.flatMap { Consumption.segments(entries, it) }.filter { it.endDate in period }
        return Stats(
            totalGr = total,
            km = km,
            mlPer100Km = Consumption.average(segments),
            grPerKm = km?.let { (total + it / 2) / it },
            months = months(inPeriod, period, today),
            consumption = segments.map { ChartPoint(it.endDate, it.mlPer100Km) },
            prices = inPeriod.filterIsInstance<Refuel>().sortedWith(entryOrder).map { ChartPoint(it.date, it.priceMilli) },
            groups = groups(inPeriod, categories),
        )
    }

    /** Suma przyrostów licznika. Spadek oznacza nowy licznik, więc jego odczyt tylko zaczyna liczenie od nowa. */
    private fun driven(entries: List<Entry>, period: Period): Int? {
        val readings = entries.sortedWith(entryOrder).filter { it.odometerKm != null && it.date <= period.to }
        val before = readings.lastOrNull { it.date < period.from }
        val counted = listOfNotNull(before) + readings.filter { it.date >= period.from }
        return counted.map { it.odometerKm!! }.zipWithNext { a, b -> (b - a).coerceAtLeast(0) }.sum().takeIf { it > 0 }
    }

    private fun months(entries: List<Entry>, period: Period, today: LocalDate): List<MonthCost> {
        val byMonth = entries.groupBy { YearMonth.from(it.date) }
        val last = minOf(YearMonth.from(period.to), maxOf(YearMonth.from(today), byMonth.keys.maxOrNull() ?: YearMonth.from(today)))
        return generateSequence(YearMonth.from(period.from)) { it.plusMonths(1) }.takeWhile { it <= last }
            .map { month -> MonthCost(month, byMonth[month].orEmpty().sumOf { it.amountGr }) }.toList()
    }

    private fun groups(entries: List<Entry>, categories: List<Category>): List<GroupCost> {
        val names = categories.associate { it.id to it.name }
        return entries.groupBy { entry ->
            when (entry) {
                is Refuel -> "Paliwo"
                is Service -> "Serwis"
                is Expense -> names[entry.categoryId] ?: "Wydatek"
            }
        }.map { (name, inGroup) -> GroupCost(name, inGroup.sumOf { it.amountGr }) }.filter { it.amountGr > 0 }.sortedByDescending { it.amountGr }
    }
}

/**
 * Które punkty wykresu dostają opis: do siedmiu wszystkie, powyżej tylko ostatni, najwyższy i najniższy.
 * Opis, który wszedłby na inny, odpada.
 */
fun chartLabels(values: List<Long>): Set<Int> {
    if (values.size <= 7) return values.indices.toSet()
    val picked = mutableListOf(values.lastIndex)
    for (candidate in listOf(values.indexOf(values.max()), values.indexOf(values.min()))) {
        if (picked.all { abs(it - candidate) * 7 > values.lastIndex }) picked += candidate
    }
    return picked.toSet()
}
