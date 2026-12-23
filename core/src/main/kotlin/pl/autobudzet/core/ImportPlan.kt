package pl.autobudzet.core

/** Co zrobi import: [similar] to te z [add], które mogą być powtórzeniem wpisanym w aplikacji trochę inaczej. */
data class ImportPlan(val add: List<CsvRow>, val skipped: List<CsvRow>, val similar: List<CsvRow>)

/**
 * Pomija wiersze, które aplikacja już ma: ten sam rodzaj, data, kwota, przebieg i kategoria. Liczy powtórzenia, więc dwie
 * jednakowe myjnie jednego dnia zostają dwoma wpisami, a ponowny import nie dodaje trzeciej.
 */
fun planImport(rows: List<CsvRow>, existing: List<Entry>, categories: List<Category>): ImportPlan {
    val names = categories.associate { it.id to it.name }
    val left = existing.map { CsvRow(it, (it as? Expense)?.let { expense -> names[expense.categoryId] }) }.toMutableList()
    val (skipped, add) = rows.partition { row ->
        val same = left.indexOfFirst { it.isSameAs(row) }
        if (same >= 0) left.removeAt(same)
        same >= 0
    }
    return ImportPlan(add, skipped, add.filter { row -> left.any { it.isSimilarTo(row) } })
}

private fun CsvRow.isSimilarTo(other: CsvRow) =
    entry.javaClass == other.entry.javaClass && entry.date == other.entry.date && entry.amountGr == other.entry.amountGr

private fun CsvRow.isSameAs(other: CsvRow) =
    isSimilarTo(other) && entry.odometerKm == other.entry.odometerKm && categoryName.equals(other.categoryName, ignoreCase = true)
