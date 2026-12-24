package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryReviewTest {
    private val categories = BuiltInCategories.all +
        listOf("Gaśnica", "Akcesoria", "Hobby", "Klimatyzacja", "Blacharz").mapIndexed { i, name -> Category(12L + i, name, false, 9000) }

    private fun review(vararg entries: Entry) = reviewCategories(entries.toList(), categories)

    /** Kategoria i opis po zatwierdzeniu, i czy propozycja jest pewna. */
    private fun single(category: Long, description: String? = null, instead: Long? = null): Triple<Long, String?, Boolean>? {
        val change = review(expense(1, "12-01", category = category, description = description)).singleOrNull() ?: return null
        val item = applyChanges(listOf(change.copy(categoryId = instead ?: change.categoryId)), categories).single().items.single()
        return Triple(item.categoryId, item.description, change.sure)
    }

    @Test
    fun `dawne ogólne kategorie dostają dokładniejsze miejsce`() {
        assertEquals(Triple(3008L, "Tablice", true), single(9000, "Tablice"))
        assertEquals(Triple(6001L, "Płyn do spryskiwaczy", true), single(9000, "Płyn do spryskiwaczy"))
        assertEquals("opis nie ginie", Triple(3001L, "Assistance; Holowanie", true), single(9000, "Holowanie"))
        assertEquals("ubezpieczenie dostaje zakres", Triple(3001L, "OC; Polisa OC PZU", true), single(9000, "Polisa OC PZU"))
        assertEquals("opis jest ważniejszy niż nazwa", Triple(8003L, "Relingi dachowe", true), single(13, "Relingi dachowe"))
        assertEquals("gdy opis nic nie mówi, decyduje nazwa", Triple(8000L, "Xyz", true), single(13, "Xyz"))
    }

    @Test
    fun `nazwa dawnej własnej kategorii nie ginie, chyba że mówi to samo co nowa`() {
        assertEquals(Triple(8000L, "Gaśnica", true), single(12))
        assertEquals(Triple(4007L, "Klimatyzacja", true), single(15))
        assertEquals(Triple(4007L, "Blacharz, drzwi lewe", true), single(16, "drzwi lewe"))
        assertEquals("bez powtórzenia", Triple(4007L, "blacharz drzwi", true), single(16, "blacharz drzwi"))
        assertEquals("„Akcesoria” są już w nazwie kategorii", Triple(8000L, null, true), single(13))
        assertEquals("także gdy wybierze się inne miejsce", Triple(6000L, "Gaśnica", true), single(12, instead = 6000))
    }

    @Test
    fun `dawne „Opony” - wymiana i zakup`() {
        assertEquals(Triple(5001L, "Firma X", false), single(5000, "Firma X"))
        assertEquals(Triple(5001L, null, false), single(5000))
        assertEquals(Triple(5003L, "wymiana na zimowe", true), single(5000, "wymiana na zimowe"))
    }

    @Test
    fun `serwis z kilkoma pozycjami - każda osobno`() {
        val changes = review(service(1, "12-03", 83790, "Wymiana opon" to 12000L, "Olej" to 26900L, "Robocizna" to 5000L, "Pompa paliwa" to 100L))
        assertEquals(listOf(0 to 5003L, 1 to 4002L, 3 to 4007L), changes.map { it.index to it.categoryId })
        val changed = applyChanges(changes, categories).single()
        assertEquals(
            listOf(ExpenseItem(5003, 12000, "Wymiana opon"), ExpenseItem(4002, 26900, "Olej"), ExpenseItem(4000, 5000, "Robocizna"), ExpenseItem(4007, 100, "Pompa paliwa")),
            changed.items,
        )
    }

    @Test
    fun `dokładne, nierozpoznane i paliwo zostają bez zmian`() {
        assertEquals(null, single(7001, "Lotnisko"))
        assertEquals(null, single(9000, "Chryzantema"))
        assertEquals(null, single(9000))
        assertEquals(null, single(14))
        assertEquals(null, single(4000, "Robocizna"))
        assertEquals("koszt nie przeskakuje do paliwa", null, single(9000, "Paliwo do kosiarki"))
        assertEquals(emptyList<CategoryChange>(), review(refuel(1, "12-01", 1)))
    }

    @Test
    fun `po zapisaniu nie ma już czego proponować`() {
        val entries = listOf(expense(1, "12-01", category = 9000, description = "Tablice"), expense(2, "12-02", category = 5000), expense(3, "12-03", category = 15))
        assertEquals(emptyList<CategoryChange>(), reviewCategories(applyChanges(reviewCategories(entries, categories), categories), categories))
    }
}
