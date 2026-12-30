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

/** Ile auto kosztowało albo ile na nie wydano od zakupu do tego dnia: [carGr] na samo auto, a [runningGr] na jazdę. */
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
 * [runningFrom] jest wtedy, gdy koszty jazdy zapisywano dopiero długo po zakupie: jazda liczy się od tego dnia, a samo auto od zakupu.
 * [startDoubt]: od [startKm] z dnia zakupu przez długi czas nic nie przybyło, więc to pewnie przebieg z innego dnia.
 * [wholeYear]: prognoza [later] opiera się na całym ostatnim roku, a nie na krótszej historii.
 * [now] to koszt z całą ceną auta, prowizją, podatkiem i zapłaconymi odsetkami, a [spent] tylko pieniądze, które już wyszły: bez [owedGr], czyli długu do spłaty.
 */
data class CarLife(
    val from: LocalDate, val to: LocalDate, val km: Int?, val priceKnown: Boolean, val now: Spent, val perKm: List<KmCost>, val shortened: Boolean,
    val later: List<LaterCost>, val wholeYear: Boolean, val years: List<YearCost>, val spent: List<Spent>, val loss: Loss?,
    val owedGr: Long = 0, val runningFrom: LocalDate? = null, val startKm: Int = 0, val startDoubt: Boolean = false,
) {
    val spentNow: Spent get() = spent.last()
    val nowPerKm: KmCost? get() = perKm.lastOrNull()

    /** Oba puste przed upływem miesiąca. */
    val perMonthGr: Long? get() = perDay()?.let { (it * DAYS_IN_MONTH).roundToLong() }
    val perDayGr: Long? get() = perDay()?.roundToLong()

    private fun perDay(): Double? {
        val (all, driving) = daysTo(from, to) to daysTo(runningFrom ?: from, to)
        return if (driving < MONTH_DAYS) null else now.carGr.toDouble() / all + now.runningGr.toDouble() / driving
    }
}

/** Ile dni, razem z pierwszym i ostatnim. */
private fun daysTo(from: LocalDate, to: LocalDate) = ChronoUnit.DAYS.between(from, to) + 1

private const val MONTH_DAYS = 30
private const val DAYS_IN_YEAR = 365.25
private const val DAYS_IN_MONTH = DAYS_IN_YEAR / 12

/** Przy krótszej jeździe koszt kilometra mówiłby tylko o tym, że auto stało. */
private const val ENOUGH_KM = 100

/** Tyle dni i kilometrów trzeba, żeby z nich przewidywać następne lata. */
private const val ENOUGH_DAYS = 90
private const val ENOUGH_KM_AHEAD = 500

/** Gdy przed pierwszym zapisanym kosztem minęło tyle dni i kilometrów, wcześniejszych kosztów po prostu nikt nie zapisał. */
private const val LATE_DAYS = 60
private const val LATE_KM = 1000

/** Tak długo bez kilometra dziennie auto zwykle nie stoi. */
private const val DOUBT_DAYS = 180

