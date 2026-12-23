package pl.autobudzet.core

import java.time.YearMonth

/** [categoryId] i [mainId] to kategoria pierwszej pozycji, dla ikony. */
data class HistoryRow(val entry: Entry, val title: String, val mlPer100Km: Long?, val categoryId: Long? = null, val mainId: Long? = null)

data class HistoryMonth(val month: YearMonth, val totalGr: Long, val rows: List<HistoryRow>)

object History {
    /** Miesiące i wpisy od najnowszych. */
    fun build(entries: List<Entry>, categories: List<Category>): List<HistoryMonth> {
        val names = categories.associateBy { it.id }
        val consumption = FuelType.entries.flatMap { Consumption.segments(entries, it) }.associate { it.endEntryId to it.mlPer100Km }
        return entries.sortedWith(entryOrder.reversed())
            .groupBy { YearMonth.from(it.date) }
            .map { (month, inMonth) ->
                HistoryMonth(month, inMonth.sumOf { it.amountGr }, inMonth.map { row(it, names, consumption[it.id]) })
            }
    }

    private fun row(entry: Entry, categories: Map<Long, Category>, mlPer100Km: Long?): HistoryRow {
        val category = when (entry) {
            is Refuel -> BuiltInCategories.FUEL
            is Expense -> entry.items.firstOrNull()?.categoryId
        }
        return HistoryRow(entry, title(entry, categories), mlPer100Km, category, categories[category]?.parentId)
    }

    fun title(entry: Entry, categories: Map<Long, Category>): String = when (entry) {
        is Refuel -> "Tankowanie"
        is Expense -> join(entry.items.map { name(it, categories) })
    }

    /** Podkategoria, a gdy jej nie wybrano, opis: „Inne” albo „Serwis i naprawy” mówiłyby za mało. */
    private fun name(item: ExpenseItem, categories: Map<Long, Category>): String {
        val category = categories[item.categoryId]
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
