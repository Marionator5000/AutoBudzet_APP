package pl.autobudzet.core

import java.time.LocalDate
import kotlin.math.roundToLong
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Zwykłe zdania, tak jak się opowiada o tankowaniu i wydatkach. */
class NaturalSpeechTest {
    private val all = SpokenRefuel(8450, 6780, 19000, 12882)
    private val noAmount = all.copy(amountGr = null)
    private fun refuel(text: String) = VoiceReader.refuel(text, listOf("Orlen"))

    @Test fun `tankowanie opowiedziane zwykłym zdaniem`() {
        listOf(
            "przebieg mam 8450, zatankowałem 19 litrów po 6,78", "mam przebieg 8450 i zatankowałam 19 litrów po 6,78", "mam przejechane 8450 wlałem 19 litrów po 6,78", "auto ma przejechane 8450 kilometrów, weszło 19 litrów, litr po 6,78",
            "zatankowałem 19 litrów po 6,78 przy przebiegu 8450", "licznik pokazuje 8450 a zatankowałem 19 litrów, cena była 6,78", "teraz mam 8450 km, zatankowałem 19 litrów w cenie 6,78 za litr",
            "przebieg mam 8450 zatankowałem 19 po 6,78", "przebieg 8450 19 litrów 6,78", "mam na liczniku osiem tysięcy czterysta pięćdziesiąt i zatankowałem dziewiętnaście litrów po sześć siedemdziesiąt osiem",
            "poprzednio miałem 8200 teraz mam 8450 zatankowałem 19 litrów po 6,78", "od ostatniego tankowania zrobiłem 540 km, mam 8450, zatankowałem 19 litrów po 6,78",
            "przebieg mam 8450 zatankowałem 19 litrów po 6,78 zostało 2 litry", "spaliło mi 7 litrów na 100, zatankowałem 19 litrów po 6,78, przebieg 8450",
        ).forEach { assertEquals(it, noAmount, refuel(it)) }
        listOf("zapłaciłem 128,82", "wyszło mi 128,82 zł", "kosztowało mnie to 128,82", "dałem 128,82", "wydałem 128,82", "to razem 128 złotych 82 grosze").forEach { paid ->
            assertEquals(paid, all, refuel("przebieg mam 8450, zatankowałem 19 litrów po 6,78 i $paid"))
        }
        assertEquals(all.copy(station = "Orlen"), refuel("jestem na Orlenie, zatankowałem 19 litrów, cena była 6,78, razem 128,82, a przebieg to 8450"))
    }

    @Test fun `do pełna i nie do pełna`() {
        listOf("zatankowałem do pełna, weszło 19 litrów po 6,78, przebieg mam 8450", "19 litrów po 6,78 pod korek, przebieg 8450", "mam pełny bak, 19 litrów po 6,78 przebieg 8450").forEach { assertEquals(it, noAmount.copy(full = true), refuel(it)) }
        listOf("zatankowałem nie do pełna 19 litrów po 6,78 przebieg mam 8450", "nie zatankowałem do pełna, 19 litrów po 6,78, przebieg mam 8450", "nie było do pełna 19 litrów po 6,78 przebieg mam 8450").forEach { assertEquals(it, noAmount.copy(full = false), refuel(it)) }
        assertEquals("przecinek zmienia sens", true, refuel("6,80 nie, do pełna").full)
        assertEquals(null, refuel("40 litrów").full)
    }

    @Test fun `słowa kończące się na „ł” nie zmieniają liczb`() {
        // „Weszło 14.10” wyglądało jak „o 14:10”
        listOf("weszło 14.10 litra", "zatankowałem około 14:10 litra", "wyszło 14.10 litra").forEach { assertEquals(it, 14100L, refuel(it).volumeMl) }
        assertEquals("a godzina to dalej godzina", SpokenRefuel(volumeMl = 40000), refuel("zatankowałem o 14:10 40 litrów"))
        assertEquals(6080L, refuel("cena była nie 6,80 tylko 6,08").priceMilli)
        assertEquals(SpokenRefuel(priceMilli = 5800, volumeMl = 40000), refuel("40 litrów benzyny 5:80 za litr"))
        assertEquals(SpokenRefuel(volumeMl = 44000), refuel("benzyna 95 44 litry"))
    }