/** Druga taka sama opłata po tylu dniach to już następny rok. */
private const val RENEWED_DAYS = 330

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
    val bank = Bank(price, purchase, loan, entries)
    fun cost(date: LocalDate, until: LocalDate = date) = Spent(date, if (price == null) 0 else price + bank.extra(until), running.until(until))
    fun spent(date: LocalDate, until: LocalDate = date) = Spent(date, if (price == null) 0 else bank.paid(until), running.until(until))
    val now = cost(to, today)

    // Z datą zakupu pierwszy odczyt to przebieg początkowy, a bez niej nie wiadomo, z którego jest dnia i co wtedy wydano. Spadek to nowy licznik.
    val odometer = listOfNotNull(car.bought?.let { Reading(car.startOdometerKm, from) }) + readings(car, entries) + listOfNotNull(car.former?.km?.let { Reading(it, to) })
    val driven = odometer.zipWithNext { a, b -> (b.km - a.km).coerceAtLeast(0) }.runningFold(0, Int::plus)
    val km = driven.last().takeIf { it >= ENOUGH_KM }
    val firstCost = running.firstOrNull()?.date
    val first = if (car.bought == null || firstCost == null) 0 else odometer.indexOfLast { it.date <= firstCost }.coerceAtLeast(0)
    val runningFrom = firstCost?.takeIf { driven[first] >= LATE_KM && daysTo(from, it) >= LATE_DAYS }
    /** Kilometry, na których zapisywano koszty jazdy. */
    fun recorded(driven: Int, start: Int) = if (runningFrom == null) driven else driven - start
    fun perKm(spent: Spent, km: Int): KmCost? {
        val recorded = recorded(km, driven[first])
        return when {
            km < ENOUGH_KM || recorded < ENOUGH_KM -> null
            recorded == km -> KmCost(spent.date, (spent.totalGr + km / 2) / km, (spent.runningGr + km / 2) / km)
            else -> KmCost(spent.date, (spent.carGr.toDouble() / km + spent.runningGr.toDouble() / recorded).roundToLong(), (spent.runningGr.toDouble() / recorded).roundToLong())
        }
    }
    val last = perKm(now, driven.last())
    val points = if (last == null) emptyList() else odometer.indices.drop(1).groupBy { YearMonth.from(odometer[it].date) }.filterKeys { it < YearMonth.from(to) }.values
        .map { it.last() }.mapNotNull { perKm(cost(odometer[it].date), driven[it]) }.sortedBy { it.date } + last
    val shown = points.dropWhile { it.totalGr > points.last().totalGr * TIMES_NOW }

    val worth = car.former?.let { former -> former.saleGr?.let { Worth(it, former.since) } } ?: car.worth.takeIf { car.former == null }
    val pace = if (car.former != null || last == null || price == null) null else pace(odometer, driven, running, runningFrom?.plusDays(1) ?: from, to)
    val firstYear = minOf(from, costs.firstOrNull()?.date ?: from).year
    return CarLife(
        from, to, km, price != null, now, shown, shortened = shown.size < points.size,
        later = if (pace == null) emptyList() else AHEAD.map { years ->
            val carGr = now.carGr + bank.future(to.plusYears(years.toLong()))
            val odometerKm = ((lastKm(car, entries) + pace.km * years) / 100).roundToInt() * 100
            LaterCost(years, odometerKm, (carGr / (km!! + pace.km * years) + (now.runningGr + pace.costGr * years) / (recorded(km, driven[first]) + pace.km * years)).roundToLong())
        },
        wholeYear = pace?.wholeYear ?: false,
        years = (maxOf(to.year, costs.lastOrNull()?.date?.year ?: to.year) downTo firstYear).map { year ->
            val gr = running.filter { it.date.year == year }.sumOf { it.amountGr }
            val inYear = Statistics.driven(entries, Period.year(year))
            YearCost(year, inYear, gr, inYear?.let { (gr + it / 2) / it })
        }.filter { it.km != null || it.runningGr > 0 },
        spent = (listOf(from) + generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it < YearMonth.from(to) }.map { it.atEndOfMonth() }).distinct().filter { it < to }.map { spent(it) } + spent(to, today),
        loss = if (worth == null || price == null) null else {
            val lossGr = price - worth.priceGr
            Loss(
                worth, sold = car.former != null, lossGr, daysTo(from, worth.date).takeIf { it >= MONTH_DAYS }?.let { (lossGr * DAYS_IN_MONTH / it).roundToLong() },
                // Po sprzedaży to samo mówi ekran „Ile kosztowało auto”
                if (car.former != null) carCost(car, entries, categories, loan)?.perKmGr
                else last?.let { ((now.carGr - worth.priceGr).toDouble() / km!! + now.runningGr.toDouble() / recorded(km, driven[first])).roundToLong() },
            )
        },
        owedGr = if (price == null) 0 else bank.leftGr, runningFrom = runningFrom, startKm = car.startOdometerKm,
        startDoubt = car.bought != null && odometer.size > 1 && daysTo(from, odometer[1].date).let { it >= DOUBT_DAYS && driven[1] < it },
    )
}

/** Wpłaty, z których składa się sama cena auta; reszta „Zakupu i finansowania” to dodatkowe koszty. */
private val IN_PRICE = setOf(BuiltInCategories.PURCHASE, BuiltInCategories.CAR_PRICE, BuiltInCategories.OWN_PAYMENT, BuiltInCategories.INSTALLMENT)

