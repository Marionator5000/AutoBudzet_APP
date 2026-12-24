package pl.autobudzet.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/**
 * Ile naprawdę kosztowało auto, którego już nie ma. [costGr] dzieli się bez reszty na utratę wartości, opłaty, odsetki i jazdę,
 * a zarazem wynika z wydatków: [spentGr] + [missingGr] + [futureGr] + [soldDebtGr] minus cena sprzedaży.
 */
data class CarCost(
    val from: LocalDate,
    val to: LocalDate,
    val km: Int?,
    /** Cena zakupu. Bez niej nie wiadomo, ile auto straciło na wartości, więc koszt to same odsetki i jazda. */
    val priceGr: Long?,
    /** Cała cena sprzedaży, także ta część, za którą kupujący przejął dług. Puste, gdy auta nie sprzedano. */
    val saleGr: Long?,
    /** Dług, którego właściciel już nie spłaca. */
    val takenOverGr: Long,
    /** Ujemna, gdy auto sprzedano drożej, niż kupiono. */
    val lossGr: Long,
    /** Prowizja, PCC i wszystko, co zapłacono za auto ponad cenę. */
    val feesGr: Long,
    /** Raty nie mają podziału na kredyt i odsetki, więc odsetki są w opłatach albo brakuje ich w koszcie. */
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
    /** Przejęty dług, który jest już w cenie sprzedaży. */
    val soldDebtGr: Long get() = if (saleGr != null && priceGr != null) takenOverGr else 0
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
    val items = entries.filterIsInstance<Expense>().flatMap { it.items }
    fun paid(vararg categories: Long) = items.filter { it.categoryId in categories }.sumOf { it.amountGr }
    val paidInterest = paid(BuiltInCategories.INTEREST)
    val fees = paid(BuiltInCategories.COMMISSION, BuiltInCategories.PCC)
    val paidForCar = spent - running - paidInterest - fees

    val undivided = if (loan != null) loan.credit == null else entries.any { it is Expense && !it.isEarly && it.has(BuiltInCategories.INSTALLMENT) && !it.has(BuiltInCategories.INTEREST) }
    val debt = loan?.repaid(entries)?.leftGr ?: loan?.leftGr ?: 0
    val futureInterest = if (former.repaying) loan?.forecast(entries)?.interestGr ?: 0 else 0
    val takenOver = if (former.repaying) 0 else debt
    val interest = paidInterest + futureInterest
    val common = CarCost(
        car.bought?.date ?: first ?: former.since, former.since, driven(car, entries, former), car.bought?.priceGr, former.saleGr,
        takenOver, lossGr = 0, feesGr = 0, undivided, interest, running, driving?.groups.orEmpty(),
        spent, missingGr = 0, futureGr = if (former.repaying) debt + futureInterest else 0,
    )
    val price = car.bought?.priceGr ?: return common
    val missing = (price - paidForCar - debt).coerceAtLeast(0)
    // Bank policzył spłatę trochę taniej, niż wynikało z historii: tyle kosztuje mniej sam kredyt
    val discount = if (missing <= price / ROUNDING) missing else 0
    val cheaperInterest = minOf(discount, interest)
    return common.copy(
        // Bez ceny sprzedaży przejęty dług to jedyne, co właściciel za auto dostał
        lossGr = price - (former.saleGr ?: takenOver) - (discount - cheaperInterest), interestGr = interest - cheaperInterest,
        feesGr = fees + (paidForCar + debt - price).coerceAtLeast(0), missingGr = missing - discount,
    )
}

private const val ROUNDING = 50

private fun Expense.has(category: Long) = items.any { it.categoryId == category }

/** Suma przyrostów licznika od przebiegu początkowego do dnia rozstania. Spadek to nowy licznik. */
private fun driven(car: Car, entries: List<Entry>, former: Former): Int? =
    (listOf(car.startOdometerKm) + readings(car, entries).map { it.km } + listOfNotNull(former.km)).zipWithNext { a, b -> (b - a).coerceAtLeast(0) }.sum().takeIf { it > 0 }
