package pl.autobudzet.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarLifeTest {
    private val today = LocalDate.of(2026, 12, 31)
    private val bought = LocalDate.of(2025, 1, 1)
    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 10000, bought = Bought(4000000, bought))

    private fun life(entries: List<Entry>, car: Car = this.car, loan: Loan? = null, today: LocalDate = this.today) = carLife(car, entries, BuiltInCategories.all, loan, today)
    private fun fuel(id: Long, date: LocalDate, km: Int, gr: Long) = Refuel(id, 1, date, km, gr, 6000, gr * 1000 / 600, FuelType.BENZYNA, null, true, false)
    private fun cost(id: Long, date: LocalDate, category: Long, gr: Long) = Expense(id, 1, date, null, listOf(ExpenseItem(category, gr, null)))

    /** Co miesiąc 1000 km i 600 zł za paliwo, a w marcu polisa za 1200 zł. */
    private val twoYears = (0..23).map { fuel(it + 1L, LocalDate.of(2025, 1, 28).plusMonths(it.toLong()), 11000 + 1000 * it, 60000) } +
        listOf(cost(101, LocalDate.of(2025, 3, 5), BuiltInCategories.POLICY, 120000), cost(102, LocalDate.of(2026, 3, 5), BuiltInCategories.POLICY, 120000))

    @Test fun `koszt kilometra od zakupu to auto i jazda podzielone przez wszystkie kilometry`() {
        val life = life(twoYears)!!
        assertEquals(bought to today, life.from to life.to)
        assertEquals(24000, life.km)
        assertEquals(Spent(today, 4000000, 1680000), life.now)
        // 56 800 zł na 24 000 km
        assertEquals(KmCost(today, 237, 70), life.nowPerKm)
        assertEquals(167L, life.nowPerKm!!.carGr)
        // 730 dni to 23,98 miesiąca
        assertEquals(236829L to 7781L, life.perMonthGr to life.perDayGr)
    }

    @Test fun `wykres opada i zaczyna się, gdy kilometr nie kosztuje już trzy razy więcej niż teraz`() {
        val life = life(twoYears)!!
        assertTrue(life.shortened)
        // Po 6000 km: (40 000 + 1200 + 6 * 600) / 6000 = 7,47 zł, a po 7000 km 6,49 zł; trzy razy 2,37 to 7,11 zł
        assertEquals(KmCost(LocalDate.of(2025, 7, 28), 649, 77), life.perKm.first())
        assertEquals("co miesiąc, a na końcu dziś", 18, life.perKm.size)
        assertEquals(life.perKm.sortedByDescending { it.totalGr }, life.perKm)
        assertEquals(today, life.perKm.last().date)
        val short = life(twoYears.take(2), today = LocalDate.of(2025, 3, 1))!!
        assertEquals("krótka historia zostaje cała: koniec stycznia, koniec lutego i dziś", 3 to false, short.perKm.size to short.shortened)
    }

    @Test fun `prognoza bierze tempo i koszty z ostatniego roku`() {
        val life = life(twoYears)!!
        assertTrue(life.wholeYear)
        assertEquals(listOf(1, 3, 5), life.later.map { it.years })
        // Rok to 12 000 km (365 dni między odczytami, więc 12 008) i 8400 zł
        val first = life.later.first()
        assertEquals(46000, first.odometerKm)
        assertEquals(181L, first.perKmGr)
        assertTrue(life.later.zipWithNext().all { (a, b) -> b.perKmGr < a.perKmGr })
        assertEquals("dwa miesiące to za mało na prognozę", emptyList<LaterCost>(), life(twoYears.take(2), today = LocalDate.of(2025, 3, 1))!!.later)
        val half = life(twoYears.filter { it.date < LocalDate.of(2025, 7, 1) }, today = LocalDate.of(2025, 6, 30))!!
        assertEquals(false, half.wholeYear)
        // Polisa liczy się raz, a paliwo z sześciu miesięcy za cały rok: 1200 + 7260 zł
        assertEquals(((4000000 + 480000 + 120000 + 360000 * 365.0 / 181) / (6000 + 6000 * 365.25 / 178)).let { Math.round(it) }, half.later.first().perKmGr)
    }

    @Test fun `do ceny auta dochodzą prowizja, podatek i odsetki, a raty już nie`() {
        val loan = Loan(1, 100000, YearMonth.of(2025, 2), 10, 24, added = 23, credit = Credit(2000000, LocalDate.of(2025, 1, 1), 5_000_000))
        val entries = twoYears + cost(201, bought, BuiltInCategories.OWN_PAYMENT, 2000000) + cost(202, bought, BuiltInCategories.PCC, 80000) + cost(203, bought, BuiltInCategories.COMMISSION, 20000) +
            (0..22).map { Expense(300L + it, 1, LocalDate.of(2025, 2, 10).plusMonths(it.toLong()), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 90000, null), ExpenseItem(BuiltInCategories.INTEREST, 10000, null))) }
        val life = life(entries, loan = loan)!!
        assertEquals(4000000L + 80000 + 20000 + 230000, life.now.carGr)
        assertEquals("jazda bez zmian", 1680000L, life.now.runningGr)
        val without = life(entries)!!.later.first().perKmGr
        assertTrue("ostatnia rata ma jeszcze odsetki, ale małe", life.later.first().perKmGr in without..without + 1)
    }

    @Test fun `lata zgadzają się ze statystykami tych lat`() {
        val life = life(twoYears)!!
        assertEquals(listOf(2026, 2025), life.years.map { it.year })
        life.years.forEach { year ->
            val stats = Statistics.build(twoYears, BuiltInCategories.all, Period.year(year.year), today)
            assertEquals(Triple(stats.km, stats.totalGr, stats.grPerKm), Triple(year.km, year.runningGr, year.perKmGr))
        }
        assertEquals(life.now.runningGr, life.years.sumOf { it.runningGr })
    }

    @Test fun `suma od zakupu rośnie od ceny auta do dzisiejszej`() {
        val spent = life(twoYears)!!.spent
        assertEquals(Spent(bought, 4000000, 0), spent.first())
        assertEquals(Spent(today, 4000000, 1680000), spent.last())
        assertEquals(spent.sortedBy { it.totalGr }, spent)
        assertEquals("dzień zakupu, końce 23 miesięcy i dziś", 25, spent.size)
    }

    @Test fun `wartość auta daje stratę i koszt kilometra po jej odjęciu`() {
        assertNull(life(twoYears)!!.loss)
        val worth = Worth(2800000, LocalDate.of(2026, 12, 28))
        // 12 000 zł przez 23,98 miesiąca, a 28 800 zł na 24 000 km
        assertEquals(Loss(worth, sold = false, 1200000, 50034, 120), life(twoYears, car.copy(worth = worth))!!.loss)
        assertEquals("auto warte więcej niż kosztowało", -100000L, life(twoYears, car.copy(worth = worth.copy(priceGr = 4100000)))!!.loss!!.lossGr)
    }

    @Test fun `sprzedane auto ma cenę sprzedaży zamiast wyceny i ten sam koszt kilometra co jego podsumowanie`() {
        val sold = car.copy(worth = Worth(1, today), former = Former(LocalDate.of(2026, 12, 30), saleGr = 3000000, km = 34500))
        val life = life(twoYears, sold)!!
        assertEquals(Worth(3000000, LocalDate.of(2026, 12, 30)) to true, life.loss!!.run { worth to this.sold })
        assertEquals(24500, life.km)
        assertEquals(carCost(sold, twoYears, BuiltInCategories.all, null)!!.perKmGr, life.loss!!.perKmGr)
        assertEquals("dawne auto już nie jeździ", emptyList<LaterCost>(), life.later)
    }

    @Test fun `bez ceny zakupu zostaje sama jazda, a bez wpisów nic`() {
        val life = life(twoYears, car.copy(bought = null, worth = Worth(1000, today)))!!
        assertEquals(false to LocalDate.of(2025, 1, 28), life.priceKnown to life.from)
        // Bez dnia zakupu kilometry są od pierwszego odczytu, tak jak w „Ogółem”: 16 800 zł na 23 000 km
        assertEquals(KmCost(today, 73, 73), life.nowPerKm)
        assertEquals(emptyList<LaterCost>() to null, life.later to life.loss)
        assertNull(life(emptyList(), car.copy(bought = null)))
        val fresh = life(emptyList())!!
        assertEquals(Triple(null, emptyList<KmCost>(), 4000000L), Triple(fresh.km, fresh.perKm, fresh.now.totalGr))
        assertNull("samochód stoi", life(listOf(fuel(1, bought, 10020, 5000)))!!.nowPerKm)
    }

    @Test fun `losowe historie - sumy się zgadzają i nic się nie wywraca`() {
        val categories = BuiltInCategories.all.map { it.id }
        repeat(300) { seed ->
            val random = Random(seed)
            val today = LocalDate.of(2026, 6, 15).plusDays(random.nextLong(0, 400))
            var km = random.nextInt(0, 90000)
            val start = today.minusDays(random.nextLong(0, 2500))
            val own = Car(1, "Auto", FuelType.BENZYNA, km, bought = if (random.nextInt(4) > 0) Bought(random.nextLong(0, 9000000), start) else null,
                worth = if (random.nextBoolean()) Worth(random.nextLong(0, 9000000), today) else null, former = if (random.nextInt(5) == 0) Former(today.minusDays(random.nextLong(0, 40)), saleGr = random.nextLong(1, 5000000)) else null)
            var date = start.minusDays(random.nextLong(0, 20))
            val entries = generateSequence(1L) { it + 1 }.map { id ->
                date = date.plusDays(random.nextLong(0, 30)); km = if (random.nextInt(60) == 0) 5 else km + random.nextInt(0, 1500)
                if (random.nextBoolean()) fuel(id, date, km, random.nextLong(1000, 40000)) else cost(id, date, categories.random(random), random.nextLong(1, 200000))
            }.takeWhile { it.date <= today }.toList()
            val life = life(entries, own, today = today) ?: return@repeat assertTrue(entries.isEmpty())
            assertEquals("ziarno $seed", entries.filterIsInstance<Refuel>().sumOf { it.amountGr }, life.now.runningGr - entries.filterIsInstance<Expense>().flatMap { it.items }.filter { it.categoryId / 1000 != 2L }.sumOf { it.amountGr })
            assertEquals("ziarno $seed: lata", life.now.runningGr, life.years.sumOf { it.runningGr })
            assertEquals("ziarno $seed: ostatni punkt", life.now, life.spent.last())
            life.nowPerKm?.let { assertEquals("ziarno $seed: kilometr", (life.now.totalGr + life.km!! / 2) / life.km!!, it.totalGr) }
            assertTrue("ziarno $seed: kolejność", life.perKm.zipWithNext().all { (a, b) -> a.date <= b.date } && life.spent.zipWithNext().all { (a, b) -> a.date <= b.date && a.totalGr <= b.totalGr })
        }
    }
}
