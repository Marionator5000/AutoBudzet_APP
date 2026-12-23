package pl.autobudzet.core

import java.time.YearMonth

data class HistoryRow(val entry: Entry, val title: String, val mlPer100Km: Long?)

data class HistoryMonth(val month: YearMonth, val totalGr: Long, val rows: List<HistoryRow>)

object History {
    /** Miesiące i wpisy od najnowszych. */
    fun build(entries: List<Entry>, categories: List<Category>): List<HistoryMonth> {
        val names = categories.associate { it.id to it.name }
        val consumption = FuelType.entries.flatMap { Consumption.segments(entries, it) }.associate { it.endEntryId to it.mlPer100Km }
        return entries.sortedWith(entryOrder.reversed())
            .groupBy { YearMonth.from(it.date) }
            .map { (month, inMonth) ->
                HistoryMonth(month, inMonth.sumOf { it.amountGr }, inMonth.map { HistoryRow(it, title(it, names), consumption[it.id]) })
            }
    }

    private fun title(entry: Entry, categories: Map<Long, String>): String = when (entry) {
        is Refuel -> "Tankowanie"
        is Expense -> categories[entry.categoryId] ?: "Wydatek"
        is Service -> serviceTitle(entry.items.map { it.name })
    }

    private fun serviceTitle(items: List<String>): String {
        val names = items.mapIndexed { i, name -> if (i == 0) name else lowerFirst(name) }
        return when (names.size) {
            0 -> "Serwis"
            1 -> names[0]
            2 -> "${names[0]} i ${names[1]}"
            3 -> "${names[0]}, ${names[1]} i ${names[2]}"
            else -> "${names[0]}, ${names[1]} i ${others(names.size - 2)}"
        }
    }

    private fun others(n: Int): String = if (n % 10 in 2..4 && n % 100 !in 12..14) "$n inne" else "$n innych"

    /** „Filtr” na „filtr”, ale skróty takie jak „VIN” zostają. */
    private fun lowerFirst(name: String): String =
        if (name.length > 1 && name[1].isLowerCase()) name.replaceFirstChar { it.lowercase() } else name
}
