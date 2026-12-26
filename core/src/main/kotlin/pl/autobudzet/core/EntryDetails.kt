package pl.autobudzet.core

import java.time.LocalDate

/**
 * Tankowanie w podglądzie. [km] to odległość od poprzedniego tankowania, a [mlPer100Km] i [grPerKm] dotyczą całego odcinka od pełnego baku do pełnego.
 * Puste, gdy nie ma z czego policzyć.
 */
data class RefuelDetails(val km: Int?, val mlPer100Km: Long?, val grPerKm: Long?)

fun Refuel.details(entries: List<Entry>): RefuelDetails {
    val refuels = entries.filterIsInstance<Refuel>().filter { it.fuel == fuel }.sortedWith(entryOrder)
    val at = refuels.indexOfFirst { it.id == id }
    val driven = refuels.getOrNull(at - 1)?.let { odometerKm - it.odometerKm }?.takeIf { it > 0 && !missedPrevious }
    val segment = Consumption.segments(entries, fuel).find { it.endEntryId == id }
    val grPerKm = segment?.let {
        val start = (at - 1 downTo 0).first { i -> refuels[i].full }
        (refuels.subList(start + 1, at + 1).sumOf { refuel -> refuel.amountGr } + it.km / 2) / it.km
    }
    return RefuelDetails(driven, segment?.mlPer100Km, grPerKm)
}

/** Jaką częścią baku jest [volumeMl]. */
fun tankPercent(volumeMl: Long, tankMl: Long): Int = ((volumeMl * 100 + tankMl / 2) / tankMl).toInt()

/**
 * Rata w podglądzie. [creditGr] i [interestGr] są puste, gdy raty nie podzielono, [leftGr], gdy nie znamy kwoty kredytu. [km] liczy się od ostatniej
 * wcześniejszej raty z przebiegiem, a [kmSince] to jej dzień, gdy nie jest to rata tuż przed tą.
 */
data class InstallmentDetails(val creditGr: Long?, val interestGr: Long?, val leftGr: Long?, val km: Int?, val kmSince: LocalDate? = null)

/** Sama rata albo wcześniejsza spłata, bez niczego więcej. */
val Expense.isLoanPayment: Boolean get() = items.isNotEmpty() && items.all { it.isInstallment }

fun Expense.installmentDetails(entries: List<Entry>, loan: Loan?): InstallmentDetails {
    val earlier = entries.filterIsInstance<Expense>().filter { entry -> entry.items.any { it.isInstallment } }.sortedWith(entryOrder).takeWhile { it.id != id }
    val interest = items.filter { it.categoryId == BuiltInCategories.INTEREST }.takeIf { it.isNotEmpty() }?.sumOf { it.amountGr }
    val left = loan?.credit?.takeIf { date >= it.from }?.let { credit -> (earlier.filter { it.date >= credit.from } + this).fold(credit.amountGr) { left, entry -> entry.leftAfter(left) } }
    val reading = earlier.lastOrNull { it.odometerKm != null }
    val km = odometerKm?.let { now -> reading?.let { now - it.odometerKm!! } }?.takeIf { it > 0 }
    return InstallmentDetails(interest?.let { installmentGr - it }, interest, left, km, reading?.date?.takeIf { km != null && reading != earlier.last() })
}

/** [note] to opis obok nazwy podkategorii. */
data class ItemLine(val name: String, val note: String?, val amountGr: Long)

/** Pozycje wydatku z jednej kategorii głównej [mainId]. */
data class ItemGroup(val title: String, val lines: List<ItemLine>, val mainId: Long?)

fun Expense.groups(categories: List<Category>): List<ItemGroup> {
    val byId = categories.associateBy { it.id }
    return items.groupBy { item -> byId[item.categoryId]?.let { it.parentId ?: it.id } }.map { (main, items) ->
        ItemGroup(byId[main]?.name ?: "Wydatek", items.map { line(it, byId[it.categoryId]) }, main)
    }
}

private fun line(item: ExpenseItem, category: Category?): ItemLine {
    if (item.categoryId == BuiltInCategories.POLICY) {
        val policy = Policy.of(item.description)
        return ItemLine(listOfNotNull(category?.name, Policy(policy.covers).text).joinToString(" "), policy.note.ifEmpty { null }, item.amountGr)
    }
    ServiceJobs.nameOf(item)?.let { return ItemLine(it, null, item.amountGr) }
    if (category?.parentId != null) return ItemLine(category.name, item.description, item.amountGr)
    return ItemLine(item.description ?: category?.name ?: "Wydatek", null, item.amountGr)
}
