package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PolicyTest {
    @Test
    fun `zakres i dopisek wracają z opisu`() {
        for (policy in listOf(Policy(), Policy(setOf(Cover.OC)), Policy(setOf(Cover.OC, Cover.AC, Cover.ASSISTANCE, Cover.NNW), "PZU; druga rata"), Policy(note = "PZU"))) {
            assertEquals(policy, Policy.of(policy.text))
        }
        assertEquals("zawsze w tej samej kolejności", "OC, AC, NNW; PZU", Policy(setOf(Cover.NNW, Cover.AC, Cover.OC), " PZU ").text)
        assertEquals(null, Policy(note = " ").text)
        assertEquals("nieznany zakres to zwykły opis", Policy(note = "OC, szyby"), Policy.of("OC, szyby"))
        assertEquals(Policy(setOf(Cover.OC, Cover.ASSISTANCE)), Policy.of(" oc,ASSISTANCE "))
    }

    @Test
    fun `pięć dawnych podkategorii zmienia się w zakres, a kwota i dopisek zostają`() {
        fun upgrade(id: Long, description: String?) = OldInsurance.upgrade(ExpenseItem(id, 89000, description)).also { assertEquals(3001L to 89000L, it.categoryId to it.amountGr) }.description
        assertEquals(listOf("OC, AC", "OC", "AC", "Assistance", "NNW"), (3001L..3005L).map { upgrade(it, null) })
        assertEquals("OC; PZU, rata 1", upgrade(3002, " PZU, rata 1 "))
        assertEquals("opis, który powtarzał nazwę", listOf("OC, AC", "OC, AC", "OC"), listOf(upgrade(3001, "OC/AC"), upgrade(3001, "oc i ac"), upgrade(3002, " oc ")))
        assertEquals("nazwa innego ubezpieczenia coś mówi, więc zostaje", listOf("OC, AC; OC", "OC, AC; NNW", "OC; AC"), listOf(upgrade(3001, "OC"), upgrade(3001, "NNW"), upgrade(3002, "AC")))
        val other = ExpenseItem(3006, 100, "OC")
        assertEquals("inne podkategorie bez zmian", other, OldInsurance.upgrade(other))
    }

    @Test
    fun `w historii widać, co obejmuje`() {
        val names = BuiltInCategories.all.associateBy { it.id }
        fun title(description: String?) = History.title(expense(1, "12-01", category = BuiltInCategories.POLICY, description = description), names)
        assertEquals("Ubezpieczenie OC, AC, NNW", title("OC, AC, NNW; PZU"))
        assertEquals("Ubezpieczenie", title(null))
        assertEquals("Ubezpieczenie", title("PZU"))
        assertEquals("numery dawnych podkategorii są wolne na zawsze", emptyList<Long>(), names.keys.filter { it in 3002L..3005L })
        assertEquals("Badanie techniczne" to "Tablice", names[3006L]!!.name to names[3008L]!!.name)
    }
}
