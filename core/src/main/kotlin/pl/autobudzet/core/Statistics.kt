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

/** Koszt kategorii, a w [parts] jej podkategorii. */
data class GroupCost(val id: Long, val name: String, val amountGr: Long, val parts: List<GroupCost> = emptyList())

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
    /** Czy w historii jest cokolwiek z kategorii „Zakup i finansowanie”. */
    val hasPurchase: Boolean = false,
    /** Koszt kilometra razem z zakupem auta; [grPerKm] nigdy go nie obejmuje. */
    val grPerKmWithPurchase: Long? = null,
)

object Statistics {
    private class Cost(val date: LocalDate, val categoryId: Long, val mainId: Long, val amountGr: Long)

    /** [withPurchase] dolicza zakup auta do sumy, słupków i podziału; duża wpłata zasłoniłaby resztę, więc zwykle jest osobno. */
    fun build(entries: List<Entry>, categories: List<Category>, period: Period, today: LocalDate, withPurchase: Boolean = false): Stats {
        val all = costs(entries, categories)
        val inPeriod = all.filter { it.date in period }
        val driving = inPeriod.filter { it.mainId != BuiltInCategories.PURCHASE }
        val shown = if (withPurchase) inPeriod else driving
        val km = driven(entries, period)
        val segments = FuelType.entries.flatMap { Consumption.segments(entries, it) }.filter { it.endDate in period }
        val hasPurchase = all.any { it.mainId == BuiltInCategories.PURCHASE }
        return Stats(
            totalGr = shown.sumOf { it.amountGr },
            km = km,
            mlPer100Km = Consumption.average(segments),
            grPerKm = km?.let { perKm(driving, it) },
            months = months(shown, period, today),
            consumption = segments.map { ChartPoint(it.endDate, it.mlPer100Km) },
            prices = entries.filterIsInstance<Refuel>().filter { it.date in period }.sortedWith(entryOrder).map { ChartPoint(it.date, it.priceMilli) },
            groups = groups(shown, categories),
            hasPurchase = hasPurchase,
            grPerKmWithPurchase = km?.takeIf { hasPurchase }?.let { perKm(inPeriod, it) },
        )
    }

    /** Kilka aut naraz: sumują się tylko koszty. Przebieg, spalanie i koszt kilometra mają sens osobno dla każdego auta, więc tu są puste. */
    fun together(entries: List<Entry>, categories: List<Category>, period: Period, today: LocalDate, withPurchase: Boolean = false): Stats =
        build(entries, categories, period, today, withPurchase)
            .copy(km = null, mlPer100Km = null, grPerKm = null, consumption = emptyList(), prices = emptyList(), grPerKmWithPurchase = null)

    private fun costs(entries: List<Entry>, categories: List<Category>): List<Cost> {
        val main = categories.associate { it.id to (it.parentId ?: it.id) }
        return entries.flatMap { entry ->
            when (entry) {
                is Refuel -> listOf(Cost(entry.date, BuiltInCategories.fuel(entry.fuel), BuiltInCategories.FUEL, entry.amountGr))
                is Expense -> entry.items.map { Cost(entry.date, it.categoryId, main[it.categoryId] ?: BuiltInCategories.OTHER, it.amountGr) }
            }
        }
    }

    private fun perKm(costs: List<Cost>, km: Int): Long = (costs.sumOf { it.amountGr } + km / 2) / km

    /** Suma przyrostów licznika. Spadek oznacza nowy licznik, więc jego odczyt tylko zaczyna liczenie od nowa. */
    internal fun driven(entries: List<Entry>, period: Period): Int? {
        val readings = entries.sortedWith(entryOrder).filter { it.odometerKm != null && it.date <= period.to }
        val before = readings.lastOrNull { it.date < period.from }
        val counted = listOfNotNull(before) + readings.filter { it.date >= period.from }
        return counted.map { it.odometerKm!! }.zipWithNext { a, b -> (b - a).coerceAtLeast(0) }.sum().takeIf { it > 0 }
    }

    private fun months(entries: List<Cost>, period: Period, today: LocalDate): List<MonthCost> {
        val byMonth = entries.groupBy { YearMonth.from(it.date) }
        val last = minOf(YearMonth.from(period.to), maxOf(YearMonth.from(today), byMonth.keys.maxOrNull() ?: YearMonth.from(today)))
        return generateSequence(YearMonth.from(period.from)) { it.plusMonths(1) }.takeWhile { it <= last }
            .map { month -> MonthCost(month, byMonth[month].orEmpty().sumOf { it.amountGr }) }.toList()
    }

    private fun groups(costs: List<Cost>, categories: List<Category>): List<GroupCost> {
        val names = categories.associate { it.id to it.name }
        fun List<Cost>.sum() = sumOf { it.amountGr }
        return costs.groupBy { it.mainId }.map { (main, inMain) ->
            val parts = inMain.groupBy { it.categoryId }
                .map { (id, inPart) -> GroupCost(id, if (id == main) "Bez podkategorii" else names[id] ?: "Bez podkategorii", inPart.sum()) }
                .filter { it.amountGr > 0 }.sortedByDescending { it.amountGr }
            GroupCost(main, names[main] ?: "Inne", inMain.sum(), parts.takeIf { it.singleOrNull()?.id != main }.orEmpty())
        }.filter { it.amountGr > 0 }.sortedByDescending { it.amountGr }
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
