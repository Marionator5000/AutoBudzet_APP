package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class OdometerReaderTest {
    private fun line(text: String, height: Int = 40) = ScannedLine(text, 0, 0, height)
    private fun read(vararg texts: String, last: Int? = 84000) = OdometerReader(last).read(texts.map { line(it) })

    @Test
    fun `różne zapisy tej samej liczby`() {
        for (text in listOf("84320 km", "84 320 km", "84.320", "ODO 84320", "84320km", "8432O km", "B4320")) assertEquals(text, 84320, read(text))
        assertEquals("poniżej dziesięciu tysięcy", 9140, read("9140 km", last = 9050))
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
            assertEquals(trip, 9140, both(trip, 9050))
            assertEquals("$trip, pierwszy wpis", 9140, both(trip, null))
        }
        assertEquals("skasowany kilometry temu, a pasuje do przebiegu", 9140, both("trip 9412 km", 9050))
        assertEquals("kropka i cyfra jako litera", 9140, both("59140A km", null))
        assertEquals("z literą A albo B", 9140, both("TRIP A 9412 km", 9050))
        assertEquals("w jednym wierszu z odstępem w przebiegu", 9140, OdometerReader(9050).read(listOf(line("trip 412.6 9 140 km"))))
        assertEquals("zasięg dziesięć razy mniejszy od przebiegu", 12000, OdometerReader(11800).read(listOf(line("1200 km"), line("12000 km"))))
        assertEquals("inna litera zamiast „km”", 9140, OdometerReader(9050).read(listOf(line("9140Rm"))))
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

    /** Wiersz na zdjęciu: litera ma połowę wysokości. */
    private fun printed(text: String, left: Int, top: Int, height: Int = 40) = ScannedLine(text, left, top, height)
    private fun PhotoReading.kms() = numbers.map { it.km }

    @Test
    fun `zdjęcie - przebieg obok licznika dziennego i jego miejsce`() {
        val reading = OdometerReader(84000).photo(listOf(listOf(printed("trip 941.2 km", 100, 500), printed("84320 km", 600, 500), printed("14:18", 300, 100), printed("540 km", 100, 200))))
        // „84320 km” ma 8 znaków po 20 pikseli
        assertEquals(SeenNumber(84320, 600, 500, 100, 40), reading.best)
        assertEquals("do wyboru jest też licznik dzienny i zasięg, a godzina nie", listOf(540, 941, 84320), reading.kms())
    }

    @Test
    fun `zdjęcie - liczby zlane w jeden wiersz mają osobne miejsca`() {
        val reading = OdometerReader(9000).photo(listOf(listOf(printed("trip 9140.6 km 9140 km", 0, 500))))
        assertEquals(SeenNumber(9140, 300, 500, 80, 40), reading.best)
        assertEquals(2, reading.numbers.size)
        assertEquals("przekrzywione zdjęcie", 517, OdometerReader(9000).photo(listOf(listOf(ScannedLine("km 9140", 0, 500, 40, 400, 0.2)))).best!!.top)
    }

    @Test
    fun `zdjęcie - ta sama liczba z kilku odczytów jest jedna, a różnice rozstrzyga ostatni przebieg i większość`() {
        fun place(vararg texts: String, last: Int? = 84000) = OdometerReader(last).photo(texts.map { listOf(printed(it, 600, 500)) })
        assertEquals(84320, place("84320 km", "84320 km", "64320 km").run { best!!.km })
        assertEquals("pasuje tylko jeden odczyt", 84320, place("64320 km", "64320 km", "84320 km").best!!.km)
        assertEquals("większość", 84320, place("84320 km", "84820 km", "84320 km").best!!.km)
        assertEquals(1, place("84320 km", "84820 km").numbers.size)
        assertEquals("spór o jedną cyfrę rozstrzyga właściciel", null, place("84320 km", "84820 km").best)
        assertEquals("ucięta na brzegu to ta sama liczba", 184320, place("84320 km", "184320 km", last = null).best!!.km)
        assertEquals("bez ostatniego przebiegu", 84320, place("84320 km", "84320 km", "64320 km", last = null).best!!.km)
    }

    @Test
    fun `zdjęcie - bez pewności wybiera właściciel`() {
        val unknown = OdometerReader(null).photo(listOf(listOf(printed("12000 km", 0, 100), printed("84320 km", 0, 500))))
        assertEquals(null to listOf(12000, 84320), unknown.best to unknown.kms())
        val strange = OdometerReader(90000).photo(listOf(listOf(printed("84320 km", 0, 500))))
        assertEquals("nie pasuje do ostatniego wpisu, ale można jej dotknąć", null to listOf(84320), strange.best to strange.kms())
        val trip = OdometerReader(null).photo(listOf(listOf(printed("trip 9140 6 km", 0, 500), printed("91406 km", 0, 600), printed("9140 km", 600, 500))))
        assertEquals("licznik dzienny ze zgubioną kropką", 9140, trip.best!!.km)
        assertEquals("nic nie widać", PhotoReading(null, emptyList()), OdometerReader(84000).photo(listOf(emptyList(), listOf(printed("km/h", 0, 0)))))
    }

    @Test
    fun `zdjęcie - skala prędkościomierza i długie ciągi cyfr nie są jedną liczbą`() {
        fun seen(text: String) = OdometerReader(84000).photo(listOf(listOf(printed(text, 0, 100), printed("84320 km", 0, 500))))
        for (text in listOf("100 120 140 160", "80 100 120 140", "48 600 700 800", "12345678901234", "0.000.000.000")) assertEquals(text, 84320, seen(text).best!!.km)
        assertEquals("zasięg w tym samym wierszu", listOf(84320, 512), OdometerReader(84000).photo(listOf(listOf(printed("84 320 512", 0, 500)))).run { kms().also { assertEquals(84320, best!!.km) } })
    }

    @Test
    fun `zdjęcie - z dwóch takich samych odczytów miejsce podaje ten bez obcych znaków`() {
        val whole = ScannedLine("fA84320 km", 366, 541, 34, 240)
        val closer = ScannedLine("84320 km", 476, 541, 34, 130)
        for (passes in listOf(listOf(listOf(whole), listOf(closer)), listOf(listOf(closer), listOf(whole)))) {
            val reading = OdometerReader(84000).photo(passes)
            assertEquals(listOf(84320), reading.kms())
            assertEquals(476, reading.best!!.left)
        }
    }
}
