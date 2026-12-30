package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class FuelMonthsTest {
    private val categories = BuiltInCategories.all
    private val year = Period.year(2026)
    private fun build(entries: List<Entry>, today: String = "12-30", period: Period = year, former: LocalDate? = null) = Statistics.build(entries, categories, period, day(today), former = former)

    /** Co dwa tygodnie 500 km i 35 litrów po 6 zł; każde tankowanie do pełna. */
    private val steady = (0..25).map { i -> refuel(i + 1L, "01-01", 10_000 + i * 500, litres = 35.0, amount = 21_000).copy(date = day("01-01").plusDays(i * 14L)) }

    @Test
    fun `paliwo w miesiącach ma kwotę, litry i liczbę tankowań, a pusty miesiąc zostaje`() {
        val fuel = build(listOf(refuel(1, "01-10", 1000), refuel(2, "03-05", 1500, litres = 30.0, amount = 18_000), refuel(3, "03-20", 2000, litres = 20.5, amount = 12_300)), today = "04-02").fuel!!
        assertEquals(
            listOf(
                FuelMonth(YearMonth.of(2026, 1), 25_000, 40_000, 1), FuelMonth(YearMonth.of(2026, 2), 0, 0, 0),
                FuelMonth(YearMonth.of(2026, 3), 30_300, 50_500, 2), FuelMonth(YearMonth.of(2026, 4), 0, 0, 0),
            ),
            fuel.months,
        )
        assertEquals("od 10 stycznia do 2 kwietnia to 83 dni", 90_500L / 83, fuel.mlPerDay)
    }

    @Test
    fun `prognoza paliwa liczy się z ostatnich 90 dni i tylko w okresie, który trwa`() {
        // W 90 dniach do 30 grudnia jest 6 tankowań po 210 zł, czyli 14 zł dziennie, a styczeń ma 31 dni
        assertEquals(6, steady.count { it.date > day("12-30").minusDays(90) })
        assertEquals(43_000L, build(steady).fuel!!.nextMonthGr)
        assertEquals("miniony rok", null, build(steady, period = Period.year(2025).copy(to = day("06-30"))).fuel!!.nextMonthGr)
        assertEquals("auta już nie ma", null, build(steady, former = day("12-01")).fuel!!.nextMonthGr)
        assertEquals("historia krótsza niż 90 dni", null, build(steady.takeLast(4)).fuel!!.nextMonthGr)
        assertEquals("od dawna nic nie zatankowano", null, build(steady.take(3)).fuel!!.nextMonthGr)
    }

    @Test
    fun `ostatni bak na tle roku - spalanie, paliwo na kilometr i cena`() {
        val entries = listOf(
            refuel(1, "01-05", 10_000), refuel(2, "02-05", 10_500, litres = 35.0, amount = 21_000), refuel(3, "03-05", 11_000, litres = 30.0, amount = 18_600).copy(priceMilli = 6200),
            // Dolanie w środku należy do baku, który kończy się następnym pełnym
            refuel(4, "04-01", 11_200, litres = 10.0, amount = 6_000, full = false), refuel(5, "04-05", 11_500, litres = 30.0, amount = 18_000).copy(priceMilli = 6100),
        )
        val last = build(entries).fuel!!.last
        assertEquals(Against(last = 8000, low = 6000, high = 8000, average = 7000), last.mlPer100Km)
        assertEquals("240 zł na 500 km, a najtaniej 186 zł", Against(last = 48, low = 37, high = 48, average = 42), last.grPerKm)
        assertEquals(6100L to (6000L to 6200L), last.priceMilli!!.let { it.last to (it.low to it.high) })
        assertEquals(4 to 5, build(entries).fuel!!.let { it.fullCount to it.count })
    }

    @Test
    fun `ostatniego baku nie ma na czym porównać`() {
        assertEquals("dwa baki", LastTank(), build(steady.take(3)).fuel!!.last)
        assertEquals("zawsze to samo", LastTank(), build(steady).fuel!!.last)
        val mixed = steady.mapIndexed { i, one -> if (i % 2 == 0) one.copy(fuel = FuelType.LPG, priceMilli = 3000L + i) else one.copy(volumeMl = one.volumeMl + i * 100) }
        assertEquals("benzyna i gaz", LastTank(), build(mixed).fuel!!.last)
    }

    @Test
    fun `bak zaczęty w poprzednim roku liczy spalanie, a koszt kilometra tylko z pełnych danych`() {
        val before = refuel(1, "01-05", 9_000).copy(date = LocalDate.of(2025, 12, 1))
        val partly = refuel(2, "01-05", 9_300, litres = 20.0, amount = 12_000, full = false).copy(date = LocalDate.of(2025, 12, 20))
        val entries = listOf(before, partly, refuel(3, "01-05", 9_600, litres = 25.0, amount = 15_000), refuel(4, "02-05", 10_100, litres = 33.0, amount = 19_800), refuel(5, "03-05", 10_600, litres = 36.0, amount = 21_600), refuel(6, "04-05", 11_100, litres = 34.0, amount = 20_400))
        val last = build(entries).fuel!!.last
        assertEquals(4, build(entries).consumption.size)
        assertEquals("bez baku, którego część zatankowano w grudniu", Against(41, 40, 43, 41), last.grPerKm)
    }

    @Test
    fun `koszt na dzień dzieli się przez dni z danymi`() {
        assertEquals(364, build(steady).days)
        assertEquals("za mało dni", null, build(steady.take(1), today = "01-10").days)
        assertEquals("kilka aut nie ma wspólnych dni", null, Statistics.together(steady, categories, year, day("12-30")).days)
    }
}