/** Co trzeba dodać do ceny auta: prowizja, podatek, zapłacone odsetki i to, co z kredytem wychodzi ponad cenę. */
private class Bank(price: Long?, purchase: List<Statistics.Cost>, private val loan: Loan?, private val entries: List<Entry>) {
    private val fees = purchase.filter { it.categoryId !in IN_PRICE }
    private val payments = purchase.filter { it.categoryId in IN_PRICE }
    private val installments = purchase.filter { it.categoryId == BuiltInCategories.INSTALLMENT }

    /** Ile jeszcze jest do spłaty, tak samo jak na ekranie rat. */
    val leftGr = loan?.repaid(entries)?.leftGr ?: loan?.leftGr ?: 0

    /** Wpłaty z historii i dług; brakujące do ceny musiało być zapłacone przy zakupie. */
    private val whole = maxOf(price ?: 0, payments.sumOf { it.amountGr } + leftGr)

    /** Kredyt większy niż cena bez wkładu, na przykład z doliczonym ubezpieczeniem. */
    private val over = if (price == null) 0 else whole - price

    /** Raty bez podziału mają w sobie odsetki, więc nadwyżka przybywa z każdą ratą. */
    private val inInstallments = if (loan == null || loan.credit != null) 0 else installments.sumOf { it.amountGr } + loan.leftGr

    private fun share(paidGr: Long) = if (inInstallments > 0) (over.toDouble() * paidGr / inInstallments).roundToLong() else over

    fun extra(until: LocalDate) = fees.until(until) + share(installments.until(until))

    /** Pieniądze, które wyszły do dnia [until]: bez długu i bez wpłat, które były dopiero później. */
    fun paid(until: LocalDate) = whole - leftGr - payments.filter { it.date > until }.sumOf { it.amountGr } + fees.until(until)

    /** Odsetki, które dojdą do dnia [until]. */
    fun future(until: LocalDate): Long {
        if (loan == null) return 0
        if (inInstallments == 0L) return loan.schedule(entries).filter { !it.paid && it.date <= until }.sumOf { it.interestGr }
        return share(loan.amountGr * (loan.added + 1..loan.count).count { loan.dateOf(it) <= until })
    }
}

private fun List<Statistics.Cost>.until(date: LocalDate) = takeWhile { it.date <= date }.sumOf { it.amountGr }

/** Ile kilometrów i ile kosztów jazdy przypada na rok. */
private class YearPace(val km: Double, val costGr: Double, val wholeYear: Boolean)

/** Z ostatnich dwunastu miesięcy, a gdy historia jest krótsza, z tego, co jest. [from] to początek zapisywania kosztów; pierwsze tankowanie jest za kilometry sprzed niego. */
private fun pace(odometer: List<Reading>, driven: List<Int>, running: List<Statistics.Cost>, from: LocalDate, to: LocalDate): YearPace? {
    val last = odometer.lastIndex
    val start = odometer.indices.lastOrNull { odometer[it].date <= odometer[last].date.minusDays(365) } ?: 0
    val between = ChronoUnit.DAYS.between(odometer[start].date, odometer[last].date)
    val km = driven[last] - driven[start]
    val since = maxOf(from, to.minusDays(364))
    val days = daysTo(since, to)
    if (between < ENOUGH_DAYS || days < ENOUGH_DAYS || km < ENOUGH_KM_AHEAD) return null
    val (policies, others) = running.filter { it.date >= since }.partition { it.mainId == BuiltInCategories.INSURANCE }
    // Ubezpieczenie i przegląd są raz w roku, więc krótsza historia już je ma, a odnowione kilka dni wcześniej nie liczą się podwójnie
    val once = policies.filter { one -> policies.none { it.categoryId == one.categoryId && ChronoUnit.DAYS.between(one.date, it.date) >= RENEWED_DAYS } }
    return YearPace(km * DAYS_IN_YEAR / between, once.sumOf { it.amountGr } + others.sumOf { it.amountGr } * 365.0 / days, wholeYear = days >= 365)
}
