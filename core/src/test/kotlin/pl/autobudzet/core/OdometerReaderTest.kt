package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class OdometerReaderTest {
    private fun line(text: String, height: Int = 40) = ScannedLine(text, 0, 0, height)
    private fun read(vararg texts: String, last: Int? = 84000) = OdometerReader(last).read(texts.map { line(it) })

    @Test
    fun `różne zapisy tej samej liczby`() {
        for (text in listOf("84320 km", "84 320 km", "84.320", "ODO 84320", "84320km", "8432O km", "B4320")) assertEquals(text, 84320, read(text))
        assertEquals("poniżej dziesięciu tysięcy", 9140, read("9140 km", last = 9033))
        assertEquals("sześć cyfr", 184320, read("184 320 km", last = 184000))
    }

    @Test
    fun `godzina, zasięg, temperatura, licznik dzienny i data to nie przebieg`() {
        assertEquals(84320, read("14:18", "7,5 °C", "540 km", "84320 km", "TRIP 412.6", "23.12.2026"))
        assertEquals(null, read("14:18", "7,5 °C", "540 km", "84320.5", "2026-12-23"))
        assertEquals("rok w dacie mieści się w zakresie", null, read("23.12.2026", "12-2026", last = 1900))
    }

    @Test
    fun `licznik dzienny ze zgubioną kropką to nie przebieg`() {
        fun both(trip: String, last: Int?) = OdometerReader(last).read(listOf(line(trip, 17), line("9140 km", 15)))
        for (trip in listOf("trip 9140.6 km", "trip 91406 km", "trip 9140 6 km", "Trlp 91406 km", "91406 km")) {
            assertEquals(trip, 9140, both(trip, 9033))
            assertEquals("$trip, pierwszy wpis", 9140, both(trip, null))
        }
        assertEquals("skasowany kilometry temu, a pasuje do przebiegu", 9140, both("trip 9412 km", 9033))
        assertEquals("kropka i cyfra jako litera", 9140, both("59140A km", null))
        assertEquals("z literą A albo B", 9140, both("TRIP A 9412 km", 9033))
        assertEquals("w jednym wierszu z odstępem w przebiegu", 9140, OdometerReader(9033).read(listOf(line("trip 412.6 9 140 km"))))
        assertEquals("zasięg dziesięć razy mniejszy od przebiegu", 12000, OdometerReader(11800).read(listOf(line("1200 km"), line("12000 km"))))
        assertEquals("inna litera zamiast „km”", 9140, OdometerReader(9033).read(listOf(line("9140Rm"))))
        assertEquals("sam licznik dzienny", null, OdometerReader(null).read(listOf(line("trip 91406 km"))))
        assertEquals("w jednym wierszu", 9140, OdometerReader(null).read(listOf(line("trip 91406 km 9140 km"))))
    }

    @Test
    fun `liczba musi pasować do ostatniego przebiegu`() {
        assertEquals("bez zmiany od ostatniego wpisu", 84000, read("84000"))
        assertEquals("mniej niż ostatnio", null, read("83999"))
        assertEquals("za dużo jak na przerwę między wpisami", null, read("89001"))
        assertEquals("bez ostatniego przebiegu wystarczy liczba od 1000", 84320, read("540", "84320", last = null))
    }

    @Test
    fun `z kilku pasujących wygrywa największa na ekranie`() =
        assertEquals(84320, OdometerReader(84000).read(listOf(line("84900", 18), line("84320", 44), line("84500", 20))))

    @Test
    fun `pokazuje się dopiero po trzech takich samych klatkach`() {
        val reader = OdometerReader(84000)
        assertEquals(null, reader.add(listOf(line("84320"))))
        assertEquals("pusta klatka nie przerywa", null, reader.add(emptyList()))
        assertEquals(null, reader.add(listOf(line("84320"))))
        assertEquals("inna liczba zaczyna od nowa", null, reader.add(listOf(line("84820"))))
        repeat(2) { assertEquals(null, reader.add(listOf(line("84320")))) }
        assertEquals(84320, reader.add(listOf(line("84320"))))
        assertEquals("zostaje także przy pustej klatce", 84320, reader.add(emptyList()))
    }

    @Test
    fun `mówi o liczbie, której nie bierze`() {
        val reader = OdometerReader(84000)
        repeat(3) { assertEquals(null, reader.add(listOf(line("95000 km")))) }
        assertEquals(95000, reader.strange)
        assertEquals("zwykłe klatki nie są podejrzane", null, OdometerReader(84000).apply { repeat(3) { add(listOf(line("84320"), line("540 km"))) } }.strange)
    }
}
