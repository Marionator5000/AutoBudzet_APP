package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FrequentTest {
    @Test
    fun `opisy razem z kategorią`() {
        val entries = listOf(expense(1, "12-01", category = 7001, description = "Lotnisko"), expense(2, "12-02", category = 7001), service(3, "12-03", 1, "Olej" to 1L))
        assertEquals(listOf(UsedCategory("Lotnisko", 7001, day("12-01")), UsedCategory("Olej", 4000, day("12-03"))), Frequent.used(entries))
    }
}
