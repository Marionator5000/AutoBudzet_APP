package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Koszt kilometra od zakupu do tego dnia, w groszach. Część [carGr] to samo auto, a [runningGr] sama jazda. */
data class KmCost(val date: LocalDate, val totalGr: Long, val runningGr: Long) {
    val carGr: Long get() = totalGr - runningGr
}

/** Ile wydano od zakupu do tego dnia. [carGr] to cena auta, prowizja, podatek i zapłacone odsetki. */
data class Spent(val date: LocalDate, val carGr: Long, val runningGr: Long) {
    val totalGr: Long get() = carGr + runningGr
}

/** Jazda w jednym roku, bez kosztu auta; liczby są te same co w statystykach tego roku. */
data class YearCost(val year: Int, val km: Int?, val runningGr: Long, val perKmGr: Long?)

/** Ile będzie kosztował kilometr za [years] lat. */
data class LaterCost(val years: Int, val odometerKm: Int, val perKmGr: Long)

/** Ile auto straciło na wartości. [lossGr] jest ujemna, gdy auto jest warte więcej, niż kosztowało. */
data class Loss(val worth: Worth, val sold: Boolean, val lossGr: Long, val perMonthGr: Long?, val perKmGr: Long?)

/**
 * Wszystko, co auto kosztowało od zakupu. Gdy ceny zakupu nie podano ([priceKnown]), jest tu sama jazda.
 * [perKm] zaczyna się dopiero wtedy, gdy koszt kilometra nie jest już wielokrotnie większy niż teraz; [shortened] mówi, że coś przez to pominięto.
 * [wholeYear]: prognoza [later] opiera się na całym ostatnim roku, a nie na krótszej historii.
 */
data class CarLife(
    val from: LocalDate, val to: LocalDate, val km: Int?, val priceKnown: Boolean, val now: Spent, val perKm: List<KmCost>, val shortened: Boolean,
    val later: List<LaterCost>, val wholeYear: Boolean, val years: List<YearCost>, val spent: List<Spent>, val loss: Loss?,
) {
    private val days get() = ChronoUnit.DAYS.between(from, to) + 1
    val nowPerKm: KmCost? get() = perKm.lastOrNull()

    /** Oba puste przed upływem miesiąca. */
    val perMonthGr: Long? get() = days.takeIf { it >= MONTH_DAYS }?.let { (now.totalGr * DAYS_IN_MONTH / it).roundToLong() }
    val perDayGr: Long? get() = days.takeIf { it >= MONTH_DAYS }?.let { (now.totalGr.toDouble() / it).roundToLong() }
}

private const val MONTH_DAYS = 30
private const val DAYS_IN_YEAR = 365.25
private const val DAYS_IN_MONTH = DAYS_IN_YEAR / 12

/** Przy krótszej jeździe koszt kilometra mówiłby tylko o tym, że auto stało. */
private const val ENOUGH_KM = 100

/** Tyle dni i kilometrów trzeba, żeby z nich przewidywać następne lata. */
private const val ENOUGH_DAYS = 90
private const val ENOUGH_KM_AHEAD = 500

/** Ile razy większy niż teraz może być koszt na początku wykresu; większy spłaszczyłby całą resztę. */
private const val TIMES_NOW = 3

private val AHEAD = listOf(1, 3, 5)

