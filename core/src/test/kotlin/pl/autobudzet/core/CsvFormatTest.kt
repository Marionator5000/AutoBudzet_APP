package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class CsvFormatTest {
    private val categories = BuiltInCategories.all + Category(9001, "Narty; \"zima\"", false, parentId = 8000)
    private val today = LocalDate.of(2026, 12, 23)
    private val current = "rodzaj;data;godzina;przebieg_km;kwota_zl;kategoria;podkategoria;opis;miejsce;wpis;cena_za_litr;litry;do_pelna;pominiete_poprzednie;stacja"

    /** Pliki z wersji 0.008; muszą się wczytywać zawsze. */
    private val header = "rodzaj;data;godzina;przebieg_km;kwota_zl;cena_za_litr;litry;do_pelna;pominiete_poprzednie;stacja;kategoria;opis;warsztat;pozycje"

    private val invoice = Expense(
        5, 1, day("12-03"), 83790,
        listOf(ExpenseItem(4002, 38000, "5W30; długi"), ExpenseItem(4000, 0, "Myjnia"), ExpenseItem(5003, 20000)), "Mechanik", LocalTime.of(16, 40),
    )
    private val entries = listOf(
        refuel(1, "11-08", 83056, 40.2, 24884).copy(priceMilli = 6190, time = LocalTime.of(7, 5), station = "Orlen; przy \"rondzie\""),
        refuel(2, "11-20", 83400, 21.337, 12802, full = false, missed = true).copy(priceMilli = 5999),
        expense(3, "11-21", 15900, category = 9001, description = "Pierwszy wiersz\ndrugi wiersz"),
        expense(4, "11-22", 89000, km = 0), invoice, invoice.copy(id = 6, date = day("12-04")),
    )

    private val cars = listOf(Car(1, "Moje auto", FuelType.BENZYNA, 0), Car(2, "Drugie auto", FuelType.DIESEL, 0, uid = "b"))

    private fun read(text: String) = CsvFormat.read(text.toByteArray(), cars, cars[0], today)

    private fun row(text: String) = read("$header\r\n$text\r\n")

    private fun problem(text: String): String {
        val result = row(text)
        assertEquals("zły wiersz nie jest wpisem", emptyList<CsvRow>(), result.rows)
        return result.problems.single()
    }

    @Test
    fun `zapis i odczyt oddaje te same wpisy i kategorie`() {
        val result = CsvFormat.read(CsvFormat.write(entries, categories, cars), cars, cars[0], today)
        assertEquals(emptyList<String>(), result.problems)
        assertEquals(false, result.oldCategories)
        assertEquals(entries.map { it.without() }, result.rows.map { it.entry })
        assertEquals(
            listOf(
                emptyList(), emptyList(), listOf(CategoryPath("Akcesoria i wyposażenie", "Narty; \"zima\"")), listOf(CategoryPath("Ubezpieczenie i formalności", "Ubezpieczenie")),
                listOf(CategoryPath("Serwis i naprawy", "Wymiana oleju"), CategoryPath("Serwis i naprawy", null), CategoryPath("Opony i koła", "Wymiana sezonowa")),
            ),
            result.rows.take(5).map { it.paths },
        )
        assertEquals("po dopasowaniu nazw wszystko już jest", emptyList<Entry>(), planImport(result.rows, entries, categories).add)
    }

    /** W pliku nie ma numerów wpisów ani kategorii. */
    private fun Entry.without() = when (this) {
        is Refuel -> copy(id = 0)
        is Expense -> copy(id = 0, items = items.map { it.copy(categoryId = 0) })
    }

    @Test
    fun `plik otworzy się w polskim Excelu, a każda pozycja ma swój wiersz`() {
        val bytes = CsvFormat.write(listOf(entries[0], entries[3], invoice), categories, cars)
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        assertEquals(
            listOf(
                "auto;$current",
                "Moje auto;tankowanie;2026-11-08;7:05;83056;248,84;Paliwo i ładowanie;Benzyna;;;;6,19;40,20;tak;nie;\"Orlen; przy \"\"rondzie\"\"\"",
                "Moje auto;wydatek;2026-11-22;;0;890,00;Ubezpieczenie i formalności;Ubezpieczenie;;;;;;;;",
                "Moje auto;wydatek;2026-12-03;16:40;83790;380,00;Serwis i naprawy;Wymiana oleju;\"5W30; długi\";Mechanik;1;;;;;",
                "Moje auto;wydatek;2026-12-03;16:40;83790;0,00;Serwis i naprawy;;Myjnia;Mechanik;1;;;;;",
                "Moje auto;wydatek;2026-12-03;16:40;83790;200,00;Opony i koła;Wymiana sezonowa;;Mechanik;1;;;;;",
                "",
            ),
            String(bytes, 3, bytes.size - 3).split("\r\n"),
        )
    }

    @Test
    fun `pozycje jednego wpisu muszą mieć ten sam dzień i przebieg`() {
        val result = read("$current\nwydatek;2026-12-03;;83790;10,00;Inne;;;;1;;;;;\nwydatek;2026-12-04;;83790;10,00;Inne;;;;1;;;;;\n")
        assertEquals(listOf("Wiersz 3: pozycje wpisu 1 mają różne auta, daty, godziny, przebiegi albo miejsca"), result.problems)
    }

    @Test
    fun `każdy wpis wraca do swojego auta, z jego paliwem`() {
        val second = listOf(refuel(7, "11-09", 150000).copy(carId = 2, fuel = FuelType.DIESEL), expense(8, "11-21", 700).copy(carId = 2))
        val result = CsvFormat.read(CsvFormat.write(entries + second, categories, cars), cars, cars[1], today)
        assertEquals(emptyList<String>(), result.problems)
        assertEquals((entries + second).map { it.without() }.toSet(), result.rows.map { it.entry }.toSet())
    }

    @Test
    fun `wiersz bez nazwy auta należy do wybranego`() {
        val text = "auto;rodzaj;data;kwota_zl;kategoria\n;wydatek;2026-11-17;12;Parking\n moje AUTO ;wydatek;2026-11-18;13;Parking\n"
        val result = CsvFormat.read(text.toByteArray(), cars, cars[1], today)
        assertEquals(listOf(2L, 1L), result.rows.map { it.entry.carId })
    }

    @Test
    fun `nieznane auto to jeden komunikat, a nie błąd w każdym wierszu`() {
        val text = "auto;rodzaj;data;kwota_zl;kategoria\nTrzecie;wydatek;2026-11-17;12;Parking\nTrzecie;wydatek;2026-11-18;13;Parking\n"
        val result = CsvFormat.read(text.toByteArray(), cars, cars[0], today)
        assertEquals(listOf("Nie ma auta „Trzecie”. Dodaj je w aplikacji albo popraw nazwę w pliku."), result.problems)
        assertEquals(emptyList<CsvRow>(), result.rows)
        val twins = listOf(cars[0], cars[0].copy(id = 2, uid = "b"))
        assertEquals(1, CsvFormat.read(text.replace("Trzecie", "Moje auto").toByteArray(), twins, twins[0], today).problems.size)
    }

    @Test
    fun `wpisy są zapisane od najstarszego`() {
        val text = String(CsvFormat.write(entries.reversed(), categories, cars))
        assertTrue(text.indexOf("2026-11-08") < text.indexOf("2026-12-03"))
    }

    @Test
    fun `plik z wersji 0_008 - serwis staje się wydatkiem z pozycjami`() {
        val result = row("serwis;2026-12-03;16:40;83790;309,30;;;;;;;;Mechanik;Olej \\= 5W\\|30 \\\\ długi=269,00|Filtr=40,30")
        assertEquals(true, result.oldCategories)
        val expected = Expense(0, 1, day("12-03"), 83790, listOf(ExpenseItem(0, 26900, "Olej = 5W|30 \\ długi"), ExpenseItem(0, 4030, "Filtr")), "Mechanik", LocalTime.of(16, 40))
        assertEquals(CsvRow(expected, List(2) { CategoryPath("Serwis i naprawy", null) }), result.rows.single())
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
        assertEquals(listOf(CsvRow(expense(0, "11-17", 1200, category = 0), listOf(CategoryPath("Parking", null)))), result.rows)
        assertEquals(emptyList<String>(), result.problems)
    }

    @Test
    fun `serwis bez pozycji ma jedną, z opisem albo bez`() {
        assertEquals(listOf(ExpenseItem(0, 9900, "Wycieraczki")), (row("serwis;2026-05-05;;81200;99,00;;;;;;;Wycieraczki;;").rows.single().entry as Expense).items)
        assertEquals(listOf(ExpenseItem(0, 0)), (row("serwis;2026-05-05;;81200;0;;;;;;;;;").rows.single().entry as Expense).items)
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
        assertEquals(listOf(CsvRow(expense(0, "11-17", 1200, category = 0), listOf(CategoryPath("Parking", null)))), read(old).rows)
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
        assertEquals(listOf("To nie jest plik CSV zapisany jako UTF-8."), CsvFormat.read(byteArrayOf(0x50, 0x4B, 0x03, 0xFF.toByte()), cars, cars[0], today).problems)
        assertEquals(listOf("W wierszu 2 brakuje końca cudzysłowu."), read("$header\nwydatek;2026-11-17;;;1;;;;;;\"Parking;;;\n").problems)
    }
}