    @Test fun `wydatek opowiedziany zwykłym zdaniem`() {
        assertEquals(SpokenExpense(amountGr = 1200, place = "Przy dworcu"), VoiceReader.expense("zapłaciłem 12 złotych za parking przy dworcu"))
        assertEquals(SpokenExpense(amountGr = 1200, place = "Przy dworcu"), VoiceReader.expense("parking przy dworcu 12 zł na 2 godziny"))
        assertEquals(SpokenExpense(8450, 2500, "ul. Długiej 5"), VoiceReader.expense("umyłem auto na ulicy Długiej 5 za 25 złotych przebieg mam 8450"))
        assertEquals(SpokenExpense(8450, 14900), VoiceReader.expense("za przegląd zapłaciłem 149 zł przy przebiegu 8450"))
        assertEquals(SpokenExpense(amountGr = 2000), VoiceReader.expense("przy okazji kupiłem płyn za 20 zł"))
        assertEquals("„gdzie” jest ważniejsze", SpokenExpense(amountGr = 1200, place = "Galeria"), VoiceReader.expense("parking przy dworcu 12 zł gdzie galeria"))
        assertEquals(12000L, VoiceReader.expense("wydałem 120 zł").amountGr)
    }

    @Test fun `dzień z wypowiedzi zawsze już był`() {
        // Środa
        val today = LocalDate.of(2026, 12, 30)
        fun day(text: String) = SpokenDay.read(text, today)
        assertEquals(LocalDate.of(2026, 12, 29), day("Wczoraj zatankowałem 19 litrów"))
        assertEquals(LocalDate.of(2026, 12, 28), day("przedwczoraj umyłem auto"))
        assertEquals(LocalDate.of(2026, 12, 26), day("zatankowałem w sobotę 19 litrów"))
        assertEquals("tydzień temu, a nie dziś", LocalDate.of(2026, 12, 23), day("w środę byłem na myjni"))
        assertEquals(LocalDate.of(2026, 12, 24), day("24 grudnia zapłaciłem 12 zł"))
        assertEquals(LocalDate.of(2026, 1, 5), day("5 stycznia zapłaciłem 12 zł"))
        assertEquals("31 grudnia jeszcze nie było", LocalDate.of(2025, 12, 31), day("31 grudnia zapłaciłem 12 zł"))
        assertEquals(LocalDate.of(2024, 2, 29), day("29 lutego 2024 zapłaciłem 12 zł"))
        listOf("zatankowałem dzisiaj 19 litrów", "30 grudnia 19 litrów", "19 litrów po 6,78", "31 lutego 2026 12 zł", "").forEach { assertEquals(it, null, day(it)) }
    }

    @Test fun `losowo ułożone zdania z byle jak zapisanymi liczbami`() {
        val kmWays = listOf("przebieg mam #", "mam przebieg #", "mam # na liczniku", "na liczniku mam #", "licznik pokazuje #", "mam przejechane #", "auto ma # kilometrów", "przy przebiegu #", "przebieg to #", "przebieg wynosi # km", "teraz mam # kilometrów przebiegu", "mam już #", "samochód ma już # km")
        val volumeWays = listOf("zatankowałem # litrów", "wlałem # litra", "weszło # litrów", "zatankowałam dzisiaj # litrów benzyny", "nalałem # l", "kupiłem # litrów paliwa", "zatankowałem # l diesla", "zatankowałem około # litrów")
        val priceWays = listOf("po #", "po # zł", "po # za litr", "cena była #", "litr kosztował #", "za litr płaciłem #", "w cenie # za litr", "paliwo było po #", "a litr był po #")
        val amountWays = listOf("zapłaciłem #", "wyszło #", "razem #", "kosztowało mnie to #", "dałem #", "w sumie #", "rachunek #", "wydałem #", "zapłaciłam za wszystko #", "za #")
        repeat(5_000) { seed ->
            val random = Random(seed)
            fun way(ways: List<String>, value: String) = ways.random(random).replace("#", value)
            fun written(value: Long): String {
                val (whole, rest) = value / 100 to (value % 100).toString().padStart(2, '0')
                return if (value % 100 == 0L) "$whole" else whole.toString() + listOf(",", ".", ":", " ", " przecinek ").random(random) + rest
            }
            val km = random.nextInt(1000, 250_000)
            val volume = if (random.nextBoolean()) random.nextInt(5, 70) * 100L else random.nextLong(500, 7000)
            val price = random.nextLong(500, 850)
            val amount = (volume * price / 100.0 * if (random.nextInt(3) > 0) 1.0 else random.nextDouble(0.85, 1.05)).roundToLong()
            val paid = random.nextBoolean()
            val parts = listOfNotNull(
                way(kmWays, if (km >= 10_000 && random.nextBoolean()) "${km / 1000} ${(km % 1000).toString().padStart(3, '0')}" else "$km"), "${way(volumeWays, written(volume))} ${way(priceWays, written(price))}",
                way(amountWays, if (amount % 100 > 0 && random.nextInt(3) == 0) "${amount / 100} złotych ${amount % 100} groszy" else written(amount)).takeIf { paid },
            )
            val text = listOf("", "no więc ", "yyy ", "słuchaj ", "właśnie ").random(random) + parts.shuffled(random).joinToString(listOf(" ", ", ", " i ", " a ", " no i ", " potem ").random(random))
            assertEquals("ziarno $seed: $text", SpokenRefuel(km, price * 10, volume * 10, amount.takeIf { paid }), VoiceReader.refuel(text))
        }
    }

