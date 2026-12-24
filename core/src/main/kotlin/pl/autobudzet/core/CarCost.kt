package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/**
 * Ile naprawdę kosztowało auto, którego już nie ma. [costGr] dzieli się bez reszty na utratę wartości, opłaty, odsetki i jazdę,
 * a zarazem wynika z wydatków: [spentGr] + [missingGr] + [futureGr] minus cena sprzedaży.
 */
data class CarCost(
    val from: LocalDate,
    val to: LocalDate,
    val km: Int?,
    /** Cena zakupu. Bez niej nie wiadomo, ile auto straciło na wartości, więc koszt to same odsetki i jazda. */
    val priceGr: Long?,
    /** Puste, gdy auta nie sprzedano. */
    val saleGr: Long?,
    /** Dług, który przejął ktoś inny; liczy się jak część ceny sprzedaży. */
    val takenOverGr: Long,
    /** Ujemna, gdy auto sprzedano drożej, niż kupiono. */
    val lossGr: Long,
    /** To, co zapłacono za auto ponad cenę, na przykład prowizja. Bez kwoty kredytu są tu też odsetki ([undivided]). */
    val feesGr: Long,
    val undivided: Boolean,
    val interestGr: Long,
    val runningGr: Long,
    /** Kategorie, z których składa się [runningGr]. */
    val running: List<GroupCost>,
    /** Wszystkie wydatki z historii. */
    val spentGr: Long,
    /** Część ceny auta, której nie ma w historii. */
    val missingGr: Long,
    /** Raty, które właściciel jeszcze spłaci, razem z odsetkami. */
    val futureGr: Long,
) {
    val costGr: Long get() = lossGr + feesGr + interestGr + runningGr

    /** Puste przed upływem miesiąca. */
    val perMonthGr: Long? get() = ChronoUnit.DAYS.between(from, to).takeIf { it >= 30 }?.let { (costGr * DAYS_IN_MONTH / it).roundToLong() }
    val perKmGr: Long? get() = km?.let { (costGr.toDouble() / it).roundToLong() }

    private companion object {
        const val DAYS_IN_MONTH = 365.25 / 12
    }
}

/** Null, gdy auto nadal jest w użyciu. */
fun carCost(car: Car, entries: List<Entry>, categories: List<Category>, loan: Loan?): CarCost? {
    val former = car.former ?: return null
    val first = entries.minOfOrNull { it.date }
    val driving = if (first == null) null else Statistics.build(entries, categories, Period(first, entries.maxOf { it.date }), former.since)
    val running = driving?.totalGr ?: 0
    val spent = entries.sumOf { it.amountGr }
    val paidInterest = entries.filterIsInstance<Expense>().flatMap { it.items }.filter { it.categoryId == BuiltInCategories.INTEREST }.sumOf { it.amountGr }
    val paidForCar = spent - running - paidInterest

    val undivided = loan != null && loan.credit == null
    val debt = loan?.repaid(entries)?.leftGr ?: loan?.leftGr ?: 0
    val futureInterest = if (former.repaying) loan?.forecast(entries)?.interestGr ?: 0 else 0
    val common = CarCost(
        car.bought?.date ?: first ?: former.since, former.since, driven(car, entries, former), car.bought?.priceGr, former.saleGr,
        takenOverGr = if (former.repaying) 0 else debt, lossGr = 0, feesGr = 0, undivided, paidInterest + futureInterest, running, driving?.groups.orEmpty(),
        spent, missingGr = 0, futureGr = if (former.repaying) debt + futureInterest else 0,
    )
    val price = car.bought?.priceGr ?: return common
    val missing = (price - paidForCar - debt).coerceAtLeast(0)
    // Kilkadziesiąt złotych to inne zaokrąglenia w banku, a nie brakujący wpis
    val rounding = missing <= price / 100
    return common.copy(
        lossGr = price - (former.saleGr ?: 0) - common.takenOverGr - if (rounding) missing else 0,
        feesGr = (paidForCar + debt - price).coerceAtLeast(0), missingGr = if (rounding) 0 else missing,
    )
}

/** Suma przyrostów licznika od przebiegu początkowego do dnia rozstania. Spadek to nowy licznik. */
private fun driven(car: Car, entries: List<Entry>, former: Former): Int? =
    (listOf(car.startOdometerKm) + readings(car, entries).map { it.km } + listOfNotNull(former.km)).zipWithNext { a, b -> (b - a).coerceAtLeast(0) }.sum().takeIf { it > 0 }
