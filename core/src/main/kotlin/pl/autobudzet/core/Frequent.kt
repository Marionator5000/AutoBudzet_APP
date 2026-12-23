package pl.autobudzet.core

/** Podpowiedzi z dotychczasowych wpisów, żeby nie wpisywać tego samego po raz kolejny. */
object Frequent {
    /** Opisy razem z kategoriami, do podpowiedzi. */
    fun used(entries: List<Entry>): List<UsedCategory> = entries.filterIsInstance<Expense>()
        .flatMap { expense -> expense.items.mapNotNull { item -> item.description?.let { UsedCategory(it, item.categoryId, expense.date) } } }
}
