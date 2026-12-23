package pl.autobudzet.core

import java.time.LocalDate

/** Podpowiedzi z dotychczasowych wpisów, żeby nie wpisywać tego samego po raz kolejny. */
object Frequent {
    // Numery wbudowanych kategorii „Parking” i „Myjnia”
    private val defaultCategories = listOf(2L, 3L)
    private val defaultServiceItems = listOf(
        "Olej", "Filtr oleju", "Filtr powietrza", "Filtr kabinowy", "Robocizna", "Klocki hamulcowe", "Tarcze hamulcowe",
        "Płyn hamulcowy", "Wymiana opon", "Akumulator", "Wycieraczki", "Rozrząd", "Świece",
    )

    /** Kategorie wydatków z ostatnich 12 miesięcy, od najczęstszej. */
    fun categories(entries: List<Entry>, today: LocalDate, limit: Int): List<Long> {
        val recent = entries.filterIsInstance<Expense>().filter { it.date >= today.minusYears(1) }
        return byUse(recent.map { it.categoryId to it.date }).ifEmpty { defaultCategories }.take(limit)
    }

    /** Najpierw pozycje używane w historii, potem gotowa lista. */
    fun serviceItems(entries: List<Entry>): List<String> {
        val used = entries.filterIsInstance<Service>().flatMap { service -> service.items.map { it.name.trim() to service.date } }
        return (mostUsed(used) + defaultServiceItems).distinctBy { it.lowercase() }
    }

    fun descriptions(entries: List<Entry>, categoryId: Long): List<String> =
        mostUsed(entries.filterIsInstance<Expense>().filter { it.categoryId == categoryId }.mapNotNull { e -> e.description?.let { it to e.date } })

    /** Liczy bez względu na wielkość liter, a pokazuje zapis użyty ostatnio. */
    private fun mostUsed(uses: List<Pair<String, LocalDate>>): List<String> {
        val latest = uses.sortedBy { it.second }.associate { (name, _) -> name.lowercase() to name }
        return byUse(uses.map { it.first.lowercase() to it.second }).map(latest::getValue)
    }

    private fun <T> byUse(uses: List<Pair<T, LocalDate>>): List<T> =
        uses.groupBy({ it.first }, { it.second }).entries
            .sortedWith(compareByDescending<Map.Entry<T, List<LocalDate>>> { it.value.size }.thenByDescending { it.value.max() })
            .map { it.key }
}