    @Test fun `przejechana trasa to nie stan licznika`() {
        val fuel = SpokenRefuel(84320, 6080, 40000)
        listOf(
            "przebieg 84320 przejechane 540 km zatankowałem 40 litrów po 6,08", "40 litrów po 6,08 przebieg 84320 przejechane 540 km", "licznik 84320 przejechane 612 km 40 litrów po 6,08",
            "przebieg 84320 przejechane 1200 km zatankowałem 40 litrów po 6,08", "przebieg 84320 przejechane 540 zatankowałem 40 litrów po 6,08", "przebieg 84320 540 km przejechane 40 litrów po 6,08",
        ).forEach { assertEquals(it, fuel, refuel(it)) }
        assertEquals(SpokenRefuel(volumeMl = 40000), refuel("przejechane 540 km od ostatniego tankowania 40 litrów"))
        assertEquals("a to jest stan licznika", fuel, refuel("przejechane 84320 km 40 litrów po 6,08"))
    }

    @Test fun `„miałem” to też przebieg, o ile nie padł drugi`() {
        val fuel = SpokenRefuel(84320, 6080, 40000)
        listOf(
            "wczoraj zatankowałem 40 litrów po 6,08 miałem 84320", "miałam 84320 zatankowałam 40 litrów po 6,08", "zatankowałem 40 litrów po 6,08 jak miałem 84320", "ostatnio 84320 zatankowałem 40 litrów po 6,08", "miałem 84320 litrów 40 po 6,08",
            "przebieg 84320 zatankowałem 40 litrów po 6,08 zostało mi 200 zł", "przebieg 84320 zatankowałem 40 litrów po 6,08 zostały 2 litry", "wcześniej miałem 83700 a teraz 84320, 40 litrów po 6,08", "mam 84320 a miałem 83700, 40 litrów po 6,08",
        ).forEach { assertEquals(it, fuel, refuel(it)) }
    }

    @Test fun `rodzaj benzyny ze spacją nie dokleja się do litrów`() {
        listOf("E 10 45 litrów", "E10 45 litrów", "E 5 45 litrów", "benzyna 95 E 10 45 litrów", "pb 95 45 litrów").forEach { assertEquals(it, SpokenRefuel(volumeMl = 45000), refuel(it)) }
    }

    @Test fun `liczba z innego słowa nie staje się ceną`() {
        listOf(
            "przebieg 84320 zatankowałem 40 litrów średnie spalanie 7,20", "przebieg 84320 40 litrów parking 8,50", "przebieg 84320 40 litrów zużycie 7,20", "przebieg 84320 40 litrów i jeszcze coś tam 8,50",
        ).forEach { assertEquals(it, SpokenRefuel(84320, null, 40000), refuel(it)) }
        listOf("przebieg 84320 40 litrów 6,08", "przebieg 84320 40 litrów benzyny 6,08", "przebieg 84320 40 litrów i 6,08").forEach { assertEquals(it, SpokenRefuel(84320, 6080, 40000), refuel(it)) }
    }

