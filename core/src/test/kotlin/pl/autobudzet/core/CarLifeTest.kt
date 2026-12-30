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
            (0..22).map { Expense(300L + it, 1, LocalDate.of(2025, 2, 10).plusMonths(it.toLong()), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 80000, null), ExpenseItem(BuiltInCategories.INTEREST, 20000, null))) }
        val life = life(entries, loan = loan)!!
        assertEquals(4000000L + 80000 + 20000 + 460000, life.now.carGr)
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
        // 12 000 zł przez 727 dni do wyceny, a 28 800 zł na 24 000 km
        assertEquals(Loss(worth, sold = false, 1200000, 50241, 120), life(twoYears, car.copy(worth = worth))!!.loss)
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
            life.nowPerKm?.let { if (life.runningFrom == null) assertEquals("ziarno $seed: kilometr", (life.now.totalGr + life.km!! / 2) / life.km, it.totalGr) }
            assertTrue("ziarno $seed: kolejność", life.perKm.zipWithNext().all { (a, b) -> a.date <= b.date } && life.spent.zipWithNext().all { (a, b) -> a.date <= b.date && a.totalGr <= b.totalGr })
        }
    }

    /** Auto kupione trzy lata wcześniej, a zapisywane dopiero od trzech miesięcy: 1250 km i 750 zł na miesiąc. */
    private val lateCar = Car(1, "Moje auto", FuelType.BENZYNA, 50000, bought = Bought(6000000, LocalDate.of(2023, 10, 1)), now = Reading(95000, LocalDate.of(2026, 10, 1)))
    private val late = (0..3).map { fuel(it + 1L, LocalDate.of(2026, 10, 1).plusMonths(it.toLong()), 95000 + 1250 * it, 75000) }

    @Test fun `koszty jazdy zapisywane długo po zakupie dzielą się tylko przez kilometry od tego dnia`() {
        val today = LocalDate.of(2027, 1, 1)
        val life = life(late, lateCar, today = today)!!
        assertEquals(LocalDate.of(2026, 10, 1), life.runningFrom)
        // Jazda: 3000 zł na 3750 km, tak samo jak w „Ogółem”; auto: 60 000 zł na 48 750 km
        assertEquals(KmCost(today, 203, 80), life.nowPerKm)
        assertEquals(Statistics.build(late, BuiltInCategories.all, Period(LocalDate.of(2026, 10, 1), today), today).grPerKm, life.nowPerKm!!.runningGr)
        assertEquals("prognoza z trzech miesięcy nie udaje całego roku", false, life.wholeYear)
        // Pierwsze tankowanie jest za wcześniejsze kilometry, więc rok to 2250 zł z 92 dni, czyli 8927 zł
        val yearKm = 48750 * 365.25 / 1188
        assertEquals(Math.round(6000000 / (48750 + yearKm) + (300000 + 225000 * 365.0 / 92) / (3750 + yearKm)), life.later.first().perKmGr)
        assertEquals("zapisywane od początku", null, life(twoYears)!!.runningFrom)
    }

    @Test fun `przebieg przy zakupie, od którego nic nie przybyło, budzi wątpliwość`() {
        val doubtful = life(late, lateCar.copy(startOdometerKm = 95000, now = null), today = LocalDate.of(2027, 1, 1))!!
        assertEquals(true to 95000, doubtful.startDoubt to doubtful.startKm)
        assertEquals(false, life(twoYears)!!.startDoubt)
        assertEquals("dopiero co kupione", false, life(listOf(fuel(1, bought, 10020, 5000)))!!.startDoubt)
    }

    @Test fun `kredyt większy niż cena i własna podkategoria zakupu też są kosztem auta, tak jak w podsumowaniu`() {
        val loan = Loan(1, 150000, YearMonth.of(2025, 2), 10, 24, added = 24, credit = Credit(3300000, LocalDate.of(2025, 1, 1), 5_000_000))
        val payments = listOf(cost(201, bought, BuiltInCategories.OWN_PAYMENT, 1000000)) + (0..22).map {
            Expense(300L + it, 1, LocalDate.of(2025, 2, 10).plusMonths(it.toLong()), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 3300000 / 23 + if (it == 0) 3300000L % 23 else 0, null), ExpenseItem(BuiltInCategories.INTEREST, 6000, null)))
        }
        val life = life(twoYears + payments, loan = loan)!!
        // Cena 40 000 zł, wkład 10 000 zł i kredyt 33 000 zł: 3000 zł doliczył bank
        assertEquals(4000000L + 300000 + 23 * 6000, life.now.carGr)
        assertEquals("w dniu zakupu poszedł tylko wkład", 1000000L, life.spent.first().carGr)
        assertEquals("wszystko spłacone, więc wydane tyle, ile kosztowało", life.now to 0L, life.spent.last() to life.owedGr)
        val sold = car.copy(former = Former(today, saleGr = 3000000))
        val soldLife = life(twoYears + payments, sold, loan)!!
        val summary = carCost(sold, twoYears + payments, BuiltInCategories.all, loan)!!
        assertEquals(summary.costGr, soldLife.now.totalGr - 3000000)
        val own = Category(20001, "Akcyza", false, BuiltInCategories.PURCHASE)
        val excise = carLife(car, twoYears + cost(400, bought, own.id, 120000), BuiltInCategories.all + own, null, today)!!
        assertEquals(4120000L to 1680000L, excise.now.run { carGr to runningGr })
    }

    @Test fun `raty bez podziału na kredyt i odsetki oddają nadwyżkę ponad cenę po trochu`() {
        val loan = Loan(1, 100000, YearMonth.of(2025, 2), 10, 48, added = 23)
        val payments = (0..22).map { cost(300L + it, LocalDate.of(2025, 2, 10).plusMonths(it.toLong()), BuiltInCategories.INSTALLMENT, 100000) }
        val life = life(twoYears + payments, loan = loan)!!
        // 48 rat po 1000 zł za auto za 40 000 zł to 8000 zł odsetek; zapłacono 23 raty
        assertEquals(4000000L + 800000 * 23 / 48, life.now.carGr)
        // Bez kwoty kredytu wydane to po prostu zapłacone raty, a do spłaty jest 25 następnych
        assertEquals(listOf(0L, 2300000L), listOf(life.spent.first().carGr, life.spent.last().carGr))
        assertEquals(2500000L, life.owedGr)
    }

    @Test fun `wydane od zakupu to wkład, opłaty i zapłacone raty, bez kredytu, który został do spłaty`() {
        val loan = Loan(1, 100000, YearMonth.of(2025, 2), 10, 48, added = 23, credit = Credit(3000000, LocalDate.of(2025, 1, 1), 5_000_000))
        fun installments(count: Int) = (0..<count).map { Expense(300L + it, 1, LocalDate.of(2025, 2, 10).plusMonths(it.toLong()), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 60000, null), ExpenseItem(BuiltInCategories.INTEREST, 20000, null))) }
        val start = listOf(cost(201, bought, BuiltInCategories.OWN_PAYMENT, 1000000), cost(202, bought, BuiltInCategories.PCC, 80000))
        val life = life(twoYears + start + installments(23), loan = loan)!!
        assertEquals(Spent(bought, 1080000, 0), life.spent.first())
        assertEquals("po pierwszej racie", 1080000L + 80000, life.spent.first { it.date == LocalDate.of(2025, 2, 28) }.carGr)
        // 10 000 zł wkładu, 800 zł podatku i 23 raty po 800 zł
        assertEquals(Spent(today, 1080000L + 23 * 80000, 1680000), life.spent.last())
        assertEquals("tyle samo, co na ekranie rat", loan.repaid(twoYears + start + installments(23))!!.leftGr, life.owedGr)
        assertEquals("koszt auta to nadal cała cena", 4000000L + 80000 + 23 * 20000, life.now.carGr)
        assertEquals(life.now.totalGr, life.spent.last().totalGr + life.owedGr)

        assertEquals("wkładu nie wpisano, więc to cena bez kredytu", 1000000L, life(twoYears + installments(23), loan = loan)!!.spent.first().carGr)
        val early = Expense(400, 1, LocalDate.of(2026, 6, 1), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 500000, null)))
        assertEquals("nadpłata to też wydane pieniądze", life.spent.last().carGr + 500000, life(twoYears + start + installments(23) + early, loan = loan)!!.spent.last().carGr)
    }

    @Test fun `strata na miesiąc liczy się do dnia wyceny, a polisa odnowiona wcześniej tylko raz`() {
        val worth = Worth(3400000, LocalDate.of(2025, 6, 30))
        // 6000 zł przez 181 dni
        assertEquals(Math.round(600000 * 365.25 / 12 / 181), life(twoYears, car.copy(worth = worth))!!.loss!!.perMonthGr)
        val yearly = twoYears.filter { it is Refuel } + listOf(cost(101, LocalDate.of(2026, 1, 5), BuiltInCategories.POLICY, 120000), cost(102, LocalDate.of(2026, 12, 28), BuiltInCategories.POLICY, 120000))
        val once = twoYears.filter { it is Refuel } + listOf(cost(101, LocalDate.of(2025, 12, 5), BuiltInCategories.POLICY, 120000), cost(102, LocalDate.of(2026, 12, 28), BuiltInCategories.POLICY, 120000))
        assertEquals(life(once)!!.later, life(yearly)!!.later)
    }

    @Test fun `koszt po roku sprzedaży ma swój wiersz w latach`() {
        val sold = car.copy(former = Former(LocalDate.of(2026, 12, 30), saleGr = 3000000, km = 34500))
        val life = life(twoYears + cost(500, LocalDate.of(2027, 1, 10), BuiltInCategories.PARKING, 20000), sold, today = LocalDate.of(2027, 2, 1))!!
        assertEquals(listOf(2027, 2026, 2025), life.years.map { it.year })
        assertEquals(life.now.runningGr, life.years.sumOf { it.runningGr })
    }
}
