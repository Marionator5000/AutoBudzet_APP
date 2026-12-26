package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartScaleTest {
    @Test
    fun `okrągłe liczby od zera do trochę ponad najwyższy słupek`() {
        assertEquals(listOf(0L, 50000L, 100000L, 150000L, 200000L), chartScale(0, 169700, 100))
        assertEquals(listOf(0L, 500L, 1000L, 1500L, 2000L), chartScale(0, 1850, 1))
        assertEquals("równo do najwyższego", listOf(0L, 200L, 400L, 600L, 800L, 1000L), chartScale(0, 1000, 1))
        assertEquals("bez groszy", listOf(0L, 100L), chartScale(0, 40, 100))
        assertEquals("same zera", listOf(0L, 100L), chartScale(0, 0, 100))
    }

    @Test
    fun `skala pomiarów zostawia miejsce na opisy`() {
        assertEquals(listOf(6000L, 6500L, 7000L, 7500L, 8000L), lineScale(listOf(7440, 6360, 7200), 100))
        assertEquals("jeden pomiar", listOf(6800L, 6900L, 7000L, 7100L), lineScale(listOf(6946), 100))
        assertEquals(listOf(5800L, 6000L, 6200L, 6400L, 6600L, 6800L), lineScale(listOf(5960, 6530), 10))
    }

    @Test
    fun `każda skala obejmuje wartości i ma najwyżej sześć linii`() {
        for (high in 0L..300_000L step 37) {
            val scale = chartScale(0, high, 100)
            assertTrue("$high: $scale", scale.size in 2..6 && scale.last() >= high && scale.all { it % 100 == 0L })
        }
        for (low in 0L..9_000L step 91) for (more in listOf(0L, 3L, 40L, 700L, 12_345L)) {
            val scale = lineScale(listOf(low, low + more), 10)
            assertTrue("$low+$more: $scale", scale.size in 2..6 && scale.first() <= low && scale.last() >= low + more && scale.first() >= 0)
        }
    }

    @Test
    fun `opis dostaje najwyższy, najniższy i ostatni, a przy kilku punktach każdy`() {
        assertEquals(listOf(5, 2, 8), labelOrder(listOf(5, 5, 1, 5, 5, 9, 5, 5, 6)))
        assertEquals(listOf(1, 0, 2), labelOrder(listOf(3, 5, 4)))
        assertEquals(listOf(0), labelOrder(listOf(5)))
        assertEquals(listOf(0, 5), labelOrder(listOf(5, 5, 5, 5, 5, 5)))
    }
}
