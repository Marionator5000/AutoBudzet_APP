package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumbersTest {
    @Test
    fun `czyta zapis z kropką, przecinkiem i spacją`() {
        assertEquals(6080L, Numbers.parse("6,08", 3))
        assertEquals(6080L, Numbers.parse("6.08", 3))
        assertEquals(128960L, Numbers.parse("1 289,60", 2))
        assertEquals(128960L, Numbers.parse("1\u00A0289,60", 2))
        assertEquals(84320L, Numbers.parse(" 84320 ", 0))
        assertEquals(500L, Numbers.parse(",5", 3))
        assertEquals(6000L, Numbers.parse("6,", 3))
    }

    @Test
    fun `odrzuca to, co nie jest liczbą`() {
        listOf("", " ", ",", "-5", "1,2,3", "abc", "6,0899", "99999999999999999999").forEach {
            assertNull("„$it”", Numbers.parse(it, 3))
        }
        assertNull(Numbers.parse("84320,5", 0))
    }

    @Test
    fun `pokazuje liczby po polsku`() {
        assertEquals("1 289,60", Numbers.money(128960))
        assertEquals("0,00", Numbers.money(0))
        assertEquals("1 234 567,05", Numbers.money(123456705))
        assertEquals("44,10", Numbers.litres(44100))
        assertEquals("6,08", Numbers.price(6080))
        assertEquals("6,089", Numbers.price(6089))
        assertEquals("84 320", Numbers.km(84320))
        assertEquals("639", Numbers.km(639))
    }

    @Test
    fun `zaokrągla spalanie do jednego miejsca, połówki w górę`() {
        assertEquals("6,9", Numbers.consumption(6901))
        assertEquals("7,0", Numbers.consumption(6950))
        assertEquals("6,9", Numbers.consumption(6949))
    }

    @Test fun `ujemna kwota ma jeden minus z przodu`() {
        assertEquals("− 1,75", Numbers.money(-175))
        assertEquals("− 0,50", Numbers.money(-50))
        assertEquals("− 1 234", Numbers.zloty(-123400))
        assertEquals("− 123", Numbers.zloty(-12300))
        assertEquals("0", Numbers.zloty(-10))
    }
}
