package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartLabelsTest {
    @Test
    fun `do siedmiu punktów opisuje każdy`() = assertEquals(setOf(0, 1, 2), chartLabels(listOf(5, 3, 4)))

    @Test
    fun `powyżej siedmiu tylko najniższy, najwyższy i ostatni`() =
        assertEquals(setOf(2, 5, 8), chartLabels(listOf(5, 5, 1, 5, 5, 9, 5, 5, 6)))

    @Test
    fun `sąsiednie opisy nie nachodzą na siebie, ostatni ma pierwszeństwo`() =
        assertEquals(setOf(1, 8), chartLabels(listOf(5, 1, 5, 5, 5, 5, 5, 9, 6)))
}
