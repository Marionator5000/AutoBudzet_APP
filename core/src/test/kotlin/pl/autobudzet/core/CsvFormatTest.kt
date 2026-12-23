package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class CsvFormatTest {
    private val categories = listOf(Category(1, "OC/AC", true), Category(9, "Narty; \"zima\"", false))
    private val today = LocalDate.of(2026, 12, 23)
    private val header = "rodzaj;data;godzina;przebieg_km;kwota_zl;cena_za_litr;litry;do_pelna;pominiete_poprzednie;stacja;kategoria;opis;warsztat;pozycje"

    private val entries = listOf(
        refuel(1, "11-08", 83056, 40.2, 24884).copy(priceMilli = 6190, time = LocalTime.of(7, 5), station = "Orlen; przy \"rondzie\""),
        refuel(2, "11-20", 83400, 21.337, 12802, full = false, missed = true).copy(priceMilli = 5999),
        expense(3, "11-21", 15900, category = 9, description = "Pierwszy wiersz\ndrugi wiersz"),
        expense(4, "11-22", 89000, category = 1, km = 0),
        service(5, "12-03", 83790, "Olej = 5W|30 \\ długi" to 26900L, "Myjnia" to 0L).copy(workshop = "Mechanik"),
    )

    private fun read(text: String) = CsvFormat.read(text.toByteArray(), FuelType.BENZYNA, today)

    private fun row(text: String) = read("$header\r\n$text\r\n")

    private fun problem(text: String): String {
        val result = row(text)
        assertEquals("zły wiersz nie jest wpisem", emptyList<CsvRow>(), result.rows)
        return result.problems.single()
    }

    @Test
    fun `zapis i odczyt oddaje te same wpisy`() {
        val result = CsvFormat.read(CsvFormat.write(entries, categories), FuelType.BENZYNA, today)
        assertEquals(emptyList<String>(), result.problems)
        assertEquals(entries.map { it.without() }, result.rows.map { it.entry })
        assertEquals(listOf(null, null, "Narty; \"zima\"", "OC/AC", null), result.rows.map { it.categoryName })
    }

    /** W pliku nie ma numerów wpisów ani kategorii. */
    private fun Entry.without() = when (this) {
        is Refuel -> copy(id = 0)
        is Expense -> copy(id = 0, categoryId = 0)
        is Service -> copy(id = 0)
    }

    @Test
    fun `plik otworzy się w polskim Excelu`() {
        val bytes = CsvFormat.write(entries.take(1), categories)
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        assertEquals(
            "$header\r\ntankowanie;2026-11-08;7:05;83056;248,84;6,19;40,20;tak;nie;\"Orlen; przy \"\"rondzie\"\"\";;;;\r\n",
            String(bytes, 3, bytes.size - 3),
        )
    }

    @Test
    fun `wpisy są zapisane od najstarszego`() {
        val text = String(CsvFormat.write(entries.reversed(), categories))
        assertTrue(text.indexOf("2026-11-08") < text.indexOf("2026-12-03"))
    }

    @Test
    fun `czyta też plik poprawiony ręcznie`() {
        val result = read("$header\n\ntankowanie; 21.12.2026 ;;84 320;268.13;6,08;;TAK;;;;;;\n;;;;;;;;;;;;;\nWydatek;3.12.2026;;;35;;;;;;Myjnia\n")
        assertEquals(emptyList<String>(), result.problems)
        val (refuel, expense) = result.rows.map { it.entry }
        assertEquals(refuel(0, "12-21", 84320, 44.1, 26813).copy(priceMilli = 6080), refuel)
        assertEquals(expense(0, "12-03", 3500, category = 0), expense)
    }

    @Test
    fun `kolumny mogą być w innej kolejności, a nieużywanych może nie być`() {
        val result = read("kategoria;kwota_zl;data;rodzaj\nParking;12,00;2026-11-17;wydatek\n")
        assertEquals(listOf(CsvRow(expense(0, "11-17", 1200, category = 0), "Parking")), result.rows)
        assertEquals(emptyList<String>(), result.problems)
    }

    @Test
    fun `serwis bez pozycji ma jedną o nazwie z opisu`() {
        assertEquals(listOf(ServiceItem("Wycieraczki", 9900)), (row("serwis;2026-05-05;;81200;99,00;;;;;;;Wycieraczki;;").rows.single().entry as Service).items)
        assertEquals(listOf(ServiceItem("Serwis", 0)), (row("serwis;2026-05-05;;81200;0;;;;;;;;;").rows.single().entry as Service).items)
    }

    @Test
    fun `zły wiersz jest wskazany z numerem, a reszta czytana`() {
        val result = read("$header\nwydatek;2026-11-17;;;12,00;;;;;;Parking;;;\nwydatek;21/12;;;12,00;;;;;;Parking;;;\nwydatek;2026-11-18;;;13,00;;;;;;Parking;;;\n")
        assertEquals(listOf("Wiersz 3: nieczytelna data „21/12”"), result.problems)
        assertEquals(listOf(1200L, 1300L), result.rows.map { it.entry.amountGr })
    }

    @Test
    fun `mówi, czego brakuje w wierszu`() {
        assertEquals("Wiersz 2: nieznany rodzaj „mandat”", problem("mandat;2026-11-17;;;12,00;;;;;;;;;"))
        assertEquals("Wiersz 2: data z przyszłości „2027-11-17”", problem("wydatek;2027-11-17;;;12,00;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: brakuje kategorii", problem("wydatek;2026-11-17;;;12,00;;;;;;;;;"))
        assertEquals("Wiersz 2: brakuje kwoty", problem("wydatek;2026-11-17;;;;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: nieczytelna kwota „12 zł”", problem("wydatek;2026-11-17;;;12 zł;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: kwota musi być większa od zera", problem("wydatek;2026-11-17;;;0;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: brakuje przebiegu", problem("tankowanie;2026-11-17;;;240;6,00;;;;;;;;"))
        assertEquals("Wiersz 2: nieczytelny przebieg „12,5”", problem("tankowanie;2026-11-17;;12,5;240;6,00;;;;;;;;"))
        assertEquals("Wiersz 2: potrzebne są dwie wartości: cena, kwota albo litry", problem("tankowanie;2026-11-17;;84000;240;;;;;;;;;"))
        assertEquals("Wiersz 2: w kolumnie do_pelna może być tylko „tak” albo „nie”", problem("tankowanie;2026-11-17;;84000;240;6,00;;może;;;;;;"))
        assertEquals("Wiersz 2: nieczytelna pozycja „Olej”", problem("serwis;2026-11-17;;84000;240;;;;;;;;;Olej"))
        assertEquals("Wiersz 2: pozycje dają razem 230,00 zł, a kwota to 240,00 zł", problem("serwis;2026-11-17;;84000;240;;;;;;;;;Olej=230,00"))
    }

    @Test
    fun `godzina także w zapisie Excela, z sekundami i zerem na początku`() {
        fun time(text: String) = row("wydatek;2026-11-17;$text;;12,00;;;;;;Parking;;;").rows.single().entry.time
        assertEquals(LocalTime.of(9, 5), time("9:05"))
        assertEquals(LocalTime.of(9, 5), time("09:05"))
        assertEquals(LocalTime.of(14, 18), time("14:18:59"))
        assertEquals(null, time(""))
        assertEquals("Wiersz 2: nieczytelna godzina „25:00”", problem("wydatek;2026-11-17;25:00;;12,00;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: nieczytelna godzina „rano”", problem("wydatek;2026-11-17;rano;;12,00;;;;;;Parking;;;"))
    }

    @Test
    fun `plik bez kolumny z godziną nadal działa`() {
        val old = header.replace("godzina;", "") + "\r\nwydatek;2026-11-17;;12,00;;;;;;Parking;;;\r\n"
        assertEquals(listOf(CsvRow(expense(0, "11-17", 1200, category = 0), "Parking")), read(old).rows)
    }

    @Test
    fun `nie zgaduje nieistniejącej daty`() {
        assertEquals("Wiersz 2: nieczytelna data „31.02.2026”", problem("wydatek;31.02.2026;;;12,00;;;;;;Parking;;;"))
        assertEquals("Wiersz 2: nieczytelna data „2026-02-30”", problem("wydatek;2026-02-30;;;12,00;;;;;;Parking;;;"))
    }

    @Test
    fun `tekst ze średnikiem bez cudzysłowu nie jest po cichu obcinany`() {
        assertEquals("Wiersz 2: kolumna warsztat nie dotyczy wpisu „wydatek”", problem("wydatek;2026-11-17;;;12,00;;;;;;Inne;Płyn; zimowy;"))
        assertEquals("Wiersz 2: za dużo pól; tekst ze średnikiem musi być w cudzysłowie", problem("serwis;2026-11-17;;84000;12,00;;;;;;;;Mechanik;Olej=12,00;coś"))
        assertEquals("Wiersz 2: kolumna opis nie dotyczy serwisu z pozycjami", problem("serwis;2026-11-17;;84000;12,00;;;;;;;uwaga;;Olej=12,00"))
    }

    @Test
    fun `zły plik daje jeden czytelny problem`() {
        assertEquals(listOf("Plik jest pusty."), read("").problems)
        assertEquals(listOf("Brakuje kolumny kwota_zl."), read("rodzaj;data\nwydatek;2026-11-17\n").problems)
        assertEquals(listOf("Nieznana kolumna „koszt”."), read("rodzaj;data;kwota_zl;koszt\nwydatek;2026-11-17;;1;1\n").problems)
        assertEquals(listOf("Kolumna data jest w pliku dwa razy."), read("rodzaj;data;kwota_zl;data\n").problems)
        assertEquals(listOf("To nie jest plik CSV zapisany jako UTF-8."), CsvFormat.read(byteArrayOf(0x50, 0x4B, 0x03, 0xFF.toByte()), FuelType.BENZYNA, today).problems)
        assertEquals(listOf("W wierszu 2 brakuje końca cudzysłowu."), read("$header\nwydatek;2026-11-17;;;1;;;;;;\"Parking;;;\n").problems)
    }
}
