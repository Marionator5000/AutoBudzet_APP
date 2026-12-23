package pl.autobudzet.core

/** Kategorie sprzed podziału na dwa poziomy (wersje do 0.008). Migracja bazy robi w SQL dokładnie to samo. */
object LegacyCategories {
    private val newIds = mapOf(
        1L to BuiltInCategories.OC_AC, 2L to BuiltInCategories.PARKING, 3L to BuiltInCategories.CAR_WASH, 4L to BuiltInCategories.MOTORWAY,
        5L to BuiltInCategories.FINE, 6L to BuiltInCategories.TYRES, 7L to BuiltInCategories.INSPECTION, 8L to BuiltInCategories.OTHER,
    )

    /** Dawne nazwy z plików CSV, małymi literami. */
    internal val byName = mapOf(
        "oc/ac" to BuiltInCategories.OC_AC, "opony" to BuiltInCategories.TYRES, "przegląd" to BuiltInCategories.INSPECTION,
        "autostrady" to BuiltInCategories.MOTORWAY, "mandaty" to BuiltInCategories.FINE,
    )

    /** Własne kategorie zachowują numer. */
    fun newId(old: Long): Long = newIds[old] ?: old

    /** Własne stają się podkategoriami „Inne”, a dawne wbudowane znikają. */
    fun own(old: List<Category>): List<Category> = old.filterNot { it.builtIn }.map { it.copy(parentId = BuiltInCategories.OTHER) }
}
