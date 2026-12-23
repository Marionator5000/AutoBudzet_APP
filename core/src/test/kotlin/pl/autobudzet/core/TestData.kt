package pl.autobudzet.core

import java.time.LocalDate

/** Zmyślone wpisy do testów. */
fun day(text: String): LocalDate = LocalDate.parse("2026-$text")

fun refuel(
    id: Long, date: String, km: Int, litres: Double = 40.0, amount: Long = 25000,
    full: Boolean = true, missed: Boolean = false, fuel: FuelType = FuelType.BENZYNA,
) = Refuel(
    id = id, carId = 1, date = day(date), odometerKm = km, amountGr = amount, priceMilli = 6000,
    volumeMl = Math.round(litres * 1000), fuel = fuel, station = null, full = full, missedPrevious = missed,
)

fun expense(id: Long, date: String, amount: Long = 3500, category: Long = 1, km: Int? = null, description: String? = null) =
    Expense(id = id, carId = 1, date = day(date), odometerKm = km, amountGr = amount, categoryId = category, description = description)

fun service(id: Long, date: String, km: Int, vararg items: Pair<String, Long>) =
    Service(id = id, carId = 1, date = day(date), odometerKm = km, workshop = null, items = items.map { ServiceItem(it.first, it.second) })
