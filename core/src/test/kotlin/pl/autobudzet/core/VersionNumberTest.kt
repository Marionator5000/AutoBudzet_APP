package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionNumberTest {
    @Test
    fun `formatuje numer`() {
        assertEquals("0.001", VersionNumber.format(1))
        assertEquals("0.010", VersionNumber.format(10))
        assertEquals("0.999", VersionNumber.format(999))
        assertEquals("1.000", VersionNumber.format(1000))
    }

    @Test
    fun `czyta numer z tagiem i bez`() {
        assertEquals(10, VersionNumber.parse("v0.010"))
        assertEquals(1000, VersionNumber.parse("1.000"))
        assertNull(VersionNumber.parse("0.1"))
        assertNull(VersionNumber.parse("abc"))
    }
}
