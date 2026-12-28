package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bilety są zmyślone; układ taki, jaki drukują parkomaty, kasy parkingowe i szlabany. */
class TicketReaderTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val day = LocalDate.of(2026, 12, 21)
    private fun read(text: String, vararg places: String) = TicketReader(today, places.toList()).read(printed(text))
    private fun at(hour: Int, minute: Int) = LocalTime.of(hour, minute)

    private val meter = """
        STREFA PŁATNEGO PARKOWANIA
        ul. Przykładowa 12
        Nr rej. | XX 00001
        Data | 21.12.2026
        Początek | 14:20
        WAŻNY DO
        16:20
        OPŁATA | 12,00 zł
        Karta | ****0000
    """
    private val full = ParkingTicket(1200, day, at(14, 20), day, at(16, 20), "ul. Przykładowa 12")

    @Test
    fun `bilet z parkomatu jak na makiecie`() {
        assertEquals(full, read(meter))
        assertEquals("Postój 14:20–16:20", full.description)
        assertEquals(listOf(true, true, true, false, false), listOf("Postój 14:20–16:20", "Postój do 16:20", "Postój do 22.12, 1:00", "Postój na lotnisku", "").map(ParkingTicket::isDescription))
        assertEquals("wielkie litery", full, read(meter.replace("ul. Przykładowa", "UL. PRZYKŁADOWA")))
    }

    @Test
    fun `inne układy parkomatów`() {
        assertEquals(
            ParkingTicket(1200, day, at(14, 20), day, at(16, 20)),
            read("""
                BILET PARKINGOWY
                Parkowanie do: | 21-12-2026 16:20
                Data wydruku: | 21-12-2026 14:20:33
                Zapłacono: | 12.00 PLN
                Parkomat nr 1234
            """),
        )
        assertEquals(
            ParkingTicket(450, day, null, day, at(16, 20)),
            read("""
                SPP MIASTO
                BILET WAŻNY DO
                16:20 | 21.12.26
                OPŁATA 4,50 ZŁ
                Opłata dodatkowa za brak biletu 200,00 zł
                Strefa czynna pn-pt 8:00-18:00
            """),
        )
        assertEquals(
            "podpisy nad godzinami", ParkingTicket(600, day, at(9, 5), day, at(11, 5)),
            read("""
                POSTÓJ W STREFIE PARKOWANIA
                Data 2026-12-21
                Od | Do
                9:05 | 11:05
                Kwota | 6,00
            """),
        )
        assertEquals("zakres w jednym wierszu i godziny z kropką", ParkingTicket(600, day, at(9, 5), day, at(11, 5)), read("PARKING\n21 GRU 2026\nod 9.05 do 11.05\nkwota 6 zł"))
        assertEquals(ParkingTicket(600, day, at(9, 5), day, at(11, 5)), read("PARKING\n21.12.2026 9:05 - 11:05\nRAZEM 6,00 PLN"))
        assertEquals(ParkingTicket(600, day, at(9, 5), day, at(11, 5)), read("PARKING\n21.12.2026\nCzas parkowania\nod 9:05 do 11:05\nKwota 6,00 zł"))
        assertEquals(ParkingTicket(600, day, at(9, 5), day, at(11, 5)), read("PARKOMAT\nStart: 21.12.26 9:05\nStop: 21.12.26 11:05\nNależność 6,00"))
        assertEquals(ParkingTicket(600, day, at(9, 5), day, at(11, 5)), read("PARKING\nOPLATA: 6.00 ZL\nCZAS ZAKUPU 9:05\nWAZNY DO:\n21.12.2026\n11:05"))
    }

    @Test
    fun `paragon z kasy parkingu`() {
        val receipt = """
            PRZYKŁADOWE PARKINGI SP. Z O.O.
            ul. Firmowa 3, 00-000 Miasto
            NIP 000-000-00-00
            PARKING DWORZEC
            2026-12-21 | 17:42
            PARAGON FISKALNY
            Usługa parkingowa | 1 x15,00 15,00A
            SPRZEDAŻ OPODATKOWANA A | 15,00
            PTU A 23,00% | 2,80
            SUMA PTU | 2,80
            SUMA PLN | 15,00
            GOTÓWKA | 20,00
            RESZTA | 5,00
        """
        assertEquals("ulica to siedziba firmy, więc jej nie bierze", ParkingTicket(1500, day, at(17, 42), place = "Parking Dworzec"), read(receipt))
        assertEquals(null, read(receipt)!!.description)
        assertEquals("sam paragon, bez słowa o parkingu", 1200L, read("2026-12-21 17:42\nUSŁUGA 12,00A\nSUMA PLN 12,00")!!.amountGr)
        assertEquals(
            "wjazd i wyjazd", ParkingTicket(800, day, at(14, 20), day, at(16, 5), "Galeria Przykład"),
            read("""
                GALERIA PRZYKŁAD
                Potwierdzenie zapłaty za parking
                Wjazd: | 21.12.2026 14:20
                Wyjazd: | 21.12.2026 16:05
                Czas postoju: | 1:45
                Do zapłaty: | 8,00 zł
                Wpłacono: | 10,00 zł
                Reszta: | 2,00 zł
            """),
        )
    }

    private val entry = """
        GALERIA PRZYKŁAD
        Parking podziemny
        BILET WJAZDOWY
        Wjazd | 21.12.2026
        14:20
        Opłać w kasie przed wyjazdem
    """

    @Test
    fun `bilet wjazdowy nie ma kwoty`() {
        assertEquals(ParkingTicket(null, day, at(14, 20), place = "Galeria Przykład", entry = true), read(entry))
        val reader = TicketReader(today)
        assertEquals("najpierw patrzy dłużej", listOf(null, null, null), List(3) { reader.add(printed(entry)) })
        assertEquals(true to null, reader.add(printed(entry))!!.run { entry to amountGr })
    }

    @Test
    fun `kara i cennik na bilecie wjazdowym to nie opłata`() {
        listOf(
            "W przypadku zgubienia biletu opłata wynosi 100 zł", "W przypadku zgubienia biletu\nopłata wynosi 100,00 zł", "Zagubienie biletu - 150 zł", "opłata dodatkowa\nw wysokości 150,00 zł", "Opłata karna 95 zł",
            "Każda następna godzina 4,00 zł", "Cena za dobę 45,00 zł", "Opłata 5,00 zł za godzinę",
        ).forEach { assertEquals(it, ParkingTicket(null, day, at(14, 20), entry = true), read("BILET WJAZDOWY\nWjazd 21.12.2026 14:20\n$it")) }
        assertEquals("a tu już zapłacono", 1000L, read("BILET WJAZDOWY\nWjazd 21.12.2026 14:20\nOpłacono 10,00 zł")!!.amountGr)
        assertEquals("kara obok prawdziwej opłaty", 1200L, read("$meter\n        Opłata dodatkowa za brak biletu 95,00 zł")!!.amountGr)
    }

    @Test
    fun `ulica i godziny strefy to nie data ani postój`() {
        listOf("ul. 3 Maja 5" to "ul. 3 Maja 5", "ul. 11 Listopada" to "ul. 11 Listopada", "UL. 15 SIERPNIA 8" to "ul. 15 Sierpnia 8", "ul. 3 Maja 26" to "ul. 3 Maja 26").forEach { (street, place) ->
            assertEquals(street, full.copy(place = place), read(meter.replace("ul. Przykładowa 12", street)))
        }
        listOf("STREFA PŁATNEGO PARKOWANIA 10:00-18:00", "poniedziałek-piątek 8:00-18:00", "Codziennie od 8:00 do 20:00", "Czas opłacony: 2:00", "Czas postoju:\n        2:00", "Czas na wyjazd 0:15").forEach {
            assertEquals(it, full, read(meter.replace("STREFA PŁATNEGO PARKOWANIA", "STREFA PŁATNEGO PARKOWANIA\n        $it")))
        }
        listOf("Opłać przed wyjazdem", "Proszę zachować do wyjazdu", "Położyć za szybą do kontroli").forEach {
            assertEquals(it, ParkingTicket(1200, day, at(14, 20)), read("PARKING\n$it\n21.12.2026 14:20\nOPŁATA 12,00 zł"))
        }
    }

    @Test
    fun `kilka dat w jednym wierszu i godziny z kropką po dacie`() {
        val stay = ParkingTicket(6000, day.minusDays(3), at(10, 0), day, at(12, 0))
        assertEquals(stay, read("PARKING\nWjazd 18.12.2026 10:00 Wyjazd 21.12.2026 12:00\nDO ZAPŁATY 60,00"))
        assertEquals("w dwóch kolumnach", stay, read("PARKING\nWjazd | Wyjazd\n18.12.2026 10:00 | 21.12.2026 12:00\nDO ZAPŁATY 60,00"))
        assertEquals("pod sobą", stay, read("PARKING\nWjazd | Wyjazd\n18.12.2026 | 21.12.2026\n10:00 | 12:00\nDO ZAPŁATY 60,00"))
        assertEquals(day to at(9, 5), read("PARKING\n21.12.2026 09.05\nOPŁATA 12,00")!!.run { date to start })
        assertEquals("bez roku", ParkingTicket(1200, day, null, day, at(16, 20)), read("PARKING\nWażny do 21.12 16:20\nOPŁATA 12,00"))
        assertEquals("data bez roku słowami", day to at(14, 20), read("PARKING\n21 grudnia 14:20\nOPŁATA 12,00")!!.run { date to start })
    }

    @Test
    fun `źle odczytana liczba nie staje się inną kwotą`() {
        listOf("OPŁATA l2,00 zł", "OPŁATA 1 2,00 zł", "SUMA PLN 1O,00", "OPŁATA 4 50 zł", "OPŁATA 450 zł", "Zapłacono 20,00 zł\nWydano reszty 8,00 zł", "Zapłacono 20,00 zł\nReszta\n8,00 zł", "Zapłacono 20,00 zł\nreszta 8,00", "Zapłacono 20,00 zł\nWydano 8,00 zł",
            "SUMA PIU 2,80", "Kwota blokady 100,00 zł", "Cena jedn. 4,00 zł", "Należność 8,00 zł\nDo zapłaty 0,00 zł").forEach {
            assertEquals(it, null, read("PARKING\n21.12.2026 14:20\n$it")?.amountGr)
        }
        listOf("OPŁATA 16:20 12,00 zł", "PLN12,00 opłata", "Parkowanie 1 x12,00 12,00A\nSUMA 12,00", "OPŁATA 12 zł").forEach { assertEquals(it, 1200L, read("PARKING\n21.12.2026 14:20\n$it")?.amountGr) }
    }

    @Test
    fun `adres strony, osoby i dziwne litery nie psują miejsca`() {
        listOf("www.x.pl Infolinia 22 000 00 00", "kontakt@x.pl www.x.pl", "Bilet dla os. niepełnosprawnych", "biuro@x.pl Zmyślona").forEach { assertEquals(it, null, read("PARKOMAT\n$it\n21.12.2026 14:20\nOPŁATA 12,00 zł")!!.place) }
        assertEquals("ul. Przykładowa", read("PARKOMAT\nİ UL. PRZYKŁADOWA\nOPŁATA 12,00 zł")!!.place)
    }

    @Test
    fun `daty z kreskami i odstępami liczą się raz`() {
        for (sign in listOf("-", " ", ".", "/")) {
            val (first, second) = listOf("21", "22").map { listOf(it, "12", "2026").joinToString(sign) }
            assertEquals(sign, listOf(day, at(14, 20), day.plusDays(1), at(16, 20)), read("PARKING\nOD $first 14:20 DO $second 16:20\nOPŁATA 12,00 zł")!!.run { listOf(date, start, endDate, end) })
        }
    }

    @Test
    fun `postój przez północ i na kilka dni`() {
        val night = read("PARKOWANIE\n21.12.2026\nOd 22:30\nWażny do 1:00\nOpłata 9,00 zł")!!
        assertEquals(ParkingTicket(900, day, at(22, 30), day.plusDays(1), at(1, 0)), night)
        assertEquals("Postój do 22.12, 1:00", night.description)
        val days = read("PARKING LOTNISKO\nWjazd 22.12.2026 8:00\nWażny do 29.12.2026 8:00\nOpłacono 180,00 zł")!!
        assertEquals(ParkingTicket(18000, LocalDate.of(2026, 12, 22), at(8, 0), LocalDate.of(2026, 12, 29), at(8, 0), "Parking Lotnisko"), days.copy(place = "Parking Lotnisko"))
        assertEquals("Postój do 29.12, 8:00", days.description)
    }

    @Test
    fun `woli nie podać kwoty, niż podać złą`() {
        assertEquals("dwie różne przy tym samym słowie", null, read("PARKING\n21.12.2026 14:20\nOPŁATA 12,00 zł\nOPŁATA 72,00 zł")?.amountGr)
        assertEquals("sama gotówka", null, read("PARKING\n21.12.2026 14:20\nZapłacono gotówką 20,00\nReszta 8,00")?.amountGr)
        assertEquals("cennik", null, read("PARKING\nCennik\nza 1 godz. 4,50 zł\nstawka dobowa 45,00 zł")?.amountGr)
        assertEquals("procent i data", null, read("PARKING 21.12.2026\nrabat 10,50%")?.amountGr)
        assertEquals("za mało i za dużo", null, read("PARKING\nOPŁATA 0,00 zł")?.amountGr)
        assertEquals("nie wiadomo, co to", null, read("2026-12-21 17:42\nKAWA 12,00 zł"))
        assertEquals("kwota w następnym wierszu", 1200L, read("PARKING\nDO ZAPŁATY\n12,00 zł")!!.amountGr)
        assertEquals("jedyna kwota na wydruku z parkingu", 1200L, read("PARKOMAT 7\n21.12.2026 14:20\n12,00 zł")!!.amountGr)
        assertEquals("godzina z kropką to nie kwota", 1200L, read("PARKING\nważny do 16.20 opłata 12,00 zł")!!.amountGr)
        assertEquals("data z przyszłości", null, read("PARKING 24.12.2026 14:20\nOPŁATA 12,00 zł")!!.date)
    }

    @Test
    fun `znane miejsce ma pierwszeństwo`() {
        assertEquals("Przykładowa", read(meter, "Przykładowa", "Inna")!!.place)
        assertEquals("nazwa ogólna to nie miejsce", null, read("PARKING PŁATNY NIESTRZEŻONY\n21.12.2026 14:20\nOPŁATA 12,00 zł")!!.place)
        assertEquals(null, read("GARAŻ PODZIEMNY\n21.12.2026 14:20\nOPŁATA 12,00 zł")!!.place)
        assertEquals("Parking przy Plaży", read("PARKING PRZY PLAŻY\n21.12.2026\nBilet całodniowy 30 zł")!!.place)
        assertEquals("al. Zmyślona 5a", read("PARKOMAT\nAL. ZMYŚLONA 5a\nOPŁATA 12,00 zł")!!.place)
    }

    @Test
    fun `liczy się to, co się powtarza`() {
        val reader = TicketReader(today)
        assertEquals("jedna klatka to za mało", null, reader.add(printed(meter)))
        assertEquals(full, reader.add(printed(meter)))
        assertEquals("pojedyncza pomyłka niczego nie zmienia", full, reader.add(printed(meter.replace("12,00", "72,00"))))
        val other = meter.replace("12,00", "15,00").replace("16:20", "17:00")
        repeat(8) { reader.add(printed(other)) }
        assertEquals("nowy bilet zastępuje poprzedni", 1500L to at(17, 0), reader.add(printed(other))!!.run { amountGr to end })
        assertEquals("kwota raz odczytana nie znika, gdy bilet wyjdzie z kadru", null, List(9) { reader.add(printed("PARKING\nWjazd 21.12.2026 14:20")) }.last())
        val flicker = TicketReader(today)
        val seen = List(8) { i -> flicker.add(printed(if (i % 2 == 0) meter else meter.replace("Początek | 14:20", "Początek"))) }.last()!!
        assertEquals("data zostaje, choć godzina miga", day to at(16, 20), seen.date to seen.end)
        val swapped = TicketReader(today).apply { repeat(4) { add(printed(meter)) } }
        val mixed = List(8) { swapped.add(printed(other)) }.filterNotNull().filter { it.amountGr == 1500L }
        assertEquals("nowa kwota nie dostaje czasu z poprzedniego biletu", setOf(at(17, 0)), mixed.mapNotNull { it.end }.toSet())
        assertEquals("bez kwoty na widoku czeka", null, TicketReader(today).run { List(4) { add(printed(meter.replace("OPŁATA | 12,00 zł", "OPŁATA | 1?,?0"))) }.last() })
    }

    @Test
    fun `przekrzywiony bilet daje to samo albo nic, nigdy inną kwotę`() {
        for (tenths in -80..80 step 5) {
            val ticket = TicketReader(today).read(printed(meter, tenths / 10.0))
            assertEquals("${tenths / 10.0} stopni", listOf(1200L, day, at(14, 20), at(16, 20)), ticket?.run { listOf(amountGr, date, start, end) })
        }
    }

    @Test
    fun `losowe bilety`() {
        var read = 0
        repeat(5_000) { seed ->
            val random = Random(seed)
            val amount = random.nextLong(5, 400) * 10
            val from = at(random.nextInt(6, 14), random.nextInt(60))
            val to = from.plusMinutes(random.nextLong(15, 540))
            val date = today.minusDays(random.nextLong(0, 200))
            val money = "${amount / 100}${listOf(",", ".").random(random)}${"${amount % 100}".padStart(2, '0')}"
            val dates = listOf("%2\$02d.%1\$02d.%3\$d", "%3\$d-%1\$02d-%2\$02d", "%2\$02d-%1\$02d-%3\$d").random(random).format(date.monthValue, date.dayOfMonth, date.year)
            val time = listOf({ t: LocalTime -> "%02d:%02d".format(t.hour, t.minute) }, { t -> "%d:%02d".format(t.hour, t.minute) }, { t -> "%02d:%02d:07".format(t.hour, t.minute) }).random(random)
            val rows = listOf(
                listOf("BILET PARKINGOWY", "STREFA PŁATNEGO PARKOWANIA", "PARKING").random(random),
                listOf("Data | $dates", dates, "Data: $dates").random(random),
                listOf("Od | ${time(from)}", "Początek | ${time(from)}", "Zakup: ${time(from)}", "Wjazd ${time(from)}").random(random),
                listOf("Ważny do | ${time(to)}", "WAŻNY DO\n${time(to)}", "Do | ${time(to)}", "Koniec postoju: ${time(to)}", "Parkowanie do ${time(to)}").random(random),
                listOf("OPŁATA | $money zł", "Kwota: $money PLN", "Zapłacono | $money", "DO ZAPŁATY\n$money zł", "SUMA PLN $money").random(random),
                listOf("Nr rej. XX 00001", "Parkomat 1234", "Tel. 000 000 000", "Czynne 8:00-20:00", "w tym VAT 23% 1,37", "Opłata dodatkowa 200,00 zł").random(random),
            ).let { if (random.nextBoolean()) it else listOf(it[0]) + it.drop(1).shuffled(random) }
            val ticket = TicketReader(today).read(printed(rows.joinToString("\n")))
            assertEquals("ziarno $seed:\n${rows.joinToString("\n")}\n", listOf(amount, date, from, to), ticket?.run { listOf(amountGr, this.date, start, end) })
            read++
        }
        assertTrue(read == 5_000)
    }
}
