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
}