/** Null, gdy nie ma ani wpisów, ani daty zakupu. */
fun carLife(car: Car, entries: List<Entry>, categories: List<Category>, loan: Loan?, today: LocalDate): CarLife? {
    val costs = Statistics.costs(entries, categories).filter { it.date <= today }.sortedBy { it.date }
    val to = minOf(car.former?.since ?: today, today)
    val from = minOf(car.bought?.date ?: entries.minOfOrNull { it.date } ?: return null, to)
    val price = car.bought?.priceGr
    val (purchase, running) = costs.partition { it.mainId == BuiltInCategories.PURCHASE }
    val extra = purchase.filter { it.categoryId in FEES }
    fun spent(date: LocalDate, until: LocalDate = date) = Spent(date, if (price == null) 0 else price + extra.until(until), running.until(until))
    val now = spent(to, today)

    // Z datą zakupu pierwszy odczyt to przebieg początkowy, a bez niej nie wiadomo, z którego jest dnia i co wtedy wydano. Spadek to nowy licznik.
    val odometer = listOfNotNull(car.bought?.let { Reading(car.startOdometerKm, from) }) + readings(car, entries) + listOfNotNull(car.former?.km?.let { Reading(it, to) })
    val driven = odometer.zipWithNext { a, b -> (b.km - a.km).coerceAtLeast(0) }.runningFold(0, Int::plus)
    val km = driven.last().takeIf { it >= ENOUGH_KM }
    fun perKm(spent: Spent, km: Int) = KmCost(spent.date, (spent.totalGr + km / 2) / km, (spent.runningGr + km / 2) / km)
    val points = if (km == null) emptyList() else odometer.indices.drop(1).groupBy { YearMonth.from(odometer[it].date) }.filterKeys { it < YearMonth.from(to) }.values
        .map { it.last() }.filter { driven[it] >= ENOUGH_KM }.map { perKm(spent(odometer[it].date), driven[it]) }.sortedBy { it.date } + perKm(now, km)
    val shown = points.dropWhile { it.totalGr > points.last().totalGr * TIMES_NOW }

    val worth = car.former?.let { former -> former.saleGr?.let { Worth(it, former.since) } } ?: car.worth.takeIf { car.former == null }
    val days = ChronoUnit.DAYS.between(from, to) + 1
    val pace = if (car.former != null || km == null || price == null) null else pace(odometer, driven, running, from, to)
    val future = if (pace == null) emptyList() else loan?.schedule(entries).orEmpty().filter { !it.paid }
    val firstYear = minOf(from, costs.firstOrNull()?.date ?: from).year
    return CarLife(
        from, to, km, price != null, now, shown, shortened = shown.size < points.size,
        later = if (pace == null) emptyList() else AHEAD.map { years ->
            val interest = future.filter { it.date <= to.plusYears(years.toLong()) }.sumOf { it.interestGr }
            val odometerKm = ((lastKm(car, entries) + pace.km * years) / 100).roundToInt() * 100
            LaterCost(years, odometerKm, ((now.totalGr + interest + pace.costGr * years) / (km!! + pace.km * years)).roundToLong())
        },
        wholeYear = pace?.wholeYear ?: false,
        years = (to.year downTo firstYear).map { year ->
            val gr = running.filter { it.date.year == year }.sumOf { it.amountGr }
            val inYear = Statistics.driven(entries, Period.year(year))
            YearCost(year, inYear, gr, inYear?.let { (gr + it / 2) / it })
        }.filter { it.km != null || it.runningGr > 0 },
        spent = (listOf(from) + generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it < YearMonth.from(to) }.map { it.atEndOfMonth() }).distinct().filter { it < to }.map { spent(it) } + now,
        loss = if (worth == null || price == null) null else {
            val lossGr = price - worth.priceGr
            Loss(
                worth, sold = car.former != null, lossGr, days.takeIf { it >= MONTH_DAYS }?.let { (lossGr * DAYS_IN_MONTH / it).roundToLong() },
                // Po sprzedaży to samo mówi ekran „Ile kosztowało auto”
                if (car.former != null) carCost(car, entries, categories, loan)?.perKmGr else km?.let { ((now.totalGr - worth.priceGr).toDouble() / it).roundToLong() },
            )
        },
    )
}

/** Co dolicza się do ceny auta. Raty i wkład własny są już w cenie. */
private val FEES = setOf(BuiltInCategories.COMMISSION, BuiltInCategories.PCC, BuiltInCategories.INTEREST)

private fun List<Statistics.Cost>.until(date: LocalDate) = takeWhile { it.date <= date }.sumOf { it.amountGr }

/** Ile kilometrów i ile kosztów jazdy przypada na rok. */
private class YearPace(val km: Double, val costGr: Double, val wholeYear: Boolean)

/** Z ostatnich dwunastu miesięcy, a gdy historia jest krótsza, z tego, co jest. */
private fun pace(odometer: List<Reading>, driven: List<Int>, running: List<Statistics.Cost>, from: LocalDate, to: LocalDate): YearPace? {
    val last = odometer.lastIndex
    val start = odometer.indices.lastOrNull { odometer[it].date <= odometer[last].date.minusDays(365) } ?: 0
    val between = ChronoUnit.DAYS.between(odometer[start].date, odometer[last].date)
    val km = driven[last] - driven[start]
    val since = maxOf(from, to.minusDays(364))
    val days = ChronoUnit.DAYS.between(since, to) + 1
    if (between < ENOUGH_DAYS || days < ENOUGH_DAYS || km < ENOUGH_KM_AHEAD) return null
    val (policies, others) = running.filter { it.date >= since }.partition { it.mainId == BuiltInCategories.INSURANCE }
    // Ubezpieczenie i przegląd są raz w roku, więc krótsza historia już je ma
    return YearPace(km * DAYS_IN_YEAR / between, policies.sumOf { it.amountGr } + others.sumOf { it.amountGr } * 365.0 / days, wholeYear = days >= 365)
}