    @Test fun `„do pełna” liczy się ostatnie i nie myli z niepełnym bakiem`() {
        listOf("nie pełny bak 40 litrów", "niepełny bak 40 litrów", "nie był pełny bak 40 litrów", "prawie pełny bak 40 litrów", "prawie do pełna 40 litrów", "do pełna 40 litrów poprawka nie do pełna").forEach { assertEquals(it, SpokenRefuel(volumeMl = 40000, full = false), refuel(it)) }
        listOf("nie do pełna 40 litrów poprawka do pełna", "nie do pełna 40 litrów nie jednak do pełna", "pełny bak 40 litrów").forEach { assertEquals(it, SpokenRefuel(volumeMl = 40000, full = true), refuel(it)) }
    }

    @Test fun `nazwa ulicy i termin ważności to nie dzień wpisu`() {
        val today = LocalDate.of(2026, 12, 30)
        fun day(text: String) = SpokenDay.read(text, today)
        listOf(
            "parking na ulicy 3 Maja 12 zł", "myjnia plac 1 maja 20 zł", "Orlen 11 listopada 40 litrów", "polisa od 15 stycznia 900 zł", "przegląd ważny do 30 listopada 98 zł", "winieta na 20 grudnia 40 zł", "ważne do dnia 30 listopada 98 zł",
        ).forEach { assertEquals(it, null, day(it)) }
        assertEquals(LocalDate.of(2026, 12, 26), day("26 grudnia zapłaciłem 900 zł za polisę od 15 stycznia"))
        assertEquals("z rokiem to na pewno dzień", LocalDate.of(2026, 5, 3), day("3 maja 2026 zapłaciłem 12 zł"))
        assertEquals("a tydzień po święcie też", LocalDate.of(2026, 11, 11), SpokenDay.read("11 listopada zapłaciłem 12 zł", LocalDate.of(2026, 11, 18)))
        assertEquals(SpokenExpense(amountGr = 1200, place = "ul. 3 Maja"), VoiceReader.expense("parking na ulicy 3 Maja 12 zł"))
    }

    @Test fun `dzień też poprawia się, mówiąc jeszcze raz`() {
        val today = LocalDate.of(2026, 12, 30)
        fun day(text: String) = SpokenDay.read(text, today)
        assertEquals(LocalDate.of(2026, 12, 27), day("26 grudnia 40 litrów poprawka 27 grudnia"))
        assertEquals(LocalDate.of(2026, 12, 27), day("w sobotę 40 litrów nie w niedzielę"))
        assertEquals(LocalDate.of(2026, 12, 27), day("w niedzielę a nie w sobotę 40 litrów"))
        assertEquals(LocalDate.of(2026, 12, 26), day("wczoraj 40 litrów nie w sobotę"))
        assertEquals(null, day("wczoraj 40 litrów nie dzisiaj"))
        assertEquals("„dzisiaj” obok innego dnia niczego nie poprawia", LocalDate.of(2026, 12, 29), day("wczoraj 40 litrów a dzisiaj mam przebieg 84320"))
    }

    @Test fun `miejsce to tylko miejsce`() {
        fun place(text: String) = VoiceReader.expense(text).place
        listOf("koło zapasowe 200 zł", "kupiłem koło dojazdowe za 200 zł", "przy wymianie oleju 200 zł", "przy przeglądzie 98 zł", "przy tankowaniu kupiłem płyn za 20 zł").forEach { assertEquals(it, null, place(it)) }
        assertEquals("Przy szpitalu", place("parking przy szpitalu w piątek 12 zł"))
        assertEquals("Przy szpitalu", place("parking przy szpitalu wczoraj 12 zł"))
        assertEquals("Koło dworca", place("parking koło dworca 12 zł"))
        assertEquals("Koło dworca", place("koło dworca parking 12 zł"))
        assertEquals("Przy hotelu w Krakowie", place("parking przy hotelu w Krakowie 12 zł"))
    }

