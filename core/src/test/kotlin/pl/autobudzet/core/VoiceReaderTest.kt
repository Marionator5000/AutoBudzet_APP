package pl.autobudzet.core

import java.util.Locale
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
        assertEquals(listOf("Wahacz przedni" to 25000L, "Klocki" to 12050L, "Olej" to null, "5W30" to 9000L), invoice.items.map { it.name to it.amountGr })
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
        repeat(20_000) { seed ->
            val random = Random(seed)
            val km = random.nextInt(1000, 400_000)
            val price = random.nextInt(250, 999)
            val volume = random.nextInt(500, 9999)
            val amount = random.nextInt(1000, 90_000)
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
            val pieces = listOf(
                if (random.nextBoolean()) "$kmText ${listOf("km", "kilometrów", "kilometrów przebiegu").random(random)}" else "przebieg $kmText km",
                parts(price) + listOf(" za litr", " zł za litr", " złotych za litr").random(random), parts(volume) + listOf(" litra", " litrów", " l").random(random), amountText,
            ).shuffled(random)
            val text = pieces.joinToString(listOf(" ", ", ", " i ").random(random))
            assertEquals("ziarno $seed: $text", SpokenRefuel(km, price * 10L, volume * 10L, amount.toLong()), VoiceReader.refuel(text))
            checked++
        }
        assertTrue(checked == 20_000)
    }
}
