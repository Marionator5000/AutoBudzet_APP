package pl.autobudzet.core

/** Propozycja dokładniejszej kategorii dla jednej pozycji wydatku. [sure] znaczy, że pasuje tylko jedna. */
data class CategoryChange(val entry: Expense, val index: Int, val categoryId: Long, val sure: Boolean) {
    val item: ExpenseItem get() = entry.items[index]
}

/**
 * Szuka pozycji bez podkategorii albo w „Inne” i proponuje im miejsce na podstawie opisu lub nazwy dawnej własnej kategorii.
 * Pozycje, dla których nie ma lepszego miejsca, pomija.
 */
fun reviewCategories(entries: List<Entry>, categories: List<Category>): List<CategoryChange> {
    val byId = categories.associateBy { it.id }
    fun isVague(id: Long) = byId[id]?.parentId.let { it == null || it == BuiltInCategories.OTHER }
    // Uczy się tylko z pozycji, które mają już dokładne miejsce; inaczej każda wskazywałaby samą siebie
    val suggester = CategorySuggester(categories.filterNot { it.parentId == BuiltInCategories.OTHER }, Frequent.used(entries).filterNot { isVague(it.categoryId) })
    return entries.filterIsInstance<Expense>().sortedWith(entryOrder.reversed()).flatMap { entry ->
        entry.items.mapIndexedNotNull { i, item ->
            if (!isVague(item.categoryId)) return@mapIndexedNotNull null
            // Dawna kategoria „Opony” sama mówi, o co chodzi; opis często podaje tylko markę
            val texts = if (item.categoryId == BuiltInCategories.TYRES) listOf("opony ${item.description.orEmpty()}") else listOfNotNull(item.description, ownName(item, byId))
            val found = texts.firstNotNullOfOrNull { text ->
                suggester.suggest(text).filter { it.category.id != BuiltInCategories.OTHER }.takeIf { it.isNotEmpty() }
            }
            found?.takeIf { it.first().category.id != item.categoryId }?.let { CategoryChange(entry, i, it.first().category.id, sure = it.size == 1) }
        }
    }
}

/** Wpisy po wprowadzeniu zmian. Zmienia się tylko kategoria pozycji, a nazwa dawnej własnej kategorii przechodzi do opisu. */
fun applyChanges(changes: List<CategoryChange>, categories: List<Category>): List<Expense> {
    val byId = categories.associateBy { it.id }
    return changes.groupBy { it.entry }.map { (entry, inEntry) ->
        val targets = inEntry.associate { it.index to it.categoryId }
        entry.copy(items = entry.items.mapIndexed { i, item -> targets[i]?.let { item.copy(categoryId = it, description = description(item, it, byId).let { text -> if (it == BuiltInCategories.POLICY && text != null) CategorySuggester.policy(text) else text }) } ?: item })
    }
}

private fun ownName(item: ExpenseItem, categories: Map<Long, Category>) = categories[item.categoryId]?.takeUnless { it.builtIn }?.name

private fun description(item: ExpenseItem, target: Long, categories: Map<Long, Category>): String? {
    val name = ownName(item, categories)?.takeIf { target != item.categoryId } ?: return item.description
    val places = listOfNotNull(categories[target], categories[target]?.parentId?.let(categories::get))
    return when {
        places.any { CategorySuggester.saysTheSame(name, it) } -> item.description
        item.description == null -> name
        item.description.contains(name, ignoreCase = true) -> item.description
        else -> "$name, ${item.description}"
    }
}