    @Test fun `numer domu to nie pieniądze`() {
        assertEquals(SpokenExpense(amountGr = 2500, place = "ul. Długiej 5"), VoiceReader.expense("myjnia na ulicy Długiej 5 25 zł"))
        assertEquals(SpokenExpense(amountGr = 16000, place = "ul. Lipowej 12"), VoiceReader.expense("warsztat przy ulicy Lipowej 12 160 zł").copy(description = null, place = "ul. Lipowej 12"))
        assertEquals("jedyna liczba to kwota", SpokenExpense(amountGr = 2500, place = "ul. Długiej"), VoiceReader.expense("myjnia na ulicy Długiej 25"))
        assertEquals(SpokenExpense(amountGr = 120000, place = "ul. Długiej"), VoiceReader.expense("naprawa na ulicy Długiej 1 200 zł"))
    }

    @Test fun `litry i kwota nie zamieniają się miejscami, gdy między litrami a ceną coś stoi`() {
        val fuel = SpokenRefuel(priceMilli = 6080, volumeMl = 40000)
        listOf(
            "zatankowałem 40 litrów na stacji 6,08", "zatankowałem 40 litrów wczoraj 6,08", "zatankowałem 40 litrów rano 6,08", "zatankowałem 40 litrów benzyny bezołowiowej 6,08",
            "zatankowałem 40 litrów na Shellu 6,08", "zatankowałem 40 litrów w Krakowie 6,08", "zatankowałem 40 litrów diesla 6,08",
        ).forEach { assertEquals(it, fuel, refuel(it).copy(station = null)) }
        assertEquals(fuel.copy(station = "Orlen"), refuel("zatankowałem 40 litrów na Orlenie 6,08"))
        assertEquals(fuel.copy(km = 8450, station = "Orlen"), refuel("przebieg mam 8450 zatankowałem 40 litrów na Orlenie 6,08"))
        // Ceny nie da się być pewnym, ale 40 to na pewno litry
        listOf("zatankowałem 40 litrów i jeszcze coś tam 8,50", "zatankowałem 40 litrów 6,1", "zatankowałem 40 litrów spalanie 7,20", "zatankowałem 40 litrów kawa 8,50").forEach { assertEquals(it, SpokenRefuel(volumeMl = 40000), refuel(it)) }
        assertEquals("hasła w odwrotnej kolejności dalej działają", SpokenRefuel(84320, null, 40000, 24320), refuel("kwota 243,20 litrów 40 przebieg 84320"))
    }

    @Test fun `małe liczby po „mam” i „miałem” to nie przebieg`() {
        listOf("miałem jeszcze 10 litrów zatankowałem 40 litrów po 6,08", "miałem 3 kreski zatankowałem 40 litrów po 6,08", "mam jeszcze 100 km zasięgu zatankowałem 40 litrów po 6,08").forEach {
            assertEquals(it, null, refuel(it).km)
            assertEquals(it, 40000L to 6080L, refuel(it).run { volumeMl to priceMilli })
        }
    }

    @Test fun `niepełny bak powiedziany na różne sposoby`() {
        listOf("nie pełen bak 40 litrów", "niepełen bak 40 litrów", "bak niepełny 40 litrów", "bak nie był pełny 40 litrów", "bak nie jest pełen 40 litrów", "zbiornik prawie pełny 40 litrów").forEach { assertEquals(it, false, refuel(it).full) }
        listOf("pełen bak 40 litrów", "bak pełny 40 litrów", "bak był pełen 40 litrów").forEach { assertEquals(it, true, refuel(it).full) }
        assertEquals(null, refuel("w baku miałem 5 litrów").full)
    }

    @Test fun `przebieg w fakturze opowiedzianej zwykłym zdaniem`() {
        val invoice = VoiceReader.invoice("miałem 84320 olej 200 zł filtr 50 zł")
        assertEquals(84320 to listOf(20000L, 5000L), invoice.km to invoice.items.map { it.amountGr })
        assertEquals(84320 to listOf<Long?>(20000L), VoiceReader.invoice("przebieg 84320 przejechane 15000 km olej 200 zł").run { km to items.map { it.amountGr } })
    }

    @Test fun `numer domu także po „ulica” i „plac”`() {
        assertEquals(SpokenExpense(amountGr = 2500, place = "ul. Długa 5"), VoiceReader.expense("myjnia ulica Długa 5 25 zł"))
        assertEquals(SpokenExpense(amountGr = 1200, place = "Plac Wolności 3"), VoiceReader.expense("parking plac Wolności 3 12 zł"))
    }
}
