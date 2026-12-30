package pl.autobudzet.core

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceReaderTest {
    private fun refuel(text: String) = VoiceReader.refuel(text, listOf("Przy obwodnicy", "Orlen"))
    private val full = SpokenRefuel(84320, 6080, 44100, 26813)

    @Test
    fun `przykład właściciela`() =
        assertEquals(SpokenRefuel(2345, 4560, 46000, 24500), refuel("2345 km przebiegu, 4,56 za litr, 46 litrów, 245 zł"))

    @Test
    fun `to samo tankowanie na wiele sposobów`() {
        listOf(
            "84320 kilometrów przebiegu 6,08 za litr 44,10 litra 268,13 zł",
            "268,13 zł 44,10 l 6,08 zł za litr 84320 km",
            "przebieg 84320 cena 6,08 litry 44,10 kwota 268,13",
            "za litr 6,08 litrów 44,10 kwota 268,13 przebieg 84320",
            "przebieg 84 320 km cena za litr 6 zł 8 gr 44,10 litra razem 268 zł 13 gr",
            "6 zł 8 groszy za litr, 44 przecinek 10 litra, 84320 kilometrów, za 268 zł 13",
            "Przebieg 84 tysiące 320, 6:08 za litr, 44 przecinek 10 litra, zapłaciłem 268 złotych 13 groszy",
            "84.320 km, 6.08 zł/l, 44.10 l, 268.13 zł",
            "osiemdziesiąt cztery tysiące trzysta dwadzieścia kilometrów sześć zero osiem za litr czterdzieści cztery dziesięć litra dwieście sześćdziesiąt osiem trzynaście złotych",
            "stan licznika 84320 608 za litr 4410 litra kwota 268 13",
            "84320km 6,08 za litr 44,10l 268,13zł",
        ).forEach { assertEquals(it, full, refuel(it)) }
    }

    @Test
    fun `cena za litr mówiona potocznie`() {
        val noKm = full.copy(km = null)
        listOf(
            "44,1 litra po 6,08 zł za 268,13 zł", "44,1 litra po 6,08 kwota 268,13", "cena litra 6,08 44,1 litra kwota 268,13", "cena paliwa 6,08 kwota 268,13 44,1 l", "cena za litr 6,08 zł ilość paliwa 44,1 l kwota 268,13 zł",
            "6,08 za jeden litr 44,1 litra 268,13 zł", "6,08 za 1 litr 44,1 litra 268,13 zł", "6 złotych i 8 groszy za litr 44,1 litra za 268 złotych i 13 groszy", "litr po 6,08 44,1 litra razem 268,13",
            "litr kosztował 6,08 zatankowałem 44,1 litra zapłaciłem 268,13", "6,08 zł litr 44,1 litra 268,13 zł", "6,08 zł/l 44,1 l 268,13 zł", "zatankowałem do pełna 44,1 litra po 6,08 zapłaciłam 268,13 zł",
            "benzyna 95 44,1 litra 6,08 za litr 268,13 zł", "Pb95 44,1 l 6,08 zł/l 268,13 zł", "44,1 litra benzyny 95 po 6 zł 8 gr do zapłaty 268,13", "zatankowałem za 268,13 zł 44,1 litra 6,08 za litr",
            "olej napędowy 44,1 litra w cenie 6,08 zł za litr koszt 268,13 zł",
        ).forEach { assertEquals(it, noKm.copy(full = if ("do pełna" in it) true else null), refuel(it)) }
        assertEquals(SpokenRefuel(priceMilli = 6080, volumeMl = 44100), refuel("44,1 litra po 6,08 zł"))
        assertEquals(SpokenRefuel(priceMilli = 6080, amountGr = 26813), refuel("cena paliwa 6,08 kwota 268,13"))
        assertEquals(SpokenRefuel(km = 84320, priceMilli = 6080, volumeMl = 44000), refuel("44 litry po 6,08 przebieg 84320"))
        assertEquals(SpokenRefuel(priceMilli = 6150), refuel("6 zł 15 za litr"))
        assertEquals("bez przecinka", SpokenRefuel(priceMilli = 6080, volumeMl = 44000), refuel("608 za litr 44 litry"))
        assertEquals("cena całości", SpokenRefuel(volumeMl = 44000, amountGr = 26800), refuel("44 litry cena 268 zł"))
        assertEquals(27060L, refuel("270 zł i 60 gr").amountGr)
        assertEquals(44100L, refuel("44 i jedna dziesiąta litra").volumeMl)
        assertEquals(44100L, refuel("44 i 1 litra").volumeMl)
        assertEquals("trasa to nie licznik", SpokenRefuel(volumeMl = 48000), refuel("przejechałem 540 km 48 litrów"))
        assertEquals(84500, refuel("przejechałem już 84500 km").km)
    }

    @Test
    fun `sąsiednie liczby nie sklejają się, gdy znaczą co innego`() {
        assertEquals(SpokenRefuel(volumeMl = 44000, amountGr = 26800), refuel("za 268 44 litry"))
        assertEquals(SpokenRefuel(volumeMl = 44000), refuel("benzyna 95 44 litry"))
        assertEquals(SpokenRefuel(volumeMl = 40000), refuel("Pb 95 40 litrów"))
        assertEquals(SpokenRefuel(volumeMl = 48000), refuel("na 95 48 litrów"))
        assertEquals(SpokenRefuel(priceMilli = 7200, volumeMl = 48000), refuel("V-Power 100 48 litrów po 7,20"))
        assertEquals(SpokenRefuel(amountGr = 9540), refuel("95 40 zł"))
        assertEquals(SpokenRefuel(amountGr = 26800), refuel("benzyna 95 268 zł"))
        assertEquals(SpokenRefuel(km = 84320, amountGr = 26800), refuel("za 268 84 320 km"))
        assertEquals(SpokenRefuel(km = 84000, amountGr = 26800), refuel("przebieg 84 tysiące 268 zł"))
        assertEquals(SpokenRefuel(km = 84320, amountGr = 26800), refuel("przebieg 84 tysiące 320 268 zł"))
        assertEquals(SpokenRefuel(km = 84320, amountGr = 26813), refuel("do zapłaty 268,13 licznik 84320"))
        assertEquals(SpokenRefuel(km = 84320, volumeMl = 44000), refuel("84320 44 litry"))
        assertEquals(SpokenRefuel(km = 84320, volumeMl = 44000), refuel("licznik, 84320, 44 l."))
    }

    @Test
    fun `poprawka bez powtarzania, o co chodzi`() {
        assertEquals(28600L, refuel("kwota 268 poprawka 286").amountGr)
        assertEquals(6080L, refuel("cena 6,80 nie 6,08").priceMilli)
        assertEquals(84330, refuel("przebieg 84 320 nie 84 330").km)
        assertEquals(49000L, refuel("nie 48 tylko 49 litrów").volumeMl)
        assertEquals(48000L, refuel("44,1 litrów nie litrów 48").volumeMl)
        assertEquals("a tu dobra jest pierwsza", 26800L, refuel("kwota 268 a nie 286").amountGr)
        assertEquals(28600L, VoiceReader.expense("268 zł przepraszam 286").amountGr)
        listOf("cena 6,80 za 268 zł poprawka cena 6,08", "cena 6,80 za 268 zł nie cena 6,08").forEach { assertEquals(it, SpokenRefuel(priceMilli = 6080, amountGr = 26800), refuel(it)) }
        assertEquals(listOf("Klocki" to 340L), items("klocki 320 przepraszam 340"))
        assertEquals(listOf("Klocki" to 320L, "=" to 1660L), items("klocki 320 razem 1640 nie 1660"))
    }

    @Test
    fun `data, godzina i rodzaj paliwa to nie kwoty`() {
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("40 litrów za 243 zł 26 grudnia"))
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("26 grudnia 2026 o 14:30 40 litrów za 243 zł"))
        assertEquals(10000L, VoiceReader.expense("mandat 100 zł 26 grudnia").amountGr)
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("zatankowałem 95 40 litrów za 243 zł"))
        assertEquals(SpokenRefuel(priceMilli = 6080), refuel("cena za 1 l 6,08"))
        assertEquals(SpokenRefuel(volumeMl = 44000, amountGr = 26800), refuel("dystrybutor 4 44 litry 268 zł"))
        assertEquals(SpokenRefuel(volumeMl = 40000), refuel("tankowanie numer 3 40 litrów"))
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("kwota 243 zł 40 litrów rabat 12 zł"))
        assertEquals(SpokenRefuel(volumeMl = 44000, amountGr = 25600), refuel("z rabatem 256 zł 44 litry"))
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("rabat 8 zł 40 litrów za 243 zł"))
        assertEquals(SpokenRefuel(volumeMl = 40000, amountGr = 24300), refuel("40 litrów za 243 zł i kawa 12 zł"))
        assertEquals(6080L, refuel("6 zł 8 za litr").priceMilli)
        assertEquals(SpokenRefuel(priceMilli = 6080, volumeMl = 44000), refuel("po 6 zł 8 44 litry"))
        assertEquals(SpokenRefuel(priceMilli = 6570, volumeMl = 54000), refuel("cena 6 57 54 litra"))
        assertEquals("groszowy rabat", SpokenRefuel(priceMilli = 6080, volumeMl = 40000), refuel("40 litrów po 6,08 taniej o 20 groszy"))
        assertEquals(6080L, refuel("6 i 8 groszy za litr").priceMilli)
        assertEquals(20000L, refuel("za 2 stówy").amountGr)
        assertEquals(10000L, refuel("zatankowałem za stówę").amountGr)
    }

    @Test
    fun `ostatnio powiedziane poprawia wcześniejsze`() {
        assertEquals(full, refuel("84320 km 6,08 za litr 44,10 litra 286,13 zł kwota 268,13"))
        assertEquals(84320, refuel("84302 km nie 84320 km").km)
    }

    @Test
    fun `tylko część i liczby bez jednostki`() {
        assertEquals(SpokenRefuel(volumeMl = 40000), refuel("40 litrów"))
        assertEquals(SpokenRefuel(amountGr = 25000), refuel("dwieście pięćdziesiąt złotych"))
        assertEquals("duża liczba to przebieg", SpokenRefuel(km = 84320, volumeMl = 40000), refuel("84320 i 40 litrów"))
        assertEquals("pasuje do iloczynu", full, refuel("84320 km 6,08 za litr 44,10 litra 268,13"))
        assertEquals("nie wiadomo, co to", SpokenRefuel(), refuel("17"))
        assertEquals(SpokenRefuel(), refuel("dzień dobry"))
        assertEquals(SpokenRefuel(), refuel(""))
        assertEquals("pół litra dokładności", 44500L, refuel("44 i pół litra").volumeMl)
        assertEquals(SpokenRefuel(volumeMl = 44500, amountGr = 20000), refuel("200 zł 44 i pół litra"))
    }

    @Test
    fun `stacja`() {
        assertEquals("Orlen", refuel("40 litrów na orlen").station)
        assertEquals("Przy obwodnicy", refuel("stacja przy obwodnicy 40 litrów").station)
        assertEquals("Shell Wolska", refuel("40 litrów stacja Shell Wolska kwota 200 zł").station)
        assertEquals("Moya", refuel("na stacji benzynowej moya 40 litrów").station)
        assertEquals("Orlen", refuel("na Orlenie zatankowałem 40 litrów").station)
        assertEquals("BP", refuel("stacja BP zatankowałam 40 litrów").station)
        assertEquals(null, refuel("na stacji zatankowałem 40 litrów").station)
        assertEquals(null, refuel("na stacji za 268 zł").station)
        assertEquals("krótka nazwa musi się zgadzać w całości", null, VoiceReader.refuel("ale kwota 268 zł", listOf("Al K")).station)
    }

    @Test
    fun `z kilku wersji wybiera tę, z której wynika najwięcej`() {
        val versions = listOf("84320 kot 6,08 za litr", "84320 km 6,08 za litr 44,10 litra", "84320 km")
        assertEquals(versions[1], VoiceReader.best(versions) { VoiceReader.refuel(it).found })
        assertEquals("przy remisie pierwsza", "40 litrów", VoiceReader.best(listOf("40 litrów", "44 litry")) { VoiceReader.refuel(it).found })
    }

    @Test
    fun `wydatek`() {
        assertEquals(SpokenExpense(amountGr = 1200), VoiceReader.expense("12 złotych"))
        assertEquals(SpokenExpense(amountGr = 1250), VoiceReader.expense("dwanaście pięćdziesiąt"))
        assertEquals(SpokenExpense(84105, 1200, "Parking przy dworcu", "Dwie godziny"), VoiceReader.expense("przebieg 84105 kwota 12 zł gdzie parking przy dworcu opis dwie godziny"))
        assertEquals("kolejność dowolna", SpokenExpense(84105, 3500, "Auto Serwis"), VoiceReader.expense("gdzie Auto Serwis 35 zł 84105 km"))
    }

    @Test
    fun `wydatek mówiony potocznie`() {
        fun amount(text: String) = VoiceReader.expense(text).amountGr
        assertEquals(1200L, amount("12 zł za 2 godziny parkingu"))
        assertEquals(1200L, amount("parking 2 godziny 12 zł"))
        assertEquals(2500L, amount("mycie 25 zł program 3"))
        assertEquals(150_000L, amount("1,5 tysiąca złotych"))
        assertEquals(150_000L, amount("półtora tysiąca złotych"))
        assertEquals(120_000L, amount("1,2 tys. zł"))
        assertEquals(250_000L, amount("2 i pół tysiąca złotych"))
        assertEquals(250_000L, amount("dwa i pół tysiąca"))
        assertEquals(4000L, amount("40 zł za 2 wycieraczki"))
        assertEquals(10000L, amount("100 zł za 2 mandaty"))
        assertEquals("za wszystkie", 3000L, amount("2 bilety po 15 zł"))
        assertEquals(1600L, amount("2 razy 8 zł"))
        assertEquals(4500L, amount("45 zł za 5 litrów płynu"))
        assertEquals(50L, amount("50 groszy"))
        assertEquals("nie ma innej liczby", 1500L, amount("15 myjnia"))
        assertEquals(140_000L, amount("opony 205 55 R16 1 400 zł"))
        assertEquals(SpokenExpense(amountGr = 16000, place = "Wulkanizacja Lipowa 12"), VoiceReader.expense("160 zł gdzie wulkanizacja Lipowa 12"))
        assertEquals(SpokenExpense(amountGr = 16000, place = "Wulkanizacja Lipowa 12"), VoiceReader.expense("gdzie wulkanizacja Lipowa 12 160 zł"))
        assertEquals(SpokenExpense(amountGr = 124_000, place = "Auto Serwis"), VoiceReader.expense("gdzie Auto Serwis 1 240 zł"))
        assertEquals(SpokenExpense(84105, 1200, "Parking"), VoiceReader.expense("gdzie parking 12 przebieg 84105"))
        assertEquals(124_000L, amount("1 240 zł"))
        assertEquals(124_050L, amount("1.240,50 zł"))
        assertEquals(SpokenExpense(84320, 2500), VoiceReader.expense("myjnia 25 przebieg 84320"))
        assertEquals(SpokenExpense(84320, 2500), VoiceReader.expense("za 25 84 320 km"))
        assertEquals("poprawka", 3000L, amount("25 zł kwota 30"))
        assertEquals(SpokenExpense(amountGr = 2000, description = "Płyn do spryskiwaczy 5 litrów"), VoiceReader.expense("opis płyn do spryskiwaczy 5 litrów kwota 20 zł"))
        assertEquals(SpokenExpense(amountGr = 1200, place = "Parking przy dworcu"), VoiceReader.expense("gdzie parking przy dworcu za 12 zł"))
    }

    private fun items(text: String, vararg known: String) = VoiceReader.invoice(text, known.toList()).run { items.map { it.name to it.amountGr?.div(100) } + listOfNotNull(totalGr?.let { "=" to it / 100 }, plainGr?.let { "?" to it / 100 }) }

    @Test
    fun `faktura mówiona potocznie`() {
        assertEquals(listOf("Olej" to 180L, "Klocki" to 320L, "Robocizna" to 300L), items("olej za 180 zł klocki za 320 zł robocizna za 300 zł"))
        assertEquals(listOf("Klocki przednie" to 320L, "Klocki tylne" to 280L), items("klocki przednie 320 klocki tylne 280"))
        assertEquals(listOf("Klocki przednie" to 320L), items("przednie klocki 320"))
        assertEquals(listOf("Klocki" to 320L), items("nowe klocki hamulcowe 320"))
        assertEquals(listOf("Akumulator Varta" to 480L, "Olej 5W30" to 180L), items("akumulator Varta 480 olej 5 w 30 180"))
        assertEquals(listOf("Olej" to 180L, "Filtr oleju Mann" to 35L), items("olej kosztował 180 filtr oleju Mann 35"))
        assertEquals(listOf("Świece" to 120L), items("4 świece 120 zł"))
        assertEquals(listOf("Świece" to 120L), items("4 świece po 30 zł"))
        assertEquals(listOf("Świece" to 120L, "Żarówki" to 50L), items("świece 4 razy 30 żarówki 2 razy 25"))
        assertEquals(listOf("Rozrząd" to 700L, "Robocizna" to 250L, "Olej" to 180L), items("komplet rozrządu 700 robocizna 250 zł netto olej 180"))
        assertEquals(listOf("Filtr oleju" to 35L), items("filtr oleju 35 bez robocizny"))
        assertEquals(listOf("Olej" to 180L, "Świece" to 120L), items("olej 5 litrów 180 świece 4 sztuki po 30"))
        assertEquals(listOf("Robocizna" to 300L), items("robocizna 2 godziny 300 zł"))
        listOf("do zapłaty", "razem do zapłaty", "w sumie", "razem", "łącznie zapłaciłam", "razem kwota").forEach { assertEquals(it, listOf("Olej" to 180L, "Klocki" to null, "=" to 500L), items("olej 180 klocki $it 500")) }
        listOf("kwota", "zapłaciłem").forEach { assertEquals(it, listOf("Olej" to 180L, "Klocki" to 320L, "=" to 500L), items("olej 180 klocki 320 $it 500")) }
        assertEquals("kwota zaraz po nazwie", listOf("Olej" to 180L), items("olej kwota 180"))
        assertEquals(listOf("Klocki" to 320L, "Wymiana klocków" to 120L), items("klocki 320 wymiana klocków 120"))
        assertEquals(listOf("Klocki" to 320L, "Robocizna za wymianę klocków" to 120L), items("klocki 320 robocizna za wymianę klocków 120"))
        assertEquals(listOf("Olej" to null, "Filtr oleju" to null, "Robocizna" to null, "=" to 640L), items("olej filtr oleju i robocizna razem 640"))
        assertEquals(listOf("Olej" to 180L, "Klocki" to 320L), items("180 olej 320 klocki"))
        assertEquals(listOf("Olej" to null, "Klocki" to null, "?" to 320L), items("320 zł olej i klocki"))
        assertEquals("kwota przed nazwą, a na końcu suma", listOf("Olej" to 180L, "Klocki" to 320L, "=" to 500L), items("180 zł za olej 320 zł za klocki razem 500 zł"))
        assertEquals(listOf("Olej" to 180L, "Klocki" to 320L), items("przebieg 84105 180 zł olej 320 zł klocki"))
        assertEquals(listOf("Olej" to 180L, "Klocki" to 320L, "=" to 500L), items("olej 180 klocki 320 500 zł razem"))
        assertEquals(listOf("Olej" to 180L, "Robocizna" to null, "=" to 700L), items("olej 180 razem z robocizną 700"))
        assertEquals(listOf("Olej" to 180L, "=" to 700L), items("olej 180 razem z VAT 700"))
        assertEquals(listOf("Akumulator 74Ah" to 480L), items("akumulator 74 Ah 480 zł"))
        assertEquals(listOf("Akumulator Varta" to 480L), items("akumulator Varta 74 480 zł"))
        assertEquals(listOf("Przegląd serwisowy klimatyzacji" to 200L, "Diagnostyka silnika" to 100L), items("przegląd klimatyzacji 200 diagnostyka silnika 100"))
        assertEquals(listOf("Opony" to 600L), items("2 opony po 300 zł"))
        assertEquals(listOf("Opony" to 600L), items("2 opony 600 zł"))
        assertEquals(listOf("Wymiana sezonowa" to 160L, "Wyważanie" to 80L), items("wymiana 4 opon 160 wyważanie 4 kół 80"))
        assertEquals(listOf("Olej" to 180L), items("olej 5 litrów po 36"))
        assertEquals(listOf("Klocki przód i tył" to 400L), items("klocki przód i tył 400"))
        assertEquals(listOf("Przegląd serwisowy" to 900L), items("przegląd po 60 tysiącach 900 zł"))
        listOf("w sumie 500", "w sumie 500 zł").forEach { assertEquals(it, listOf("Olej" to 180L, "Klocki" to 320L, "=" to 500L), items("olej 180 klocki 320 $it")) }
        assertEquals(listOf("Robocizna" to 200L, "=" to 700L), items("robocizna 200 w sumie 700"))
        assertEquals(listOf("Miska olejowa" to 300L), items("miska olejowa 300"))
        assertEquals(listOf("Klocki z wymianą" to 420L, "Olej z filtrem" to 215L), items("klocki z wymianą 420 olej z filtrem 215"))
        assertEquals(listOf("Olej" to 180L, "=" to 1640L), items("faktura na 1640 zł olej 180"))
        assertEquals("rabat to nie pozycja", listOf("Olej" to 180L), items("rabat 50 zł olej 180"))
        assertEquals(listOf("Olej" to 180L), items("od 26 grudnia olej 180"))
        assertEquals(listOf("Klocki" to null, "Wahacz" to 250L), items("klocki i wahacz 250"))
        assertEquals(listOf("Robocizna" to null, "Wahacz" to 250L), items("robocizna wahacz 250"))
        assertEquals(listOf("Płyn do spryskiwaczy" to 20L), items("płyn do spryskiwaczy 20"))
        assertEquals("kwota bez nazwy niczego nie zmienia", listOf("Klocki" to 320L), items("klocki 320 330"))
        assertEquals(listOf("Wymiana sezonowa" to 160L), items("wymiana opon 160"))
        assertEquals(listOf("Wymiana żarówki" to 50L), items("opis wymiana żarówki 50 zł"))
        assertEquals("nazwa z formularza z dopiskiem", listOf("Wahacz przedni" to 250L), items("wahacz przedni 250", "Wahacz"))
        assertEquals(84105, VoiceReader.invoice("klocki 320 84 105 km").km)
        assertEquals(84105, VoiceReader.invoice("klocki 320 przebieg 84105 olej 180").km)
        assertEquals(null, VoiceReader.invoice("w warsztacie wymienili olej 180").place)
        assertEquals("Kowalski", VoiceReader.invoice("faktura z warsztatu Kowalski olej 180").run { assertEquals(1, items.size); place })
        assertEquals("Olejna", VoiceReader.invoice("warsztat Olejna, olej 180").place)
    }

    @Test
    fun `faktura z serwisu`() {
        val invoice = VoiceReader.invoice("Olej 180, filtr oleju 35, klocki 320, akumulator 480, robocizna, razem 1640")
        assertEquals(listOf("Olej" to 18000L, "Filtr oleju" to 3500L, "Klocki" to 32000L, "Akumulator" to 48000L, "Robocizna" to null), invoice.items.map { it.name to it.amountGr })
        assertEquals(listOf(4002L, 4003L, 4004L, 4005L, 4000L), invoice.items.map { it.job!!.categoryId })
        assertEquals(164000L to null, invoice.totalGr to invoice.plainGr)
        assertEquals("poprawka", listOf(38000L), VoiceReader.invoice("klocki 320 klocki 380").items.map { it.amountGr })
        assertEquals("cena dopowiedziana później", listOf("Olej" to 18000L, "Klocki" to 5000L), VoiceReader.invoice("olej klocki 50 olej 180").items.map { it.name to it.amountGr })
        val other = VoiceReader.invoice("przebieg 84105 km gdzie Auto Serwis wahacz przedni 250 zł wymiana klocków hamulcowych 120 zł 50 gr suma 370 zł 50 gr")
        assertEquals(84105 to "Auto Serwis wahacz przedni", other.km to other.place)
    }

    @Test
    fun `faktura z własnymi nazwami i kwotą bez nazwy`() {
        val invoice = VoiceReader.invoice("wahacz przedni 250 zł, klocki hamulcowe 120 zł 50 gr, olej 5W30 90, łącznie 460 zł 50 gr 84105 km gdzie Auto Serwis")
        assertEquals(listOf("Wahacz przedni" to 25000L, "Klocki" to 12050L, "Olej 5W30" to 9000L), invoice.items.map { it.name to it.amountGr })
        assertEquals(listOf(84105, 46050L, "Auto Serwis"), listOf(invoice.km, invoice.totalGr, invoice.place))
        assertEquals(SpokenInvoice(plainGr = 32000), VoiceReader.invoice("320 zł"))
        assertEquals("nazwa z formularza", listOf(SpokenItem("Łożysko", null, 7000)), VoiceReader.invoice("łożyska 70", listOf("Łożysko")).items)
    }

    /** Liczebnik słowami, tak jak mógłby go zapisać telefon. */
    private fun words(value: Int): String {
        val units = listOf("", "jeden", "dwa", "trzy", "cztery", "pięć", "sześć", "siedem", "osiem", "dziewięć", "dziesięć", "jedenaście", "dwanaście", "trzynaście", "czternaście", "piętnaście", "szesnaście", "siedemnaście", "osiemnaście", "dziewiętnaście")
        val tens = listOf("", "", "dwadzieścia", "trzydzieści", "czterdzieści", "pięćdziesiąt", "sześćdziesiąt", "siedemdziesiąt", "osiemdziesiąt", "dziewięćdziesiąt")
        val hundreds = listOf("", "sto", "dwieście", "trzysta", "czterysta", "pięćset", "sześćset", "siedemset", "osiemset", "dziewięćset")
        fun small(n: Int) = listOf(hundreds[n / 100], if (n % 100 < 20) units[n % 100] else "${tens[n % 100 / 10]} ${units[n % 10]}").filter { it.isNotBlank() }.joinToString(" ").trim()
        return if (value < 1000) small(value) else "${if (value / 1000 == 1) "" else small(value / 1000)} tysiące ${small(value % 1000)}".trim()
    }

    @Test
    fun `losowe tankowania w losowej kolejności i zapisie`() {
        var checked = 0
        repeat(10_000) { seed ->
            val random = Random(seed)
            val km = random.nextInt(1000, 400_000)
            val price = random.nextInt(250, 999)
            val volume = random.nextInt(500, 9000)
            // Raz dokładny iloczyn, raz kwota po rabacie albo z pomyłką
            val amount = (price * volume / 100.0 * if (random.nextBoolean()) 1.0 else random.nextDouble(0.7, 1.3)).roundToInt()
            fun parts(value: Int): String {
                val (whole, rest) = value / 100 to value % 100
                val two = rest.toString().padStart(2, '0')
                // „Sto sześćdziesiąt trzy” to 163, nawet gdy ktoś miał na myśli 100,63
                val unclear = whole >= 100 && whole % 100 == 0 && rest >= 10
                return when (random.nextInt(if (unclear) 3 else 4)) {
                    0 -> "$whole,$two"
                    1 -> "$whole.$two"
                    2 -> "$whole przecinek $two"
                    else -> if (rest >= 10) "${words(whole)} ${words(rest)}" else if (rest > 0) "${words(whole)} zero ${words(rest)}" else words(whole)
                }
            }
            val kmText = when (random.nextInt(4)) { 0 -> "$km"; 1 -> if (km >= 10_000) String.format(Locale.ROOT, "%d %03d", km / 1000, km % 1000) else "$km"; 2 -> "${km / 1000} tysięcy ${km % 1000}".removeSuffix(" 0"); else -> words(km) }
            val amountText = if (random.nextInt(3) == 0 && amount % 100 > 0) "${amount / 100} zł ${amount % 100} gr" else parts(amount) + listOf(" zł", " złotych", " złote").random(random)
            val priceText = when (random.nextInt(8)) {
                0 -> "cena ${parts(price)}"
                1 -> "cena litra ${parts(price)} zł"
                2 -> "cena za litr ${parts(price)} zł"
                3 -> "po ${parts(price)} zł za litr"
                4 -> "${parts(price)} za jeden litr"
                else -> parts(price) + listOf(" za litr", " zł za litr", " złotych za litr").random(random)
            }
            val pieces = listOf(
                if (random.nextBoolean()) "$kmText ${listOf("km", "kilometrów", "kilometrów przebiegu").random(random)}" else "przebieg $kmText km",
                priceText, parts(volume) + listOf(" litra", " litrów", " l").random(random), amountText,
            ).shuffled(random)
            val text = pieces.joinToString(listOf(" ", ", ", " i ").random(random))
            val expected = SpokenRefuel(km, price * 10L, volume * 10L, amount.toLong())
            assertEquals("ziarno $seed: $text", expected, VoiceReader.refuel(text))
            checked++
            if (seed % 4 != 0) return@repeat
            // Najpierw źle, a potem wszystko jeszcze raz dobrze
            val wrong = "${km + 10} km ${(price + 7) / 100},${((price + 7) % 100).toString().padStart(2, '0')} za litr ${volume / 100 + 1} litrów ${amount / 100 + 9} zł"
            assertEquals("ziarno $seed: $wrong $text", expected, VoiceReader.refuel("$wrong $text"))
        }
        assertTrue(checked == 10_000)
    }

    @Test
    fun `losowe faktury z sumą, poprawką i kwotą przed nazwą albo po niej`() {
        val names = listOf("olej" to "Olej", "filtr oleju" to "Filtr oleju", "klocki przednie" to "Klocki przednie", "akumulator" to "Akumulator", "wahacz" to "Wahacz", "wymiana klocków" to "Wymiana klocków", "robocizna" to "Robocizna", "płyn hamulcowy" to "Płyn hamulcowy")
        repeat(5_000) { seed ->
            val random = Random(seed)
            val picked = names.shuffled(random).take(random.nextInt(2, 6)).map { it to random.nextInt(21, 2000) }
            val before = random.nextInt(4) == 0
            val total = picked.sumOf { it.second }
            val pieces = picked.map { (name, price) -> if (before) "$price zł za ${name.first}" else name.first + listOf(" ", " za ", " kosztował ").random(random) + price + listOf("", " zł", ",00 zł").random(random) }
            val end = listOf("", " razem $total", " razem $total zł", " do zapłaty $total zł", " $total zł razem").random(random)
            val text = pieces.joinToString(if (random.nextBoolean()) " " else ", ") + end
            val found = VoiceReader.invoice(text)
            assertEquals("ziarno $seed: $text", picked.map { (name, price) -> name.second to price * 100L } to if (end.isEmpty()) null else total * 100L, found.items.map { it.name to it.amountGr } to found.totalGr)
        }
    }
}
