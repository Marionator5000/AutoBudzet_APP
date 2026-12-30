package pl.autobudzet.core

import java.time.YearMonth
import kotlin.math.roundToInt

/** [categoryId] i [mainId] to kategoria pierwszej pozycji, dla ikony. */
data class HistoryRow(val entry: Entry, val title: String, val mlPer100Km: Long?, val categoryId: Long? = null, val mainId: Long? = null)

/** [km] jest puste, gdy nie ma z czego ich policzyć, a [previousGr], gdy miesiąc wcześniej nie było wpisów. */
data class HistoryMonth(val month: YearMonth, val totalGr: Long, val rows: List<HistoryRow>, val km: Int? = null, val previousGr: Long? = null)

/** [purchaseGr] to część [totalGr] wydana na zakup auta, czyli to, czego statystyki zwykle nie liczą. */
data class HistoryYear(val year: Int, val totalGr: Long, val km: Int?, val previousGr: Long?, val purchaseGr: Long = 0)

private const val MANY_TIMES = 10

/** „15% mniej niż w listopadzie”; [period] to na przykład „w listopadzie”. Null, gdy nie ma z czym porównać. */
fun compared(totalGr: Long, previousGr: Long?, period: String): String? {
    if (previousGr == null || previousGr <= 0) return null
    if (totalGr > previousGr * MANY_TIMES) return "ponad $MANY_TIMES razy więcej niż $period"
    val percent = ((totalGr - previousGr) * 100.0 / previousGr).roundToInt().coerceAtLeast(if (totalGr > 0) -99 else -100)
    return when {
        totalGr == previousGr -> "tyle samo co $period"
        percent == 0 -> "prawie tyle samo co $period"
        percent > 0 -> "$percent% więcej niż $period"
        else -> "${-percent}% mniej niż $period"
    }
}

object History {
    /** Miesiące i wpisy od najnowszych; przy ratach z [loan] widać obecną liczbę rat. */
    fun build(entries: List<Entry>, categories: List<Category>, loan: Loan? = null): List<HistoryMonth> {
        val names = categories.associateBy { it.id }
        val consumption = FuelType.entries.flatMap { Consumption.segments(entries, it) }.associate { it.endEntryId to it.mlPer100Km }
        val installments = loan?.withCurrentCount(entries).orEmpty()
        val months = newestFirst(entries).groupBy { YearMonth.from(it.date) }
        return months.map { (month, inMonth) ->
            HistoryMonth(
                month, inMonth.sumOf { it.amountGr }, inMonth.map { row(it, installments[it.id] ?: it, names, consumption[it.id]) },
                km = Statistics.driven(entries, Period.month(month)), previousGr = months[month.minusMonths(1)]?.sumOf { it.amountGr },
            )
        }
    }

    /** Dzień, w którym każdy wpis ma godzinę, układa się według godzin; inaczej nie da się ich porównać i decyduje przebieg. */
    private fun newestFirst(entries: List<Entry>): List<Entry> =
        entries.sortedWith(entryOrder.reversed()).groupBy { it.date }.values.flatMap { day -> if (day.all { it.time != null }) day.sortedByDescending { it.time } else day }

    /** Lata z wpisami, od najnowszego. */
    fun years(entries: List<Entry>, categories: List<Category>): List<HistoryYear> {
        val purchase = categories.filter { (it.parentId ?: it.id) == BuiltInCategories.PURCHASE }.map { it.id }.toSet()
        val bought = entries.filterIsInstance<Expense>().groupBy { it.date.year }.mapValues { (_, inYear) -> inYear.sumOf { entry -> entry.items.sumOf { if (it.categoryId in purchase) it.amountGr else 0 } } }
        val totals = entries.groupBy { it.date.year }.mapValues { (_, inYear) -> inYear.sumOf { it.amountGr } }
        return totals.keys.sortedDescending().map { HistoryYear(it, totals.getValue(it), Statistics.driven(entries, Period.year(it)), totals[it - 1], bought[it] ?: 0) }
    }

    private fun row(entry: Entry, titled: Entry, categories: Map<Long, Category>, mlPer100Km: Long?): HistoryRow {
        val category = when (entry) {
            is Refuel -> BuiltInCategories.FUEL
            is Expense -> entry.items.firstOrNull()?.categoryId
        }
        return HistoryRow(entry, title(titled, categories), mlPer100Km, category, categories[category]?.parentId)
    }

    fun title(entry: Entry, categories: Map<Long, Category>): String = when (entry) {
        is Refuel -> "Tankowanie"
        is Expense -> entry.installment() ?: join(named(entry.items).map { name(it, categories) })
    }

    /** Reszta z sumy na fakturze nie jest rzeczą, którą zrobiono. */
    private fun named(items: List<ExpenseItem>) = items.filterNot { it.description == ServiceJobs.UNDIVIDED }.ifEmpty { items }

    /** Podkategoria, a gdy jej nie wybrano, opis: „Inne” albo „Serwis i naprawy” mówiłyby za mało. */
    private fun name(item: ExpenseItem, categories: Map<Long, Category>): String {
        item.installment()?.let { return it }
        ServiceJobs.nameOf(item)?.let { return it }
        val category = categories[item.categoryId]
        if (item.categoryId == BuiltInCategories.POLICY) {
            return listOfNotNull(category?.name, Policy(Policy.of(item.description).covers).text).joinToString(" ")
        }
        return if (category?.parentId == null && item.description != null) item.description else category?.name ?: "Wydatek"
    }

    private fun join(items: List<String>): String {
        val names = items.mapIndexed { i, name -> if (i == 0) name else lowerFirst(name) }
        return when (names.size) {
            0 -> "Wydatek"
            1 -> names[0]
            2 -> "${names[0]} i ${names[1]}"
            3 -> "${names[0]}, ${names[1]} i ${names[2]}"
            else -> "${names[0]}, ${names[1]} i ${plural(names.size - 2, "inna", "inne", "innych")}"
        }
    }

    /** „Filtr” na „filtr”, ale skróty takie jak „VIN” zostają. */
    private fun lowerFirst(name: String): String =
        if (name.length > 1 && name[1].isLowerCase()) name.replaceFirstChar { it.lowercase() } else name
}
