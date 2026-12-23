package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Paragony są zmyślone; układ taki jak na wydrukach z różnych kas. */
class ReceiptReaderTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val stations = listOf("Przy obwodnicy", "Obwodnica", "Róg")

    /** Każdy napis to wiersz; „ | ” rozdziela kawałki, które aparat widzi osobno, w lekko różnej wysokości. */
    private fun lines(text: String): List<ScannedLine> = text.trimIndent().lines().flatMapIndexed { i, row ->
        row.split(" | ").mapIndexed { j, part -> ScannedLine(part.trim(), left = j * 300, top = i * 40 + j * 5, height = 30) }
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
        val text = simple.replace("SPRZEDAŻ OPODATKOWANA A | 268,13", "OPUST | -17,64").replace("SUMA PLN | 268,13", "SUMA PLN | 250,49")
        assertEquals(25049L, read(text)!!.amountGr)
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
    fun `stacja tylko z wcześniej wpisanych, najdokładniejsza`() {
        assertEquals(null, read(simple.replace("PRZY OBWODNICY", "NOWA"))!!.station)
        assertEquals("część słowa to za mało", null, ReceiptReader(today, listOf("Obwod")).read(lines(simple))!!.station)
        assertEquals("Przy obwodnicy", ReceiptReader(today, listOf("obwodnicy", "Przy obwodnicy")).read(lines(simple))!!.station)
    }

    @Test
    fun `pokazuje się po dwóch zgodnych klatkach i pamięta datę z wcześniejszej`() {
        val reader = ReceiptReader(today, stations)
        assertEquals(null, reader.add(lines(simple)))
        assertEquals(null, reader.add(emptyList()))
        val second = reader.add(lines(simple.replace("2026-12-21 | 17:42", "20?6-12")))
        assertEquals(LocalDate.of(2026, 12, 21) to LocalTime.of(17, 42), second!!.date to second.time)
        assertEquals("inny paragon zaczyna od nowa", null, reader.add(lines(simple.replace("44,10 l x6,08 | 268,13A", "20,00 l x6,00 | 120,00A").replace("268,13", "120,00"))))
    }
}
