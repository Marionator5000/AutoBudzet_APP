package pl.autobudzet.core

/** Co może obejmować polisa. */
enum class Cover(val label: String) { OC("OC"), AC("AC"), ASSISTANCE("Assistance"), NNW("NNW") }

/** Ubezpieczenie z jedną ceną za całość. W opisie pozycji zakres stoi na początku, a po średniku jest dopisek: „OC, AC; PZU”. */
data class Policy(val covers: Set<Cover> = emptySet(), val note: String = "") {
    val text: String? get() {
        val scope = Cover.entries.filter { it in covers }.joinToString { it.label }
        return listOf(scope, note.trim()).filter { it.isNotEmpty() }.joinToString("; ").ifEmpty { null }
    }

    companion object {
        fun of(description: String?): Policy {
            val parts = description.orEmpty().split(';', limit = 2)
            val covers = parts[0].split(',').map { part -> Cover.entries.find { it.label.equals(part.trim(), ignoreCase = true) } }
            return if (null in covers) Policy(note = description.orEmpty().trim()) else Policy(covers.filterNotNull().toSet(), parts.getOrElse(1) { "" }.trim())
        }
    }
}

/** Do wersji 0.017 zamiast jednego „Ubezpieczenia” było pięć podkategorii. Migracja bazy robi w SQL dokładnie to samo. */
object OldInsurance {
    private val covers = mapOf(
        BuiltInCategories.POLICY to setOf(Cover.OC, Cover.AC), 3002L to setOf(Cover.OC), 3003L to setOf(Cover.AC), 3004L to setOf(Cover.ASSISTANCE), 3005L to setOf(Cover.NNW),
    )
    private val ids = mapOf("oc i ac" to BuiltInCategories.POLICY, "oc/ac" to BuiltInCategories.POLICY, "oc" to 3002L, "ac" to 3003L, "assistance" to 3004L, "nnw" to 3005L)

    fun idOf(name: String): Long? = ids[name.trim().lowercase()]

    /** Zamienia dawną podkategorię na zakres polisy. Opis znika tylko wtedy, gdy powtarzał jej własną nazwę; „OC” przy „OC i AC” coś mówi. */
    fun upgrade(item: ExpenseItem): ExpenseItem {
        val scope = covers[item.categoryId] ?: return item
        val note = item.description.orEmpty().trim().takeIf { idOf(it) != item.categoryId }.orEmpty()
        return item.copy(categoryId = BuiltInCategories.POLICY, description = Policy(scope, note).text)
    }
}
