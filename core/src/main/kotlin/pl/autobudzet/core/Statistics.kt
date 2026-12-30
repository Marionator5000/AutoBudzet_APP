package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Okres razem z dniem pierwszym i ostatnim. */
data class Period(val from: LocalDate, val to: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = date in from..to

    companion object {
        fun month(month: YearMonth) = Period(month.atDay(1), month.atEndOfMonth())
        fun year(year: Int) = Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

data class ChartPoint(val date: LocalDate, val value: Long)

/** [groups] to kategorie główne tego miesiąca, bez podkategorii. */
data class MonthCost(val month: YearMonth, val amountGr: Long, val groups: List<GroupCost> = emptyList())

/** Koszt kategorii, a w [parts] jej podkategorii. */
data class GroupCost(val id: Long, val name: String, val amountGr: Long, val parts: List<GroupCost> = emptyList())

/** Jeden wpis na liście największych wydatków. [amountGr] nie obejmuje rzeczy, których statystyki teraz nie liczą. */
data class BigCost(val entryId: Long, val carId: Long, val date: LocalDate, val title: String, val amountGr: Long, val place: String?, val refuel: Boolean)

/**
 * Jazda w jednym miesiącu, a na brzegach okresu w jego części, bez zakupu auta. [grPer100Km] jest puste, gdy kilometrów jest za mało, żeby koszt coś mówił.
 * [top] to największy wydatek poza paliwem. [whole] jest fałszem w miesiącu, który trwa albo w którym zaczęła się historia.
 * [kmPerDay] liczy się od poprzedniego odczytu licznika, choćby był dwa miesiące wcześniej; [afterGap] mówi, że właśnie tak było i [km] są z dłuższego czasu.
 */
data class MonthDrive(
    val month: YearMonth, val km: Int, val costGr: Long, val grPer100Km: Long?, val top: BigCost?, val whole: Boolean,
    val kmPerDay: Int? = null, val reading: Boolean = true, val firstReading: Boolean = false, val afterGap: Boolean = false,
)

/** Średnia cena litra na jednej stacji. [mlPer100Km] to spalanie na paliwie z niej, liczone z baków, do których nic nie dolano. */
data class StationPrice(val name: String, val count: Int, val priceMilli: Long, val mlPer100Km: Long? = null)

/** Spalanie od kwietnia do września i od października do marca. [extraGr] to ile więcej kosztowało paliwo w porze, w której auto pali więcej. */
data class Seasons(val summerMl: Long, val winterMl: Long, val extraGr: Long)

/** Pojedyncze baki i tankowania, które się wyróżniają; puste, gdy jest ich za mało, żeby się wyróżniać. */
data class FuelRecords(val best: Segment? = null, val worst: Segment? = null, val cheapest: Refuel? = null, val dearest: Refuel? = null, val biggest: Refuel? = null)

/** Tankowania z jednego miesiąca. */
data class FuelMonth(val month: YearMonth, val amountGr: Long, val volumeMl: Long, val count: Int)

/** Ostatni pomiar na tle innych z okresu. */
data class Against(val last: Long, val low: Long, val high: Long, val average: Long)

/** Ostatni bak: spalanie, paliwo na kilometr w groszach i cena litra. Puste jest to, co nie ma się na czym wyróżniać. */
data class LastTank(val mlPer100Km: Against? = null, val grPerKm: Against? = null, val priceMilli: Against? = null)

/** Tankowania z okresu. [stations] są od najtańszej, a [longestTank] to najwięcej kilometrów od pełnego baku do następnego, bez dolewania po drodze. */
data class FuelStats(
    val amountGr: Long, val volumeMl: Long, val count: Int, val priceMilli: Long, val grPer100Km: Long?, val kmBetween: Int?, val stations: List<StationPrice>, val longestTank: ChartPoint?,
    val daysBetween: Int? = null,
    /** Spalanie z ostatnich trzech baków, gdy przed nimi były jeszcze inne. */
    val lastTanksMl: Long? = null,
    val seasons: Seasons? = null, val records: FuelRecords = FuelRecords(),
    /** Dwutlenek węgla ze spalonego paliwa i ile gramów to na kilometr. */
    val co2Grams: Long = 0, val co2PerKm: Int? = null,
    val months: List<FuelMonth> = emptyList(),
    /** Ile litrów wychodzi na dzień; puste, gdy dni jest za mało. */
    val mlPerDay: Long? = null,
    /** Ile będzie kosztować paliwo w następnym miesiącu, jeśli jazda będzie taka jak przez ostatnie trzy; tylko w okresie, który trwa. */
    val nextMonthGr: Long? = null,
    val last: LastTank = LastTank(),
    /** Ile z [count] tankowań było do pełna. */
    val fullCount: Int = 0,
)

/** Koszt, który jest także wtedy, gdy auto stoi ([fixedGr]), i koszt samej jazdy ([drivingGr]), bez zakupu auta. */
data class Standing(val fixedGr: Long, val fixedPerMonthGr: Long, val drivingGr: Long, val drivingPer100KmGr: Long)

/** Rok obok poprzedniego. [now] i [before] rosną od stycznia; [beforeGr] kończy się tego samego dnia co [nowGr], a [before] na końcu roku. */
data class YearCompare(val year: Int, val nowGr: Long, val beforeGr: Long, val now: List<ChartPoint>, val before: List<ChartPoint>)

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
    /** Ile w tym okresie poszło na zakup auta, także gdy [totalGr] go nie obejmuje. */
    val purchaseGr: Long = 0,
    /** Koszt kilometra razem z zakupem auta; [grPerKm] nigdy go nie obejmuje. */
    val grPerKmWithPurchase: Long? = null,
    /** Koszt 100 km bez zakupu auta. */
    val grPer100Km: Long? = null,
    /** Średnio na miesiąc. Niepełny miesiąc liczy się tylko częścią, więc ten, który trwa, jej nie zaniża. Puste przed upływem pierwszego miesiąca. */
    val grPerMonth: Long? = null,
    val grPerDay: Long? = null,
    /** Z ilu dni są te koszty; puste, gdy jest ich za mało, żeby dzielić na dni. */
    val days: Int? = null,
    /** Ile wyjdzie w całym roku, jeśli reszta będzie taka jak ostatnio; tylko w roku, który trwa, i bez zakupu auta. */
    val yearEndGr: Long? = null,
    val standing: Standing? = null,
    /** Od największego. */
    val costs: List<BigCost> = emptyList(),
    val fuel: FuelStats? = null,
    val drives: List<MonthDrive> = emptyList(),
    val kmPerMonth: Int? = null,
    val kmPerDay: Int? = null,
    /** Ile kilometrów będzie z całego roku, jeśli reszta będzie taka jak dotąd; tylko w roku, który trwa. */
    val yearEndKm: Int? = null,
)

fun costPer100Km(amountGr: Long, km: Int): Long = (amountGr * 100 + km / 2) / km

object Statistics {
    /** Przy krótszej jeździe koszt 100 km mówiłby tylko o tym, że auto stało. */
    private const val ENOUGH_KM = 100

    /** Tyle dni musi być między odczytami licznika, żeby z nich przewidywać; tankując raz w miesiącu, ma się ich od 28. */
    private const val ENOUGH_DAYS = 28

    private const val DAYS_IN_MONTH = 365.25 / 12

    /** Z tylu dni przewiduje się paliwo na następny miesiąc. */
    private const val LAST_DAYS = 90L

    private const val FEW = 3
    private const val LAST_TANKS = 3

    /** Gramy dwutlenku węgla ze spalenia litra; zwykle podawane wartości. */
    private val CO2_PER_LITRE = mapOf(FuelType.BENZYNA to 2310L, FuelType.DIESEL to 2680L, FuelType.LPG to 1510L)

    internal class Cost(val date: LocalDate, val categoryId: Long, val mainId: Long, val amountGr: Long)

    /**
     * [withPurchase] dolicza zakup auta do sumy, słupków i podziału; duża wpłata zasłoniłaby resztę, więc zwykle jest osobno.
     * [former] to dzień, od którego auta już nie ma: dalej nie ma czego uśredniać ani przewidywać.
     */
    fun build(
        entries: List<Entry>, categories: List<Category>, period: Period, today: LocalDate, withPurchase: Boolean = false, former: LocalDate? = null,
    ): Stats {
        val until = minOf(today, former ?: today)
        val all = costs(entries, categories)
        val driving = all.filter { it.mainId != BuiltInCategories.PURCHASE }
        val drivingNow = driving.filter { it.date in period }
        val counted = if (withPurchase) all else driving
        val shown = counted.filter { it.date in period }
        val km = driven(entries, period)
        val segments = segments(entries, period)
        val hasPurchase = all.size > driving.size
        val amountGr = shown.sumOf { it.amountGr }
        val covered = covered(period, counted.minOfOrNull { it.date }, maxOf(until, shown.maxOfOrNull { it.date } ?: until))
        val pace = pace(entries, period)
        val drives = drives(entries, categories, drivingNow, period, until)
        val names = categories.associateBy { it.id }
        val days = covered?.let { ChronoUnit.DAYS.between(it.from, it.to).toInt() + 1 }?.takeIf { it >= ENOUGH_DAYS }
        return Stats(
            totalGr = amountGr,
            km = km,
            mlPer100Km = Consumption.average(segments),
            grPerKm = km?.let { perKm(drivingNow, it) },
            months = covered?.let { months(shown, it, period, until, categories) }.orEmpty(),
            consumption = segments.map { ChartPoint(it.endDate, it.mlPer100Km) },
            prices = refuels(entries, period).map { ChartPoint(it.date, it.priceMilli) },
            groups = groups(shown, categories),
            hasPurchase = hasPurchase,
            purchaseGr = all.sumOf { if (it.mainId == BuiltInCategories.PURCHASE && it.date in period) it.amountGr else 0 },
            grPerKmWithPurchase = km?.takeIf { hasPurchase }?.let { perKm(all.filter { cost -> cost.date in period }, it) },
            grPer100Km = per100(drivingNow.sumOf { it.amountGr }, km),
            grPerMonth = covered?.let { perMonth(amountGr, it) },
            grPerDay = days?.let { (amountGr.toDouble() / it).roundToLong() },
            days = days,
            yearEndGr = if (withPurchase || former != null || period != Period.year(today.year)) null else yearEnd(driving, amountGr, today),
            standing = covered?.let { standing(drivingNow, km, it) },
            costs = entries.filter { it.date in period }.mapNotNull { big(it, names, withPurchase) }.sortedByDescending { it.amountGr },
            fuel = fuel(entries, period, segments, km)?.let { fuel ->
                fuel.copy(
                    months = covered?.let { fuelMonths(refuels(entries, period), it, period, until) }.orEmpty(),
                    mlPerDay = days?.let { fuel.volumeMl / it },
                    nextMonthGr = if (former != null || today !in period) null else nextMonth(entries, today),
                )
            },
            drives = drives,
            kmPerMonth = pace?.takeIf { it.days >= ENOUGH_DAYS }?.let { (it.perDay * DAYS_IN_MONTH).roundToInt() },
            kmPerDay = pace?.rounded,
            yearEndKm = pace?.takeIf { it.days >= ENOUGH_DAYS && former == null && today in period && period == Period.year(today.year) }
                ?.let { ((it.km + it.perDay * ChronoUnit.DAYS.between(it.last, period.to)) / 10).roundToInt() * 10 },
        )
    }

    /** [former] jest tu wtedy, gdy żadnego z aut już nie ma: to dzień, w którym odeszło ostatnie. Kilka aut naraz: sumują się tylko koszty. Przebieg, spalanie i koszt kilometra mają sens osobno dla każdego auta, więc tu są puste. */
    fun together(entries: List<Entry>, categories: List<Category>, period: Period, today: LocalDate, withPurchase: Boolean = false, former: LocalDate? = null): Stats =
        build(entries, categories, period, today, withPurchase, former)
            .copy(
                km = null, mlPer100Km = null, grPerKm = null, grPer100Km = null, consumption = emptyList(), prices = emptyList(), grPerKmWithPurchase = null,
                days = null, yearEndGr = null, standing = null, fuel = null, drives = emptyList(), kmPerMonth = null, kmPerDay = null, yearEndKm = null,
            )

    /**
     * Null, gdy wpisy nie obejmują całego poprzedniego roku: z samą jego końcówką każdy następny rok wyglądałby na droższy.
     * Gdy auta już nie ma ([former]), oba lata liczą się do tego dnia albo do ostatniego kosztu po nim.
     */
    fun yearOnYear(entries: List<Entry>, categories: List<Category>, year: Int, today: LocalDate, withPurchase: Boolean = false, former: LocalDate? = null): YearCompare? {
        val costs = costs(entries, categories).filter { withPurchase || it.mainId != BuiltInCategories.PURCHASE }
        val first = costs.minOfOrNull { it.date } ?: return null
        val until = if (former == null) today else minOf(today, maxOf(former, costs.filter { it.date.year == year }.maxOfOrNull { it.date } ?: former))
        if (year > until.year || YearMonth.from(first) > YearMonth.of(year - 1, 1)) return null
        val end = minOf(until, LocalDate.of(year, 12, 31))
        fun growing(year: Int, end: LocalDate): List<ChartPoint> {
            val inYear = costs.filter { it.date.year == year }
            val days = (1..12).map { YearMonth.of(year, it).atEndOfMonth() }.takeWhile { it < end } + end
            return listOf(ChartPoint(LocalDate.of(year, 1, 1), 0)) + days.map { day -> ChartPoint(day, inYear.filter { it.date <= day }.sumOf { it.amountGr }) }
        }
        val now = growing(year, end)
        val before = growing(year - 1, LocalDate.of(year - 1, 12, 31))
        // 29 lutego porównuje się z 28 lutego
        val beforeGr = costs.filter { it.date.year == year - 1 && it.date <= end.minusYears(1) }.sumOf { it.amountGr }
        return if (beforeGr > 0) YearCompare(year, now.last().value, beforeGr, now, before) else null
    }

    internal fun costs(entries: List<Entry>, categories: List<Category>): List<Cost> {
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
    internal fun driven(entries: List<Entry>, period: Period): Int? =
        readings(entries, period).map { it.odometerKm!! }.zipWithNext { a, b -> (b - a).coerceAtLeast(0) }.sum().takeIf { it > 0 }

    private fun readings(entries: List<Entry>, period: Period): List<Entry> {
        val readings = entries.sortedWith(entryOrder).filter { it.odometerKm != null && it.date <= period.to }
        return listOfNotNull(readings.lastOrNull { it.date < period.from }) + readings.filter { it.date >= period.from }
    }

    private fun firstReading(entries: List<Entry>): LocalDate? = entries.filter { it.odometerKm != null }.minOfOrNull { it.date }

    private class Pace(val km: Int, val days: Int, val last: LocalDate) {
        val perDay: Double get() = km.toDouble() / days

        /** Puste, gdy dni jest tak mało, że liczba nic by nie mówiła. */
        val rounded: Int? get() = if (days < 7) null else perDay.roundToInt().takeIf { it > 0 }
    }

    /** Tempo jazdy między pierwszym a ostatnim odczytem, a nie między końcami okresu: po ostatnim odczycie nie wiadomo, ile przejechano. */
    private fun pace(entries: List<Entry>, period: Period): Pace? {
        val readings = readings(entries, period).ifEmpty { return null }
        val days = ChronoUnit.DAYS.between(readings.first().date, readings.last().date).toInt()
        return driven(entries, period)?.takeIf { days > 0 }?.let { Pace(it, days, readings.last().date) }
    }

    /** Część okresu, z której są dane: od pierwszego wpisu w całej historii do [until]. */
    private fun covered(period: Period, first: LocalDate?, until: LocalDate): Period? =
        first?.let { Period(maxOf(period.from, it), minOf(period.to, until)) }?.takeIf { it.from <= it.to }

    /** Ile miesięcy ma okres; niepełny liczy się częścią. */
    private fun monthsIn(period: Period): Double = monthsOf(period).sumOf { month ->
        val days = ChronoUnit.DAYS.between(maxOf(period.from, month.atDay(1)), minOf(period.to, month.atEndOfMonth())) + 1
        days.toDouble() / month.lengthOfMonth()
    }

    private fun monthsOf(period: Period): List<YearMonth> =
        generateSequence(YearMonth.from(period.from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(period.to) }.toList()

    private fun perMonth(value: Long, covered: Period): Long? = monthsIn(covered).takeIf { it >= 1 }?.let { (value / it).roundToLong() }

    /** Miesiące od pierwszego wpisu w historii: wcześniejsze byłyby puste, bo nikt ich nie zapisywał. */
    private fun months(costs: List<Cost>, covered: Period, period: Period, until: LocalDate, categories: List<Category>): List<MonthCost> {
        val byMonth = costs.groupBy { YearMonth.from(it.date) }
        val last = minOf(YearMonth.from(period.to), maxOf(YearMonth.from(until), byMonth.keys.maxOrNull() ?: YearMonth.from(until)))
        return monthsOf(Period(covered.from, last.atEndOfMonth())).map { month ->
            val inMonth = byMonth[month].orEmpty()
            MonthCost(month, inMonth.sumOf { it.amountGr }, groups(inMonth, categories).map { it.copy(parts = emptyList()) })
        }
    }

    private fun drives(entries: List<Entry>, categories: List<Category>, driving: List<Cost>, period: Period, until: LocalDate): List<MonthDrive> {
        val first = firstReading(entries) ?: return emptyList()
        val names = categories.associateBy { it.id }
        val inPeriod = entries.filter { it.date in period }
        val covered = covered(period, first, maxOf(until, inPeriod.maxOfOrNull { it.date } ?: until)) ?: return emptyList()
        val costs = driving.groupBy { YearMonth.from(it.date) }
        val expenses = inPeriod.filter { it is Expense }.groupBy { YearMonth.from(it.date) }
        // Kilometry należą do miesiąca, w którym odczytano licznik; odczyt sprzed okresu jest tylko początkiem
        val readings = readings(entries, period)
        val steps = readings.zipWithNext().groupBy { (_, next) -> YearMonth.from(next.date) }
        return monthsOf(covered).map { month ->
            val inMonth = steps[month].orEmpty()
            val km = inMonth.sumOf { (one, next) -> (next.odometerKm!! - one.odometerKm!!).coerceAtLeast(0) }
            val costGr = costs[month].orEmpty().sumOf { it.amountGr }
            val start = inMonth.firstOrNull()?.first?.date
            MonthDrive(
                month, km, costGr, per100(costGr, km),
                top = expenses[month].orEmpty().mapNotNull { big(it, names, withPurchase = false) }.maxByOrNull { it.amountGr },
                whole = month.atDay(1).let { it >= first && it >= period.from } && month.atEndOfMonth().let { it < until && it <= period.to },
                kmPerDay = start?.let { Pace(km, ChronoUnit.DAYS.between(it, inMonth.last().second.date).toInt(), it) }?.rounded,
                reading = readings.any { it.date in period && YearMonth.from(it.date) == month },
                firstReading = YearMonth.from(first) == month,
                afterGap = start != null && YearMonth.from(start) < month.minusMonths(1),
            )
        }
    }

    /** Do tego, co już wydano, dodaje resztę roku w tempie z ostatnich dwunastu miesięcy. */
    private fun yearEnd(driving: List<Cost>, soFarGr: Long, today: LocalDate): Long? {
        val first = driving.minOfOrNull { it.date } ?: return null
        val since = maxOf(first, today.minusDays(364))
        val days = ChronoUnit.DAYS.between(since, today) + 1
        val left = ChronoUnit.DAYS.between(today, LocalDate.of(today.year, 12, 31))
        if (days < ENOUGH_DAYS || left == 0L) return null
        val (policies, others) = driving.partition { it.mainId == BuiltInCategories.INSURANCE }
        // Ubezpieczenie i przegląd są raz w roku, więc dojdą tylko te, które rok temu były po tym samym dniu
        val coming = policies.filter { it.date > today.minusYears(1) && it.date.year == today.year - 1 }.sumOf { it.amountGr }
        return ((soFarGr + coming + others.filter { it.date in since..today }.sumOf { it.amountGr }.toDouble() * left / days) / 1000).roundToLong() * 1000
    }

    private fun standing(driving: List<Cost>, km: Int?, covered: Period): Standing? {
        val fixed = driving.filter { it.mainId == BuiltInCategories.INSURANCE }.sumOf { it.amountGr }
        val moving = driving.sumOf { it.amountGr } - fixed
        // Polisa i przegląd wystarczają na rok, także gdy wpisy są dopiero od kilku miesięcy
        return if (fixed <= 0 || moving <= 0) null else per100(moving, km)?.let { Standing(fixed, (fixed / maxOf(monthsIn(covered), 12.0)).roundToLong(), moving, it) }
    }

    private fun per100(amountGr: Long, km: Int?): Long? = km?.takeIf { it >= ENOUGH_KM }?.let { costPer100Km(amountGr, it) }

    private fun big(entry: Entry, categories: Map<Long, Category>, withPurchase: Boolean): BigCost? {
        val counted = if (entry !is Expense || withPurchase) entry else entry.copy(items = entry.items.filter { (categories[it.categoryId]?.parentId ?: it.categoryId) != BuiltInCategories.PURCHASE })
        if (counted.amountGr <= 0) return null
        val place = when (entry) {
            is Refuel -> entry.station
            is Expense -> entry.place
        }
        return BigCost(entry.id, entry.carId, entry.date, History.title(counted, categories), counted.amountGr, place, entry is Refuel)
    }

    private fun refuels(entries: List<Entry>, period: Period): List<Refuel> = entries.filterIsInstance<Refuel>().filter { it.date in period }.sortedWith(entryOrder)

    private fun segments(entries: List<Entry>, period: Period): List<Segment> =
        FuelType.entries.flatMap { Consumption.segments(entries, it) }.filter { it.endDate in period }

    private fun fuel(entries: List<Entry>, period: Period, segments: List<Segment>, km: Int?): FuelStats? {
        val refuels = refuels(entries, period).ifEmpty { return null }
        val between = entries.filterIsInstance<Refuel>().sortedWith(entryOrder).zipWithNext().filter { (_, next) -> next.date in period && !next.missedPrevious }
        val distances = between.map { (one, next) -> next.odometerKm - one.odometerKm }.filter { it > 0 }
        // Odcinek jest z jednego baku, gdy wlano na nim tylko tyle, ile przy ostatnim tankowaniu
        val volumes = refuels.associate { it.id to it.volumeMl }
        val single = segments.filter { volumes[it.endEntryId] == it.volumeMl }
        val longest = single.maxByOrNull { it.km }
        val names = entries.filterIsInstance<Refuel>().associate { it.id to it.station?.trim()?.lowercase() }
        val stations = refuels.filter { !it.station.isNullOrBlank() }.groupBy { it.station!!.trim().lowercase() }
            .map { (name, here) -> StationPrice(here.last().station!!.trim(), here.size, averagePrice(here), Consumption.average(single.filter { names[it.startEntryId] == name })) }
            .sortedWith(compareBy({ it.priceMilli }, { -it.count }))
        val amountGr = refuels.sumOf { it.amountGr }
        val price = averagePrice(refuels)
        // Benzyny i gazu nie ma co porównywać ze sobą
        val tanks = if (refuels.distinctBy { it.fuel }.size == 1) segments.sortedBy { it.endDate } else emptyList()
        val co2 = refuels.sumOf { it.volumeMl * CO2_PER_LITRE.getValue(it.fuel) } / 1000
        val volume = refuels.sumOf { it.volumeMl }
        return FuelStats(
            amountGr, volume, refuels.size, price, per100(amountGr, km), distances.takeIf { it.isNotEmpty() }?.average()?.roundToInt(), stations, longest?.let { ChartPoint(it.endDate, it.km.toLong()) },
            daysBetween = between.map { (one, next) -> ChronoUnit.DAYS.between(one.date, next.date) }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceAtLeast(1),
            lastTanksMl = if (tanks.size < LAST_TANKS * 2) null else Consumption.average(tanks.takeLast(LAST_TANKS)),
            seasons = seasons(tanks, price),
            records = if (refuels.size < FEW) FuelRecords() else FuelRecords(
                tanks.takeIf { it.size >= FEW }?.minBy { it.mlPer100Km }, tanks.takeIf { it.size >= FEW }?.maxBy { it.mlPer100Km },
                refuels.minBy { it.priceMilli }, refuels.maxBy { it.priceMilli }, refuels.maxBy { it.volumeMl },
            ),
            last = lastTank(tanks, refuels, price),
            fullCount = refuels.count { it.full },
            co2Grams = co2, co2PerKm = Consumption.average(tanks)?.takeIf { volume > 0 }?.let { (it * (co2.toDouble() / volume) / 100).roundToInt() },
        )
    }

    private fun fuelMonths(refuels: List<Refuel>, covered: Period, period: Period, until: LocalDate): List<FuelMonth> {
        val byMonth = refuels.groupBy { YearMonth.from(it.date) }
        val last = minOf(YearMonth.from(period.to), maxOf(YearMonth.from(until), byMonth.keys.max()))
        return monthsOf(Period(covered.from, last.atEndOfMonth())).map { month ->
            val inMonth = byMonth[month].orEmpty()
            FuelMonth(month, inMonth.sumOf { it.amountGr }, inMonth.sumOf { it.volumeMl }, inMonth.size)
        }
    }

    /** Do pełnych dziesięciu złotych, bo dokładniejsza liczba udawałaby pewność. */
    private fun nextMonth(entries: List<Entry>, today: LocalDate): Long? {
        val refuels = entries.filterIsInstance<Refuel>()
        val since = today.minusDays(LAST_DAYS - 1)
        if (refuels.isEmpty() || refuels.minOf { it.date } > since) return null
        val spent = refuels.filter { it.date in since..today }.sumOf { it.amountGr }
        return ((spent.toDouble() / LAST_DAYS * YearMonth.from(today).plusMonths(1).lengthOfMonth()) / 1000).roundToLong().times(1000).takeIf { it > 0 }
    }

    /** [tanks] są puste, gdy tankowano różne paliwa, bo ich spalania i ceny nie ma co porównywać. */
    private fun lastTank(tanks: List<Segment>, refuels: List<Refuel>, averagePrice: Long): LastTank {
        fun against(values: List<Long>, average: Long) = values.takeIf { it.size >= FEW && it.min() != it.max() }?.let { Against(it.last(), it.min(), it.max(), average) }
        if (tanks.isEmpty()) return LastTank()
        // Tankowania z odcinka to te po jego początku; samo początkowe zostało wyjeżdżone wcześniej
        val sorted = refuels.sortedWith(entryOrder)
        val paid = tanks.map { tank ->
            val end = sorted.indexOfFirst { it.id == tank.endEntryId }
            var left = tank.volumeMl
            var amountGr = 0L
            var i = end
            while (i >= 0 && left > 0) {
                left -= sorted[i].volumeMl
                amountGr += sorted[i].amountGr
                i--
            }
            amountGr.takeIf { left <= 0 }
        }
        val known = tanks.zip(paid).filter { it.second != null }
        val km = known.sumOf { it.first.km }
        return LastTank(
            mlPer100Km = against(tanks.map { it.mlPer100Km }, Consumption.average(tanks)!!),
            grPerKm = if (known.isEmpty() || known.last().first != tanks.last()) null else against(known.map { (tank, gr) -> (gr!! + tank.km / 2) / tank.km }, (known.sumOf { it.second!! } + km / 2) / km),
            priceMilli = against(sorted.map { it.priceMilli }, averagePrice),
        )
    }

    /** Null, dopóki w każdej porze nie ma co najmniej dwóch baków. */
    private fun seasons(tanks: List<Segment>, priceMilli: Long): Seasons? {
        val (summer, winter) = tanks.partition { it.endDate.monthValue in 4..9 }
        if (summer.size < 2 || winter.size < 2) return null
        val (warm, cold) = Consumption.average(summer)!! to Consumption.average(winter)!!
        val km = (if (cold >= warm) winter else summer).sumOf { it.km }
        return Seasons(warm, cold, (abs(cold - warm).toDouble() * km / 100 * priceMilli / 10_000).roundToLong())
    }

    /** Średnia ważona litrami: małe tankowanie znaczy mniej niż duże. */
    private fun averagePrice(refuels: List<Refuel>): Long {
        val volume = refuels.sumOf { it.volumeMl }
        return if (volume == 0L) refuels.map { it.priceMilli }.average().roundToLong() else (refuels.sumOf { it.priceMilli * it.volumeMl } + volume / 2) / volume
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
