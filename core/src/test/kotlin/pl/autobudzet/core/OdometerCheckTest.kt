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
    fun `poprawny wpis wstecz mówi, z jak dawna jest`() = assertEquals(OdometerWarning.Old(381), check(83300, "11-20"))

    @Test
    fun `drugi wpis tego samego dnia może być przed istniejącym albo po nim`() {
        assertEquals(OdometerWarning.Old(81), check(83600, "11-29"))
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

    @Test
    fun `za duży przebieg to ponad 1000 km i ponad dwa razy zwykłe tempo`() {
        // Bez 14 dni danych zakłada 50 km dziennie
        val fresh = listOf(refuel(1, "12-01", 80000))
        fun check(km: Int, date: String) = OdometerCheck.check(km, day(date), null, fresh)
        assertEquals(OdometerWarning.TooFar(drivenKm = 1500, days = 3), check(81500, "12-04"))
        assertNull("urlop z jednym bakiem", check(80700, "12-04"))
        assertNull("miesiąc jazdy", check(81400, "12-31"))
        assertEquals("brakująca lub dodatkowa cyfra", OdometerWarning.TooFar(720100, 1), check(800100, "12-02"))
    }

    @Test
    fun `zwykłe tempo liczy się z ostatnich 90 dni`() {
        // 100 km dziennie przez 30 dni: 20 dni przerwy to do 4000 km
        val busy = listOf(refuel(1, "10-01", 80000), refuel(2, "10-31", 83000))
        assertNull(OdometerCheck.check(86900, day("11-20"), null, busy))
        assertEquals(OdometerWarning.TooFar(4100, 20), OdometerCheck.check(87100, day("11-20"), null, busy))
    }

    @Test
    fun `pierwszy wpis porównuje się z przebiegiem z danych auta`() {
        assertEquals(OdometerWarning.BelowStart(80000), OdometerCheck.check(8010, day("12-21"), null, emptyList(), startKm = 80000))
        assertNull(OdometerCheck.check(80100, day("12-21"), null, emptyList(), startKm = 80000))
        assertNull("po pierwszym odczycie dane auta nie mają znaczenia", OdometerCheck.check(84320, day("12-21"), null, entries, startKm = 90000))
    }

    @Test
    fun `błąd jest ważniejszy niż informacja o dawnym wpisie`() =
        assertEquals(OdometerWarning.BelowPrevious(83056), check(82000, "11-20"))

    @Test
    fun `za duży skok ostrzega także względem wpisu z tego samego dnia`() =
        assertEquals(OdometerWarning.TooFar(10000, 1), OdometerCheck.check(90100, day("12-21"), null, listOf(refuel(1, "12-21", 80100))))
}
