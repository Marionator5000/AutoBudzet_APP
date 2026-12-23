package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Paragony są zmyślone; układ taki jak na wydrukach z różnych kas. */
class ReceiptReaderTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val stations = listOf("Przy obwodnicy", "Obwodnica", "Róg")

    /** Każdy napis to wiersz; „ | ” rozdziela lewą i prawą stronę, które aparat widzi osobno. [degrees] przekrzywia całość. */
    private fun lines(text: String, degrees: Double = 0.0): List<ScannedLine> = text.trimIndent().lines().flatMapIndexed { i, row ->
        val parts = row.split(" | ").map(String::trim)
        parts.mapIndexed { j, part ->
            val width = part.length * 15
            // Lewa strona zaczyna się od brzegu, a ostatni kawałek kończy przy prawym, jak na szerokim wydruku
            val x = if (j == 0) width / 2.0 else 800.0 * j / (parts.size - 1) - width / 2.0
            val y = i * 40 + j * 4.0
            val angle = Math.toRadians(degrees)
            val center = x * cos(angle) - y * sin(angle) to x * sin(angle) + y * cos(angle)
            ScannedLine(part, (center.first - width / 2).toInt(), (center.second - 15).toInt(), height = 30, width, slope = tan(angle))
        }
    }.shuffled(java.util.Random(1))

    private fun read(text: String) = ReceiptReader(today, stations).read(lines(text))

    private val simple = """
        STACJA PRZY OBWODNICY
        ul. Przykładowa 1, 00-000 Miasto
        NIP 000-000-00-00
        2026-12-21 | 17:42
        PARAGON FISKALNY
        BENZYNA 95
        44,10 l x6,08 | 268,13A
        SPRZEDAŻ OPODATKOWANA A | 268,13
        PTU A 23,00% | 50,14
        SUMA PTU | 50,14
        SUMA PLN | 268,13
        KARTA | 268,13
    """

    @Test
    fun `zwykły paragon`() {
        val receipt = Receipt(44100, 6080, 26813, LocalDate.of(2026, 12, 21), LocalTime.of(17, 42), "Przy obwodnicy")
        assertEquals(receipt, read(simple))
        assertEquals("kropki, odstępy i mnożenie gwiazdką", receipt, read(simple.replace("44,10 l x6,08 | 268,13A", "44.10 * 6.08 | 268. 13 A")))
        assertEquals("wartość w następnym wierszu", receipt, read(simple.replace("44,10 l x6,08 | 268,13A", "44,10 L x 6,08\n        268,13 A")))
    }

    @Test
    fun `trzy miejsca po przecinku i data w innym zapisie`() {
        val text = """
            PALIWA RÓG
            23-12-2026 07:05:33
            (Pb95) EFECTA 95 | 38,517 *6,199 | 238,77 A
            SUMA PLN 238,77
        """
        assertEquals(Receipt(38517, 6199, 23877, today, LocalTime.of(7, 5), "Róg"), read(text))
    }

    @Test
    fun `rabat - liczy się to, co zapłacono`() {
        assertEquals(25049L, read(discounted)!!.amountGr)
        assertEquals("minus z tyłu", 25049L, read(discounted.replace("-17,64", "17,64-"))!!.amountGr)
    }

    private val discounted = simple.replace("SPRZEDAŻ OPODATKOWANA A | 268,13", "OPUST | -17,64\n        SPRZEDAŻ OPODATKOWANA A | 250,49")
        .replace("SUMA PLN | 268,13", "SUMA PLN | 250,49").replace("KARTA | 268,13", "KARTA | 250,49")

    @Test
    fun `przekrzywiony paragon daje to samo albo nic, nigdy inną kwotę`() {
        for (tenths in -80..80 step 5) {
            val degrees = tenths / 10.0
            assertEquals("$degrees stopni, bez rabatu", 26813L, ReceiptReader(today, stations).read(lines(simple, degrees))?.amountGr)
            assertEquals("$degrees stopni, z rabatem", 25049L, ReceiptReader(today, stations).read(lines(discounted, degrees))?.amountGr)
        }
        // Aparat nie zawsze zna kierunek wiersza; wtedy wolno nie odczytać, ale nie wolno pomylić kwoty
        for (degrees in listOf(-4.0, -3.0, -2.0, 2.0, 3.0, 4.0)) {
            val blind = lines(discounted, degrees).map { it.copy(slope = 0.0) }
            assertEquals("$degrees", true, ReceiptReader(today, stations).read(blind)?.amountGr.let { it == null || it == 25049L })
        }
    }

    @Test
    fun `rabat, którego nie da się potwierdzić, to brak odczytu`() {
        val hotDog = "HOT DOG 1,000 x9,99 | 9,99B\n        OPUST"
        assertEquals("rabat i hot-dog", null, read(discounted.replace("OPUST", hotDog).replace("250,49", "260,48")))
        assertEquals("droższe zakupy niż rabat", null, read(discounted.replace("OPUST", hotDog).replace("250,49", "290,00")))
        assertEquals("sumy nie widać", null, read(discounted.lines().filterNot { "SUMA" in it || "KARTA" in it || "SPRZEDAŻ" in it }.joinToString("\n")))
        assertEquals("sama suma niższa, bez wydrukowanego rabatu", null, read(simple.replace("SUMA PLN | 268,13", "SUMA PLN | 250,49")))
    }

    @Test
    fun `bez sumy wystarczy powtórzona wartość, a faktura z ceną netto odpada`() {
        assertEquals(26813L, read(simple.lines().filterNot { "SUMA PLN" in it }.joinToString("\n"))!!.amountGr)
        assertEquals("wartość widać tylko raz", null, read("BENZYNA 95\n44,10 l x6,08 | 268,13A"))
        val invoice = "FAKTURA\nPb95 44,10 l x4,94 | 217,85\nWARTOŚĆ NETTO | 217,85\nPODATEK | 50,11\nSUMA PLN | 267,96"
        assertEquals(null, read(invoice))
        assertEquals("„netto” na zwykłym paragonie nie przeszkadza", 26813L, read(simple.replace("PTU A 23,00%", "NETTO A"))!!.amountGr)
    }

    @Test
    fun `inne płyny na litry i cena przed ilością`() {
        assertEquals(null, read("ADBLUE\n10,00 l x4,50 | 45,00A\nSUMA PLN | 45,00"))
        assertEquals("litry przy nazwie to nie litry przy liczbie", null, read("COLA 0,5L 3,000 x5,99 | 17,97A\nSUMA PLN | 17,97"))
        assertEquals(10000L to 6080L, read("ON\nCENA 6,08 ILOSC 10,00 | 60,80A\nSUMA PLN | 60,80")!!.run { volumeMl to priceMilli })
    }

    @Test
    fun `hot-dog i kawa na tym samym paragonie nie wchodzą do paliwa`() {
        val text = simple.replace("SPRZEDAŻ", "HOT DOG 1,000 x9,99 | 9,99B\n        KAWA 2,000 x8,50 | 17,00B\n        SPRZEDAŻ").replace("SUMA PLN | 268,13", "SUMA PLN | 295,12")
        assertEquals(26813L, read(text)!!.amountGr)
        assertEquals("sam hot-dog to nie tankowanie", null, read("HOT DOG 1,000 x9,99 | 9,99B\nSUMA PLN | 9,99"))
        assertEquals("ani dwie kawy", null, read("KAWA 2,000 x8,50 | 17,00B\nSUMA PLN | 17,00"))
        assertEquals("ani sześć napojów po 12,95", null, read("NAPOJ 6,000 x12,95 | 77,70A\nSUMA PLN | 77,70"))
        assertEquals("litry wystarczą, gdy nazwa paliwa jest nieczytelna", 26813L, read(simple.replace("BENZYNA 95", "B?NZ"))!!.amountGr)
    }

    @Test
    fun `gdy liczby się nie zgadzają, nie zgaduje`() {
        assertEquals(null, read(simple.replace("44,10", "44,70")))
        assertEquals(null, read("SUMA PLN | 268,13"))
        assertEquals(null, read(""))
    }

    @Test
    fun `data z przyszłości, sprzed lat i bez sensu przepada, a reszta zostaje`() {
        for (date in listOf("2026-12-24", "2019-12-21", "2026-13-45")) {
            val receipt = read(simple.replace("2026-12-21", date))!!
            assertEquals(date, null to 26813L, receipt.date to receipt.amountGr)
        }
    }

    @Test
    fun `godzina tylko z datą i nie z godzin otwarcia`() {
        val split = simple.replace("2026-12-21 | 17:42", "CZYNNE 6:00-22:00\n        2026-12-21").replace("KARTA | 268,13", "KARTA | 268,13\n        000123 | 17:42")
        assertEquals(LocalDate.of(2026, 12, 21) to LocalTime.of(17, 42), read(split)!!.run { date to time })
        assertEquals("krótki zapis roku", LocalDate.of(2026, 12, 21) to LocalTime.of(17, 42), read(simple.replace("2026-12-21", "21-12-26"))!!.run { date to time })
        assertEquals("rok z przodu", LocalDate.of(2026, 12, 21), read(simple.replace("2026-12-21", "26.12.21"))!!.date)
        assertEquals("bez daty nie ma godziny", null to null, read(simple.replace("2026-12-21", "21-??-26"))!!.run { date to time })
    }

    @Test
    fun `stacja tylko z wcześniej wpisanych, najdokładniejsza`() {
        assertEquals(null, read(simple.replace("PRZY OBWODNICY", "NOWA"))!!.station)
        assertEquals("krótka nazwa", "BP", ReceiptReader(today, listOf("BP")).read(lines(simple.replace("STACJA PRZY", "BP PRZY")))!!.station)
        assertEquals("część słowa to za mało", null, ReceiptReader(today, listOf("Obwod")).read(lines(simple))!!.station)
        assertEquals("Przy obwodnicy", ReceiptReader(today, listOf("obwodnicy", "Przy obwodnicy")).read(lines(simple))!!.station)
    }

    @Test
    fun `pokazuje się po dwóch zgodnych klatkach, a data też musi się powtórzyć`() {
        val reader = ReceiptReader(today, stations)
        assertEquals(null, reader.add(lines(simple)))
        assertEquals(null, reader.add(emptyList()))
        val second = reader.add(lines(simple.replace("2026-12-21 | 17:42", "20?6-12")))!!
        assertEquals("data z jednej klatki to za mało", 26813L to null, second.amountGr to second.date)
        assertEquals("błędny dzień z jednej klatki nie wygrywa", null, reader.add(lines(simple.replace("2026-12-21", "2026-12-11")))!!.date)
        assertEquals(LocalDate.of(2026, 12, 21) to LocalTime.of(17, 42), reader.add(lines(simple))!!.run { date to time })
        assertEquals("inny paragon zaczyna od nowa", null, reader.add(lines(simple.replace("44,10 l x6,08 | 268,13A", "20,00 l x6,00 | 120,00A").replace("268,13", "120,00"))))
    }
}
