package pl.autobudzet.core

import java.time.LocalTime

/**
 * Co zrobi import. [similar] to te z [add], które mogą być powtórzeniem wpisanym w aplikacji trochę inaczej.
 * [times] to godziny z pliku dla wpisów, które aplikacja już ma, ale bez godziny; kluczem jest numer wpisu.
 */
data class ImportPlan(
    val add: List<CsvRow>, val skipped: List<CsvRow>, val similar: List<CsvRow>, val times: Map<Long, LocalTime> = emptyMap(),
)

/**
 * Pomija wiersze, które aplikacja już ma: ten sam rodzaj, data, kwota, przebieg i kategoria, a godzina taka sama albo nieznana.
 * Liczy powtórzenia, więc dwie jednakowe myjnie jednego dnia zostają dwoma wpisami, a ponowny import nie dodaje trzeciej.
 */
fun planImport(rows: List<CsvRow>, existing: List<Entry>, categories: List<Category>): ImportPlan {
    val names = categories.associate { it.id to it.name }
    val left = existing.map { CsvRow(it, (it as? Expense)?.let { expense -> names[expense.categoryId] }) }.toMutableList()
    val known = mutableMapOf<Int, Entry>()
    // Najpierw pary o tej samej godzinie, żeby wpis bez godziny nie zabrał wiersza należącego do innego
    for (sameTime in listOf(true, false)) {
        rows.forEachIndexed { i, row ->
            if (i in known) return@forEachIndexed
            val match = left.indexOfFirst { it.isSameAs(row) && if (sameTime) it.entry.time == row.entry.time else it.entry.time == null || row.entry.time == null }
            if (match >= 0) known[i] = left.removeAt(match).entry
        }
    }
    val add = rows.filterIndexed { i, _ -> i !in known }
    val times = known.mapNotNull { (i, entry) -> rows[i].entry.time?.takeIf { entry.time == null }?.let { entry.id to it } }.toMap()
    return ImportPlan(add, rows.filterIndexed { i, _ -> i in known }, add.filter { row -> left.any { it.isSimilarTo(row) } }, times)
}

private fun CsvRow.isSimilarTo(other: CsvRow) =
    entry.javaClass == other.entry.javaClass && entry.date == other.entry.date && entry.amountGr == other.entry.amountGr

private fun CsvRow.isSameAs(other: CsvRow) =
    isSimilarTo(other) && entry.odometerKm == other.entry.odometerKm && categoryName.equals(other.categoryName, ignoreCase = true)
