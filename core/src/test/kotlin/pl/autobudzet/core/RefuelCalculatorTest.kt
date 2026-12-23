package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.autobudzet.core.RefuelField.AMOUNT
import pl.autobudzet.core.RefuelField.PRICE
import pl.autobudzet.core.RefuelField.VOLUME

class RefuelCalculatorTest {
    private fun complete(price: Long?, amount: Long?, volume: Long?, vararg edited: RefuelField) =
        RefuelCalculator.complete(RefuelValues(price, amount, volume, null), edited.toList())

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
    fun `przy trzech wartościach przelicza edytowaną najdawniej, resztę zostawia`() {
        // kwota poprawiona na końcu, litry najdawniej
        assertEquals(RefuelValues(6000, 30000, 50000, VOLUME), complete(6000, 30000, 44100, VOLUME, PRICE, AMOUNT))
        // litry i cena wpisane świeżo, więc zmienia się kwota
        assertEquals(RefuelValues(6000, 24000, 40000, AMOUNT), complete(6000, 30000, 40000, AMOUNT, PRICE, VOLUME))
    }

    @Test
    fun `wartość nigdy nieedytowana jest najdawniejsza`() =
        assertEquals(RefuelValues(6000, 30000, 50000, VOLUME), complete(6000, 30000, 44100, PRICE, AMOUNT))
}
