package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME

class RefuelCalculatorTest {
    private fun complete(price: Long?, amount: Long?, volume: Long?) = RefuelCalculator.complete(RefuelValues(price, amount, volume, null))

    @Test
    fun `litry z ceny i kwoty`() =
        assertEquals(RefuelValues(6080, 26813, 44100, VOLUME), complete(6080, 26813, null))

    @Test
    fun `kwota z ceny i litrów`() =
        assertEquals(RefuelValues(6080, 26813, 44100, AMOUNT), complete(6080, null, 44100))

    @Test
    fun `cena z kwoty i litrów`() =
        assertEquals(RefuelValues(6080, 26813, 44100, PRICE), complete(null, 26813, 44100))

    @Test
    fun `zero nie liczy niczego`() {
        assertEquals(RefuelValues(0, 26813, null, null), complete(0, 26813, null))
        assertEquals(RefuelValues(null, 26813, 0, null), complete(null, 26813, 0))
        assertEquals(RefuelValues(6080, 0, null, null), complete(6080, 0, null))
    }

    @Test
    fun `jedna wartość to za mało`() =
        assertEquals(RefuelValues(6080, null, null, null), complete(6080, null, null))

    @Test
    fun `trzy wpisane wartości zostają bez zmian, nawet gdy do siebie nie pasują`() =
        assertEquals(RefuelValues(6080, 26000, 44100, null), complete(6080, 26000, 44100))

    @Test
    fun `mówi, ile wyszłoby z ceny i litrów, gdy kwota jest inna`() {
        assertEquals(26813L, RefuelCalculator.differentAmount(6080, 26000, 44100))
        assertEquals("zaokrąglenie dystrybutora to nie różnica", null, RefuelCalculator.differentAmount(6080, 26810, 44100))
    }
}
