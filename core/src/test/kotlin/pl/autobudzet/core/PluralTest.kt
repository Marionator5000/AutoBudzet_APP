package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralTest {
    @Test
    fun `odmiana po polsku`() {
        val cases = mapOf(0 to "wpisów", 1 to "wpis", 2 to "wpisy", 4 to "wpisy", 5 to "wpisów", 12 to "wpisów", 21 to "wpisów", 22 to "wpisy", 44 to "wpisy", 112 to "wpisów")
        cases.forEach { (n, word) -> assertEquals("$n $word", plural(n, "wpis", "wpisy", "wpisów")) }
    }
}
