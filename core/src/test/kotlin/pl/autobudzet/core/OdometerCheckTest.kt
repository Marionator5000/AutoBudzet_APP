package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OdometerCheckTest {
    private val entries = listOf(refuel(1, "11-08", 83056), expense(2, "11-17"), refuel(3, "11-29", 83681))

    private fun check(km: Int, date: String, editedId: Long? = null) = OdometerCheck.check(km, day(date), editedId, entries)

    @Test
    fun `wyższy przebieg jest w porządku`() = assertNull(check(84320, "12-21"))

    @Test
    fun `niższy niż ostatnio`() = assertEquals(OdometerWarning.BelowPrevious(83681), check(83000, "12-21"))

    @Test
    fun `wpis wstecz wyższy niż następny`() = assertEquals(OdometerWarning.AboveNext(83681), check(83900, "11-20"))

    @Test
    fun `wpis wstecz niższy niż poprzedni`() = assertEquals(OdometerWarning.BelowPrevious(83056), check(82000, "11-20"))

    @Test
    fun `wpis wstecz między sąsiednimi`() = assertNull(check(83300, "11-20"))

    @Test
    fun `drugi wpis tego samego dnia może być przed istniejącym albo po nim`() {
        assertNull(check(83600, "11-29"))
        assertNull(check(83700, "11-29"))
    }

    @Test
    fun `edytowany wpis nie porównuje się sam ze sobą`() = assertNull(check(83100, "11-29", editedId = 3))

    @Test
    fun `pierwszy wpis nie ma się z czym porównać`() =
        assertNull(OdometerCheck.check(5, day("12-21"), null, listOf(expense(1, "12-01"))))

    @Test
    fun `poprzedni odczyt to ostatni przebieg przed wpisem`() {
        fun previous(km: Int, date: String, editedId: Long? = null) = OdometerCheck.previous(km, day(date), editedId, entries)
        assertEquals(83681, previous(84320, "12-21"))
        assertEquals(83056, previous(83300, "11-20"))
        assertEquals(83056, previous(83681, "11-29", editedId = 3))
        assertEquals("drugi wpis tego samego dnia", 83681, previous(83700, "11-29"))
        assertEquals("przed istniejącym z tego dnia", 83056, previous(83600, "11-29"))
        assertNull(previous(100, "10-01"))
    }
}
