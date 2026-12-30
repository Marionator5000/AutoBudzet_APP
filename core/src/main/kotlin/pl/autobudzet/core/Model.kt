package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime

/** Odczyt licznika. */
data class Reading(val km: Int, val date: LocalDate)

/**
 * Od kiedy auta już nie ma i czy jego raty są dalej spłacane; jeśli nie, plan rat zostaje, ale nowe nie dochodzą.
 * [saleGr] jest puste, gdy auta nie sprzedano, tylko na przykład oddano. [km] to przebieg z tego dnia.
 */
data class Former(val since: LocalDate, val repaying: Boolean = false, val saleGr: Long? = null, val km: Int? = null)

/** Do którego dnia dochodzą raty: gdy auta już nie ma i nikt go nie spłaca, następne nie dochodzą. */
fun Car.installmentsUntil(today: LocalDate): LocalDate = former?.takeIf { !it.repaying }?.let { minOf(it.since, today) } ?: today

/** Za ile i kiedy kupiono auto. */
data class Bought(val priceGr: Long, val date: LocalDate)

/** Za ile można auto sprzedać i kiedy właściciel tak je wycenił. */
data class Worth(val priceGr: Long, val date: LocalDate)

enum class FuelType(val label: String) { BENZYNA("Benzyna"), DIESEL("Diesel"), LPG("LPG") }

data class Car(
    val id: Long,
    val name: String,
    val fuel: FuelType,
    val startOdometerKm: Int,
    val make: String? = null,
    val model: String? = null,
    val year: Int? = null,
    val plate: String? = null,
    val vin: String? = null,
    val tankMl: Long? = null,
    /** Stały numer, ten sam w telefonie i w kopiach. [id] może być na każdym telefonie inne. */
    val uid: String = FIRST,
    /** Przebieg podany przy dodawaniu auta; liczy się, dopóki nie ma nowszego wpisu. */
    val now: Reading? = null,
    val bought: Bought? = null,
    /** Wypełnione przy dawnym aucie, na przykład sprzedanym. Historia i statystyki zostają, a przypomnienia ustają. */
    val former: Former? = null,
    val worth: Worth? = null,
) {
    companion object {
        /** Auto sprzed obsługi kilku aut: ma je baza po aktualizacji i każda starsza kopia. Nowe auta dostają numer losowy. */
        const val FIRST = "auto-1"
    }
}

/** [parentId] jest puste w kategorii głównej, a w podkategorii wskazuje na jej główną. */
data class Category(val id: Long, val name: String, val builtIn: Boolean, val parentId: Long? = null)

/** Wpis w historii. Kwoty są w groszach. */
sealed interface Entry {
    val id: Long
    val carId: Long
    val date: LocalDate
    val odometerKm: Int?
    val amountGr: Long

    /** Z dokładnością do minuty; pusta, gdy jej nie znamy, na przykład przy wpisie wstecz. */
    val time: LocalTime?
}

data class Refuel(
    override val id: Long,
    override val carId: Long,
    override val date: LocalDate,
    override val odometerKm: Int,
    override val amountGr: Long,
    val priceMilli: Long,
    val volumeMl: Long,
    val fuel: FuelType,
    val station: String?,
    val full: Boolean,
    val missedPrevious: Boolean,
    override val time: LocalTime? = null,
) : Entry

/** Jedna rzecz z wydatku. [categoryId] wskazuje podkategorię albo, bez szczegółów, kategorię główną. */
data class ExpenseItem(val categoryId: Long, val amountGr: Long, val description: String? = null)

data class Expense(
    override val id: Long,
    override val carId: Long,
    override val date: LocalDate,
    override val odometerKm: Int?,
    val items: List<ExpenseItem>,
    /** Gdzie to było, na przykład warsztat. */
    val place: String? = null,
    override val time: LocalTime? = null,
) : Entry {
    override val amountGr: Long get() = items.sumOf { it.amountGr }
}

/** Kolejność zdarzeń. W obrębie dnia decyduje przebieg, bo wpisy bywają dodawane w innej kolejności, niż powstały. */
val entryOrder: Comparator<Entry> = compareBy<Entry> { it.date }.thenBy { it.odometerKm ?: -1 }.thenBy { it.id }

fun Entry.withTime(time: LocalTime?): Entry = when (this) {
    is Refuel -> copy(time = time)
    is Expense -> copy(time = time)
}
