package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Paragony są zmyślone; układ taki jak na wydrukach z różnych kas. */
class ReceiptReaderTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val stations = listOf("Przy obwodnicy", "Obwodnica", "Róg")

    private fun read(text: String) = ReceiptReader(today, stations).read(printed(text))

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
            assertEquals("$degrees stopni, bez rabatu", 26813L, ReceiptReader(today, stations).read(printed(simple, degrees))?.amountGr)
            assertEquals("$degrees stopni, z rabatem", 25049L, ReceiptReader(today, stations).read(printed(discounted, degrees))?.amountGr)
        }
        // Aparat nie zawsze zna kierunek wiersza; wtedy wolno nie odczytać, ale nie wolno pomylić kwoty
        for (degrees in listOf(-4.0, -3.0, -2.0, 2.0, 3.0, 4.0)) {
            val blind = printed(discounted, degrees).map { it.copy(slope = 0.0) }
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
    fun `własna nazwa stacji z historii wygrywa z adresem`() {
        assertEquals("Przykładowa 1, Miasto", read(simple.replace("PRZY OBWODNICY", "NOWA"))!!.station)
        assertEquals("sama sieć, gdy adresu nie widać", "BP", ReceiptReader(today, listOf("BP")).read(printed(simple.replace("STACJA PRZY OBWODNICY", "BP 24H").replace("ul. Przykładowa 1, 00-000 Miasto", "")))!!.station)
        assertEquals("część słowa to za mało", "Przykładowa 1, Miasto", ReceiptReader(today, listOf("Obwod")).read(printed(simple))!!.station)
        assertEquals("Przy obwodnicy", ReceiptReader(today, listOf("obwodnicy", "Przy obwodnicy")).read(printed(simple))!!.station)
    }

    /** Dwa adresy u góry, litry bez przecinka i inne zakupy, jak na paragonach z dużych sieci. */
    private val chain = """
        ORLEN
        ORLEN S.A.
        00-411 STOLICA, UL.FABRYCZNA 7
        STACJA PALIW NR 1234 W MIASTECZKU
        UL. KWIATOWA 76, 00-200 MIASTECZKO
        BDO 000000000
        NIP: 000-00-00-000 | W000000
        PARAGON F ISKALNY
        EFECTA 95 CN27101245 (B)D(1) 19*6.04 114.76B
        Sprzedaż opodatkowana B: | 114.76
        Kwota PTU B 8% | 8.50
        SUMA PTU | 8.50
        SUMA: | PLN 114.76
        DO ZAPŁATY: | 114.76
        Karta: | 114.76
        F000000 #  14\K3 Kasjer:58  10-11-2026 15:30
        Suma punktów: | 18 318
    """

    @Test
    fun `duża sieć - adres stacji, a nie siedziby, i litry bez przecinka`() {
        assertEquals(Receipt(19000, 6040, 11476, LocalDate.of(2026, 11, 10), LocalTime.of(15, 30), "Orlen, Kwiatowa 76, Miasteczko"), read(chain))
        val washer = chain.replace("EFECTA 95 CN27101245 (B)D(1) 19*6.04 114.76B", "PŁYN ZIMOWY 3L (A) 1*41.99 | 41.99A\n        EFECTA 95 CN27101245 (B)D(3) 17.86*5.99\n        | 106.98B")
            .replace("PLN 114.76", "PLN 148.97").replace("| 114.76", "| 148.97")
        assertEquals("płyn do spryskiwaczy nie wchodzi do paliwa", Triple(17860L, 5990L, 10698L), read(washer)!!.run { Triple(volumeMl, priceMilli, amountGr) })
        assertEquals("trzy kawy pod paliwem to nie paliwo", 11476L, read(chain.replace("114.76B", "114.76B\n        KAWA 3*8.50 25.50B").replace("PLN 114.76", "PLN 140.26"))!!.amountGr)
    }

    private fun station(vararg rows: String, known: List<String> = emptyList()) = StationReader(known).read(rows.toList() + "PARAGON FISKALNY" + "ul. Reklamowa 5, 00-999 Inne")

    @Test
    fun `adres stacji w różnych układach`() {
        assertEquals("ulica i miasto osobno", "Shell, al. Długa 7A, Nowe Miasto", station("SHELL POLSKA SP. Z O.O.", "UL. CENTRALNA 1, 00-100 STOLICA", "STACJA PALIW SHELL 01", "AL. DŁUGA 7A", "00-300 NOWE MIASTO"))
        assertEquals("miasto przed ulicą", "BP, Krótka 3, Wioska", station("BP EUROPA SE", "00-100 STOLICA UL. CENTRALNA 1", "BP WIOSKA", "00-301 WIOSKA", "UL. KRÓTKA 3"))
        assertEquals("mała stacja z jednym adresem", "Polna 12, Wioska-Kolonia", station("PALIWA KOWALSCY SP. J.", "ul. Polna 12, 00-302 WIOSKA-KOLONIA"))
        assertEquals("wieś bez ulic", "Moya, Wioska 5", station("MOYA", "00-100 STOLICA, UL. CENTRALNA 1", "STACJA PALIW", "WIOSKA 5, 00-302 WIOSKA"))
        assertEquals("liczba w nazwie ulicy i rzymska", "Orlen, Jana Pawła II 14, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. JANA PAWŁA II 14, 00-200 MIASTECZKO"))
        assertEquals("Orlen, 3 Maja 14/2, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. 3 MAJA 14/2, 00-200 MIASTECZKO"))
        assertEquals("blade kreski i kropki", "Orlen, Kwiatowa 76, Miasteczko", station("ORLEN S.A.", "00 411 STOLICA, UL .FABRYCZNA 7", "STACJA PALIW NR 1", "UL . KWIATOWA 76, 00 200 MIASTECZKO"))
    }

    @Test
    fun `blady wydruk - prawdziwe pomyłki aparatu`() {
        val faint = chain.replace("19*6.04 114.76B", "16. 21 *5 89\n        | 95.488").replace("EFECTA", "IFECIA").replace("114.76", "95.48").replace("10-11-2026", "10-11 2026")
        assertEquals(Receipt(16210, 5890, 9548, LocalDate.of(2026, 11, 10), LocalTime.of(15, 30), "Orlen, Kwiatowa 76, Miasteczko"), read(faint))
        assertEquals(16210L, read(faint.replace("16. 21 *5 89", "16 21*5.89"))!!.volumeMl)
        assertEquals("ostatnia cyfra źle odczytana w jednym miejscu", 11476L, read(chain.replace("114.76B", "114.78B"))!!.amountGr)
        val little = faint.replace("16. 21 *5 89", "8.39*5 58").replace("95.488", "46.82B").replace("95.48", "46.82")
        assertEquals("mało litrów: pierwsze na wydruku są litry, a nie cena", 8390L to 5580L, read(little)!!.run { volumeMl to priceMilli })
        assertEquals("a gdy się nie zgadza, to nic", null, read(faint.replace("16. 21 *5 89", "16. 21 *5 69")))
    }

    @Test
    fun `nazwy miast i ulic odzyskują polskie litery i zgubione kawałki`() {
        fun chainStation(address: String) = station("ORLEN S.A.", "09 411 P OCK, M .CHHMIKOW 7", "SIACJA PAL IW NR 1 W", address)
        assertEquals("Orlen, Mickiewicza 76, Łódź", chainStation("U. M ICKIEWICZA 76, 90-200 LODZ"))
        assertEquals("Orlen, Łukasiewicza 15, Rzeszów", chainStation("U. UKASIEWICZA 15, 35 400 RZESZOW"))
        assertEquals("Orlen, Słowackiego 3, Radomsko", chainStation("UL. SEOWACKIEGO 3, 97-500 RADONSKO"))
        assertEquals("Orlen, Mickiewicza 3, Radomsko", chainStation("UL. MICKIEWICZA 3, 97-5O0 RADOMSKO"))
        assertEquals("Orlen, Polna 8, Ciechanów", chainStation("UI. POLNA 8, 06-400 CECHANOW"))
        assertEquals("nieznane nazwy zostają", "Orlen, Zmyślna 8, Nibylandia", chainStation("UL. ZMYŚLNA 8, 06-400 NIBYLANDIA"))
        assertEquals("podobne miasto z drugiego końca kraju to nie literówka", "Orlen, Polna 8, Radonsko", chainStation("UL. POLNA 8, 06-400 RADONSKO"))
    }

    @Test
    fun `prawdziwa nazwa nie zamienia się w podobną`() {
        for (street in listOf("Rolna", "Polna", "Lisowa", "Lipowa", "Płaska", "Śląska", "Włocławska", "Wrocławska", "Dolna", "Górna", "Miejska", "Wiejska"))
            assertEquals("Orlen, $street 5, Kutno", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. ${street.uppercase()} 5, 99-300 KUTNO", known = listOf("Orlen, Polna 5, Kutno", "Orlen, Górna 5, Kutno", "Orlen, Wiejska 5, Kutno")))
        for ((town, code) in listOf("Dubin" to "63-930", "Jankowo" to "88-170", "Lubiń" to "64-010", "Stawno" to "76-004", "Iława" to "14-200", "Mława" to "06-500"))
            assertEquals("Orlen, Polna 5, $town", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. POLNA 5, $code ${town.uppercase()}", known = listOf("Orlen, Polna 5, Gubin")))
        val before = listOf("Orlen Iława", "Orlen, Warszawska 7, Iława", "Orlen, Polna 72, Kutno", "Moya, Polna 5, Kutno", "Wioska")
        assertEquals("Orlen, Warszawska 7, Mława", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. WARSZAWSKA 7, 06-500 MŁAWA", known = before))
        assertEquals("MOL, Polna 5, Kutno", station("MOL POLSKA", "STACJA PALIW MOL", "UL. POLNA 5, 99-300 KUTNO", known = before))
    }

    @Test
    fun `nazwa miasta kończy się przed następnym słowem`() {
        assertEquals("Orlen, Krótka 3, Wioska", station("ORLEN S.A.", "STACJA PALIW NR 1", "00-301 WIOSKA UL. KRÓTKA 3"))
        assertEquals("Orlen, Kwiatowa 76, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "00-200 MIASTECZKO. UL. KWIATOWA 76"))
        assertEquals("Orlen, Polna 5, Wioska", station("ORLEN S.A.", "STACJA PALIW NR 1", "ul. Polna 5, 00-302 WIOSKA NIP 000-000 TEL. 24 000"))
        assertEquals("Polna 5, Wioska", station("STACJA PALIW UL. POLNA 5, 00-302 WIOSKA", "Kapitał 50 000 PLN"))
        assertEquals("Polna 5/7A, Wioska", station("ADRES: UL. POLNA 5/7A, 00-302 WIOSKA"))
        assertEquals("inicjał zostaje osobno", "J Zmyślonego 5, Wioska", station("UL. J ZMYŚLONEGO 5, 00-302 WIOSKA"))
        assertEquals("numer kasy to nie kod", null, station("KASA 12345 KASJER JAN"))
        assertEquals("sama wieś bez sieci to nie nazwa stacji", null, station("PALIWA", "00-302 WIOSKA"))
    }

    @Test
    fun `siedziby sieci nie podaje jako stacji`() {
        assertEquals("nie miasto z siedziby", "Shell, Długa 7, Nowe Miasto", station("SHELL POLSKA", "UL. CENTRALNA 1", "00-100 STOLICA", "STACJA PALIW", "UL. DŁUGA 7", "O0-3OO NOWE MIASTO"))
        assertEquals("Shell, Długa 7", station("SHELL POLSKA", "UL. CENTRALNA 1", "00-100 STOLICA", "STACJA PALIW", "UL. DŁUGA 7", "?? NOWE MIASTO"))
        assertEquals("nazwa firmy to nie nazwa stacji", "Długa 7, Wioska", station("STACJE PALIW KOWALSCY SP. Z O.O.", "UL. CENTRALNA 1, 00-100 STOLICA", "UL. DŁUGA 7, 00-302 WIOSKA"))
        assertEquals("źle odczytana sieć", null, station("0RLEN S.A.", "00-411 STOLICA, UL.FABRYCZNA 7"))
        assertEquals("nieznana duża firma", null, station("WIELKA SIEĆ S.A.", "00-411 STOLICA, UL.FABRYCZNA 7"))
        assertEquals("siedziba w kilku wierszach", null, station("SHELL POLSKA", "UL. CENTRALNA 1", "LOK. 5", "00-100 STOLICA"))
        assertEquals(null, station("ORLEN S.A.", "00-411 STOLICA, UL.FABRYCZNA 7"))
        assertEquals("adres stacji nieczytelny", null, station("ORLEN S.A.", "00-411 STOLICA, UL.FABRYCZNA 7", "STACJA PALIW NR 1234 W MIASTECZKU", "U? KW?AT? 76"))
        assertEquals(null, station("ORLEN", "BDO 000000000"))
    }

    @Test
    fun `drobna pomyłka w odczycie nie tworzy drugiej stacji`() {
        val known = listOf("Orlen", "Orlen, Kwiatowa 76, Miasteczko", "Orlen, Kwiatowa 7, Miasteczko")
        assertEquals("Orlen, Kwiatowa 76, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. KWIAIOWA 76, 00-200 MIASTECZK0", known = known))
        assertEquals("siódemka jak dwójka", "Orlen, Kwiatowa 76, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. KWIATOWA 26, 00-200 MIASTECZKO", known = known))
        assertEquals("inny numer to inna stacja", "Orlen, Kwiatowa 78, Miasteczko", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. KWIATOWA 78, 00-200 MIASTECZKO", known = known))
        assertEquals("poprawiona ręcznie nazwa zostaje", "Orlen, Łąkowa 5, Płonne", station("ORLEN S.A.", "STACJA PALIW NR 1", "UL. LAKOWA 5, 00-200 PLONNE", known = listOf("Orlen, Łąkowa 5, Płonne")))
    }

    @Test
    fun `adres to ten, który powtarza się najczęściej`() {
        val reader = ReceiptReader(today, emptyList())
        assertEquals(null, reader.add(printed(chain.replace("KWIATOWA 76", "KWIATOWA 16"))))
        assertEquals("dwa różne odczyty niczego nie rozstrzygają", null, reader.add(printed(chain))!!.station)
        reader.add(printed(chain))
        assertEquals("Orlen, Kwiatowa 76, Miasteczko", reader.add(printed(chain.replace("KWIATOWA", "KWIATQWA")))!!.station)
    }

    @Test
    fun `sama sieć z historii nie wygrywa z adresem`() {
        val reader = ReceiptReader(today, listOf("Orlen"))
        val blurred = printed(chain.replace("UL. KWIATOWA 76, 00-200 MIASTECZKO", "U? K?IA??WA"))
        repeat(3) { reader.add(blurred) }
        assertEquals("Orlen", reader.add(blurred)!!.station)
        reader.add(printed(chain))
        assertEquals("Orlen, Kwiatowa 76, Miasteczko", reader.add(printed(chain))!!.station)
    }

    @Test
    fun `inne rzeczy z litrami albo z „95” w nazwie to nie paliwo`() {
        assertEquals(null, read("ADBLUE PLYN KATALITYCZNY\nDO SILNIKOW DIESEL 10,00 L x4,50 | 45,00A\nSUMA PLN | 45,00"))
        val unreadable = chain.replace("EFECTA 95 CN27101245 (B)D(1) 19*6.04 114.76B", "EF?C?A 9? C?2??01245 1?*6.0? 114.76B\n        BATON 95 G 4*3.99 | 15.96B").replace("PLN 114.76", "PLN 130.72")
        assertEquals(null, read(unreadable))
        assertEquals(null, read(unreadable.replace("BATON 95 G", "DODATEK DO DIESEL")))
    }

    @Test
    fun `pokazuje się po dwóch zgodnych klatkach, a data też musi się powtórzyć`() {
        val reader = ReceiptReader(today, stations)
        assertEquals(null, reader.add(printed(simple)))
        assertEquals(null, reader.add(emptyList()))
        val second = reader.add(printed(simple.replace("2026-12-21 | 17:42", "20?6-12")))!!
        assertEquals("data z jednej klatki to za mało", 26813L to null, second.amountGr to second.date)
        assertEquals("błędny dzień z jednej klatki nie wygrywa", null, reader.add(printed(simple.replace("2026-12-21", "2026-12-11")))!!.date)
        assertEquals(LocalDate.of(2026, 12, 21) to LocalTime.of(17, 42), reader.add(printed(simple))!!.run { date to time })
        assertEquals("inny paragon zaczyna od nowa", null, reader.add(printed(simple.replace("44,10 l x6,08 | 268,13A", "20,00 l x6,00 | 120,00A").replace("268,13", "120,00"))))
    }
}
