package pl.autobudzet.core

import java.time.LocalTime

/**
 * Co zrobi import. [similar] to te z [add], które mogą być powtórzeniem wpisanym w aplikacji trochę inaczej.
 * [times] to godziny z pliku dla wpisów, które aplikacja już ma, ale bez godziny; kluczem jest numer wpisu.
 * [newCategories] mają tymczasowe, ujemne numery, na które wskazują pozycje z [add].
 */
data class ImportPlan(
    val add: List<Entry>,
    val skipped: List<Entry>,
    val similar: List<Entry>,
    val times: Map<Long, LocalTime> = emptyMap(),
    val newCategories: List<Category> = emptyList(),
)

/**
 * Pomija wiersze, które aplikacja już ma: to samo auto, ten sam rodzaj, data, kwota i przebieg, a godzina i opis takie same albo nieznane.
 * Kategoria mogła się w międzyczasie zmienić na dokładniejszą, więc przeszkadza tylko wtedy, gdy obie są jednoznaczne i różne.
 * Liczy powtórzenia, więc dwie jednakowe myjnie jednego dnia zostają dwoma wpisami, a ponowny import nie dodaje trzeciej.
 */
fun planImport(rows: List<CsvRow>, existing: List<Entry>, categories: List<Category>): ImportPlan {
    val names = CategoryNames(categories)
    val read = rows.map { row ->
        val entry = row.entry
        if (entry is Expense) entry.copy(items = entry.items.zip(row.paths, names::place)) else entry
    }
    val all = categories + names.added
    val left = existing.toMutableList()
    val known = mutableMapOf<Int, Entry>()
    // Od najdokładniejszych par, żeby ogólny wpis nie zabrał wiersza należącego do innego
    for (likeness in Likeness.entries) for (sameTime in listOf(true, false)) {
        read.forEachIndexed { i, entry ->
            if (i in known) return@forEachIndexed
            val match = left.indexOfFirst {
                it.isSameAs(entry, likeness, all) && if (sameTime) it.time == entry.time else it.time == null || entry.time == null
            }
            if (match >= 0) known[i] = left.removeAt(match)
        }
    }
    val add = read.filterIndexed { i, _ -> i !in known }
    val used = add.filterIsInstance<Expense>().flatMap { entry -> entry.items.map { it.categoryId } }.toSet()
    return ImportPlan(
        add = add,
        skipped = read.filterIndexed { i, _ -> i in known },
        similar = add.filter { entry -> left.any { it.isSimilarTo(entry) } },
        times = known.mapNotNull { (i, entry) -> read[i].time?.takeIf { entry.time == null }?.let { entry.id to it } }.toMap(),
        newCategories = names.added.filter { it.id in used },
    )
}

private fun Entry.isSimilarTo(other: Entry) = javaClass == other.javaClass && carId == other.carId && date == other.date && amountGr == other.amountGr

/** Jak bardzo muszą się zgadzać pozycje: wszystko, kategoria główna albo tylko to, że nic się nie wyklucza. */
private enum class Likeness { EXACT, SAME_MAIN, POSSIBLE }

private fun Entry.isSameAs(other: Entry, likeness: Likeness, categories: List<Category>): Boolean {
    if (!isSimilarTo(other) || odometerKm != other.odometerKm) return false
    if (this !is Expense || other !is Expense) return true
    if (items.size != other.items.size) return likeness == Likeness.POSSIBLE
    return items.zip(other.items).all { (a, b) ->
        when (likeness) {
            Likeness.EXACT -> a.categoryId == b.categoryId && a.description == b.description
            Likeness.SAME_MAIN -> mainId(a.categoryId, categories) == mainId(b.categoryId, categories) && !textsDiffer(a.compared, b.compared)
            Likeness.POSSIBLE -> !categoriesDiffer(a.categoryId, b.categoryId, categories) && !textsDiffer(a.compared, b.compared)
        }
    }
}

/** Zakres ubezpieczenia można doprecyzować tak samo jak kategorię, więc przy porównaniu liczy się tylko dopisek. */
private val ExpenseItem.compared: String? get() = if (categoryId == BuiltInCategories.POLICY) Policy.of(description).note.ifEmpty { null } else description

/** Opis mógł zostać uzupełniony o nazwę dawnej kategorii, więc wystarczy, że jeden zawiera się w drugim. */
private fun textsDiffer(a: String?, b: String?) = a != null && b != null && !a.contains(b, ignoreCase = true) && !b.contains(a, ignoreCase = true)

private fun categoriesDiffer(a: Long, b: Long, categories: List<Category>): Boolean {
    fun clear(id: Long) = categories.find { it.id == id }?.parentId.let { it != null && it != BuiltInCategories.OTHER }
    return clear(a) && clear(b) && mainId(a, categories) != mainId(b, categories)
}

/** Zamienia nazwy z pliku na numery. Nieznana nazwa zostaje nową podkategorią. */
private class CategoryNames(private val categories: List<Category>) {
    val added = mutableListOf<Category>()

    fun place(item: ExpenseItem, path: CategoryPath): ExpenseItem {
        val main = categories.find { it.parentId == null && it.name.equals(path.main, ignoreCase = true) }
        // Dawny plik: sama nazwa ubezpieczenia sprzed podziału na dwa poziomy albo jedna z pięciu podkategorii sprzed wersji 0.018
        val old = (if (main == null && path.sub == null) path.main else path.sub?.takeIf { main?.id == BuiltInCategories.INSURANCE })?.let(OldInsurance::idOf)
        return if (old != null) OldInsurance.upgrade(item.copy(categoryId = old)) else item.copy(categoryId = idOf(path, main))
    }

    private fun idOf(path: CategoryPath, main: Category?): Long {
        if (path.sub != null) return sub(path.sub, main?.id ?: BuiltInCategories.OTHER)
        return main?.id ?: LegacyCategories.byName[path.main.lowercase()]
            ?: categories.find { it.parentId != null && it.name.equals(path.main, ignoreCase = true) }?.id
            ?: sub(path.main, BuiltInCategories.OTHER)
    }

    private fun sub(name: String, parentId: Long): Long {
        val known = (categories + added).find { it.parentId == parentId && it.name.equals(name, ignoreCase = true) }
        return (known ?: Category(-1L - added.size, name, false, parentId).also { added += it }).id
    }
}
