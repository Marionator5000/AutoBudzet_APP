package pl.autobudzet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatisticsTest {
    private val categories = BuiltInCategories.all
    private val today = LocalDate.of(2026, 12, 23)
    private val november = Period.month(YearMonth.of(2026, 11))

    /** Te same wpisy co w makietach. */
    private val entries = listOf(
        refuel(1, "10-22", 82489, 40.0, 24760).copy(priceMilli = 6190), expense(2, "10-27", 89000, category = BuiltInCategories.POLICY),
        refuel(3, "11-08", 83056, 40.2, 24884).copy(priceMilli = 6190), expense(4, "11-17", 1200, category = BuiltInCategories.PARKING),
        refuel(5, "11-29", 83681, 42.6, 26156).copy(priceMilli = 6140), service(6, "12-03", 83790, "Olej" to 26900L, "Filtr" to 4030L),
        expense(7, "12-14", 3500, category = BuiltInCategories.CAR_WASH), refuel(8, "12-21", 84320, 44.1, 26813).copy(priceMilli = 6080),
    )

    private fun stats(period: Period, entries: List<Entry> = this.entries) = Statistics.build(entries, categories, period, today)

    @Test
    fun `miesiąc z makiety`() {
        val stats = stats(november)
        assertEquals(52240L, stats.totalGr)
        assertEquals(1192, stats.km)
        assertEquals(44L, stats.grPerKm)
        // 82,8 l na 1192 km
        assertEquals(6946L, stats.mlPer100Km)
    }

    @Test
    fun `kilometry od ostatniego odczytu przed okresem do ostatniego w okresie`() {
        assertEquals(639, stats(Period.month(YearMonth.of(2026, 12))).km)
        assertEquals("bez wcześniejszego odczytu liczy od pierwszego w okresie", 1831, stats(Period.year(2026)).km)
    }

    @Test
    fun `nowy licznik w trakcie okresu nie gubi kilometrów`() {
        val swapped = listOf(refuel(1, "11-01", 1000), refuel(2, "11-10", 1200), service(3, "11-15", 50, "Licznik" to 1L), refuel(4, "11-20", 150))
        assertEquals(300, stats(november, swapped).km)
    }

    @Test
    fun `za mało odczytów to brak kilometrów, a nie zero`() {
        val single = stats(november, listOf(refuel(1, "11-10", 1000)))
        assertNull(single.km)
        assertNull(single.grPerKm)
        assertNull(single.mlPer100Km)
        assertEquals(25000L, single.totalGr)
        val empty = stats(november, emptyList())
        assertEquals(0L, empty.totalGr)
        assertNull(empty.km)
        assertEquals(emptyList<GroupCost>(), empty.groups)
        assertNull("ten sam przebieg dwa razy", stats(november, listOf(refuel(1, "11-10", 1000), expense(2, "11-12", km = 1000))).km)
    }

    @Test
    fun `słupki są od pierwszego miesiąca historii, a przyszłe miesiące są pominięte`() {
        val months = stats(Period.year(2026)).months
        assertEquals(listOf(10, 11, 12), months.map { it.month.monthValue })
        assertEquals(listOf(113760L, 52240L, 61243L), months.map { it.amountGr })
        assertEquals(listOf("Ubezpieczenie i formalności" to 89000L, "Paliwo i ładowanie" to 24760L), months[0].groups.map { it.name to it.amountGr })
        val soFar = entries.filter { it.date <= day("11-05") }
        assertEquals(YearMonth.of(2026, 11), Statistics.build(soFar, categories, Period.year(2026), today = day("11-05")).months.last().month)
        val older = entries + expense(9, "01-10", 100).copy(date = LocalDate.of(2025, 6, 1))
        assertEquals("wcześniejsza historia: puste miesiące zostają", 12, stats(Period.year(2026), older).months.size)
        assertEquals("rok sprzed historii", emptyList<MonthCost>(), stats(Period.year(2025)).months.filter { it.amountGr > 0 })
    }

    @Test
    fun `wykresy mają punkt na tankowanie, od najstarszego`() {
        val stats = stats(Period.year(2026))
        assertEquals(listOf(7090L, 6816L, 6901L), stats.consumption.map { it.value })
        assertEquals(listOf(6190L, 6190L, 6140L, 6080L), stats.prices.map { it.value })
        assertEquals(LocalDate.of(2026, 10, 22), stats.prices.first().date)
        assertEquals("tylko odcinki zakończone w okresie", 2, stats(november).consumption.size)
    }

    @Test
    fun `podział na kategorie i podkategorie sumuje się do całości`() {
        val more = entries + Expense(9, 1, day("12-22"), null, listOf(ExpenseItem(BuiltInCategories.OIL, 38000), ExpenseItem(BuiltInCategories.TYRE_CHANGE, 20000)))
        val stats = stats(Period.year(2026), more)
        assertEquals(
            listOf(
                GroupCost(1000, "Paliwo i ładowanie", 102613, listOf(GroupCost(1001, "Benzyna", 102613))),
                GroupCost(3000, "Ubezpieczenie i formalności", 89000, listOf(GroupCost(3001, "Ubezpieczenie", 89000))),
                GroupCost(4000, "Serwis i naprawy", 68930, listOf(GroupCost(4002, "Wymiana oleju", 38000), GroupCost(4000, "Bez podkategorii", 30930))),
                GroupCost(5000, "Opony i koła", 20000, listOf(GroupCost(5003, "Wymiana sezonowa", 20000))),
                GroupCost(6000, "Eksploatacja i czystość", 3500, listOf(GroupCost(6005, "Myjnia", 3500))),
                GroupCost(7000, "Parkingi i opłaty drogowe", 1200, listOf(GroupCost(7001, "Parking", 1200))),
            ),
            stats.groups,
        )
        assertEquals(stats.totalGr, stats.groups.sumOf { it.amountGr })
        assertEquals("sama kategoria główna nie ma czego rozwijać", emptyList<GroupCost>(), stats(Period.year(2026)).groups.first { it.id == 4000L }.parts)
    }

    @Test
    fun `zakup auta jest osobno, dopóki się go nie doliczy`() {
        val more = entries + Expense(9, 1, day("11-20"), null, listOf(ExpenseItem(2001, 5000000), ExpenseItem(BuiltInCategories.CAR_WASH, 3000)))
        val driving = stats(november, more)
        assertEquals(55240L, driving.totalGr)
        assertEquals(true, driving.hasPurchase)
        assertEquals(46L to 4241L, driving.grPerKm to driving.grPerKmWithPurchase)
        val all = Statistics.build(more, categories, november, today, withPurchase = true)
        assertEquals(5055240L, all.totalGr)
        assertEquals(5055240L, all.months.single().amountGr)
        assertEquals("Zakup i finansowanie", all.groups.first().name)
        assertEquals("koszt jazdy nie zależy od przełącznika", 46L, all.grPerKm)
        assertEquals("zakup w innym miesiącu nadal włącza przełącznik", true, stats(Period.month(YearMonth.of(2026, 12)), more).hasPurchase)
        assertEquals(null, stats(november).grPerKmWithPurchase)
    }

    @Test
    fun `granice okresu należą do okresu`() {
        val edge = listOf(expense(1, "11-01", 100), expense(2, "11-30", 10), expense(3, "10-31", 1), expense(4, "12-01", 1))
        assertEquals(110L, stats(november, edge).totalGr)
    }

    /** Dwa pełne lata: co miesiąc tankowanie za 300 zł i 1000 km, a w marcu ubezpieczenie. */
    private fun twoYears(until: LocalDate): List<Entry> = (0..23).flatMap { i ->
        val date = LocalDate.of(2025, 1, 10).plusMonths(i.toLong())
        listOfNotNull(
            refuel(i + 1L, "01-01", 10000 + 1000 * i, 50.0, 30000).copy(date = date, station = if (i % 3 == 0) "Tania" else "Droga", priceMilli = if (i % 3 == 0) 5900 else 6200),
            if (date.monthValue == 3) expense(100L + i, "01-01", if (date.year == 2025) 100000 else 120000).copy(date = date) else null,
        )
    }.filter { it.date <= until }

    @Test
    fun `średnia na miesiąc nie zaniża się przez miesiąc, który trwa, ani przez czas przed historią`() {
        val whole = Statistics.build(twoYears(today), categories, Period.year(2025), today)
        assertEquals(460000L, whole.totalGr)
        assertEquals(Math.round(460000 / (22 / 31.0 + 11)), whole.grPerMonth)
        val next = Statistics.build(twoYears(today), categories, Period.year(2026), today)
        assertEquals("grudzień liczy się jako 23 z 31 dni", Math.round(480000 / (11 + 23 / 31.0)), next.grPerMonth)
        val closed = Statistics.build(twoYears(today), categories, Period.year(2026), LocalDate.of(2027, 2, 1))
        assertEquals("a po zamknięciu roku to po prostu suma przez 12", 40000L, closed.grPerMonth)
    }

    @Test
    fun `za krótko, żeby liczyć średnią miesięczną`() {
        val stats = Statistics.build(listOf(refuel(1, "12-10", 1000), refuel(2, "12-20", 1500)), categories, Period.year(2026), today)
        assertNull(stats.grPerMonth)
        assertNull(stats.kmPerMonth)
        assertEquals(50, stats.kmPerDay)
        assertNull("z dziesięciu dni nie ma czego przewidywać", stats.yearEndKm)
    }

    @Test
    fun `jazda w miesiącach sumuje się do przebiegu okresu`() {
        val stats = stats(Period.year(2026))
        assertEquals(listOf(0, 1192, 639), stats.drives.map { it.km })
        assertEquals(stats.km, stats.drives.sumOf { it.km })
        assertEquals(listOf(null, 4383L, 9584L), stats.drives.map { it.grPer100Km })
        assertEquals("Olej i filtr", stats.drives.last().top?.title)
        assertEquals("październik zaczęty w środku, grudzień jeszcze trwa", listOf(false, true, false), stats.drives.map { it.whole })
    }

    @Test
    fun `miesiąc bez odczytu licznika nie zawyża tempa następnego`() {
        val gap = listOf(refuel(1, "08-31", 1000), refuel(2, "10-10", 1800), refuel(3, "10-30", 2500), expense(4, "09-10"))
        val drives = stats(Period.year(2026), gap).drives.filter { it.month.monthValue in 9..10 }
        assertEquals(listOf(0, 1500), drives.map { it.km })
        assertEquals("1500 km w 60 dni, a nie w 31", listOf(null, 25), drives.map { it.kmPerDay })
        assertEquals("tyle samo co w statystykach samego października", 25, stats(Period.month(YearMonth.of(2026, 10)), gap).kmPerDay)
    }

    @Test
    fun `dwa wpisy z jednego dnia i z tym samym przebiegiem to brak tempa, a nie błąd`() {
        val sameDay = listOf(refuel(1, "11-10", 1000), expense(2, "11-10", km = 1000))
        val drive = stats(november, sameDay).drives.single()
        assertEquals(0, drive.km)
        assertNull(drive.kmPerDay)
        assertNull(stats(Period.year(2026), sameDay).kmPerDay)
    }

    @Test
    fun `kilka kilometrów to za mało na koszt 100 km`() {
        val barely = stats(november, listOf(refuel(1, "11-01", 1000), refuel(2, "11-20", 1099)))
        assertNull(barely.drives.single().grPer100Km)
        assertEquals(99, barely.drives.single().km)
    }

    @Test
    fun `przewidywany przebieg tylko w roku, który trwa, i tylko dla auta, które jest`() {
        val soFar = twoYears(day("06-30"))
        val stats = Statistics.build(soFar, categories, Period.year(2026), day("06-30"))
        assertEquals("od odczytu z grudnia do czerwcowego", 6000, stats.km)
        assertEquals(33, stats.kmPerDay)
        // 6000 km w 182 dni, a od 10 czerwca do końca roku zostały 204
        assertEquals(12730, stats.yearEndKm)
        assertNull(Statistics.build(soFar, categories, Period.year(2026), day("06-30"), former = day("06-15")).yearEndKm)
        assertNull(Statistics.build(soFar, categories, Period.month(YearMonth.of(2026, 6)), day("06-30")).yearEndKm)
        assertNull(Statistics.build(twoYears(today), categories, Period.year(2025), today).yearEndKm)
    }

    @Test
    fun `po sprzedaży auta nie ma pustych miesięcy ani zaniżonej średniej`() {
        val stats = Statistics.build(twoYears(day("04-15")), categories, Period.year(2026), today, former = day("04-15"))
        assertEquals(4, stats.months.size)
        assertEquals(4, stats.drives.size)
        assertEquals(Math.round(240000 / 3.5), stats.grPerMonth)
    }

    @Test
    fun `rok do roku liczy oba lata do tego samego dnia`() {
        val entries = twoYears(day("03-20"))
        val compare = Statistics.yearOnYear(entries, categories, 2026, day("03-20"))!!
        assertEquals("3 tankowania i ubezpieczenie", 210000L to 190000L, compare.nowGr to compare.beforeGr)
        assertEquals("do dziś", ChartPoint(day("03-20"), 210000), compare.now.last())
        assertEquals("poprzedni rok jest cały", ChartPoint(LocalDate.of(2025, 12, 31), 460000), compare.before.last())
        assertEquals(listOf(4, 13), listOf(compare.now.size, compare.before.size))
        assertNull("2024 nie ma wpisów", Statistics.yearOnYear(entries, categories, 2025, day("03-20")))
        assertNull("sama końcówka poprzedniego roku to za mało", Statistics.yearOnYear(entries.filter { it.date >= LocalDate.of(2025, 11, 1) }, categories, 2026, day("03-20")))
        val full = Statistics.yearOnYear(twoYears(today), categories, 2026, LocalDate.of(2027, 1, 5))!!
        assertEquals("zamknięte lata porównują się w całości", 480000L to 460000L, full.nowGr to full.beforeGr)
        assertEquals(13, full.now.size)
    }

    @Test
    fun `tankowania - litry, średnia cena, odległości i stacje`() {
        val fuel = Statistics.build(twoYears(today), categories, Period.year(2026), today).fuel!!
        assertEquals(listOf(360000L, 600000L), listOf(fuel.amountGr, fuel.volumeMl))
        assertEquals(12, fuel.count)
        assertEquals("ważona litrami", 6100L, fuel.priceMilli)
        assertEquals(3000L, fuel.grPer100Km)
        assertEquals(1000, fuel.kmBetween)
        assertEquals(listOf(StationPrice("Tania", 4, 5900, 5000), StationPrice("Droga", 8, 6200, 5000)), fuel.stations)
        assertNull(stats(november, listOf(expense(1, "11-10"))).fuel)
    }

    @Test
    fun `najdłuższy bak nie obejmuje odcinka z dolewaniem, a pominięte tankowanie nie liczy się do odległości`() {
        val topped = listOf(refuel(1, "11-01", 1000), refuel(2, "11-05", 1500, full = false), refuel(3, "11-10", 2000), refuel(4, "11-20", 2600), refuel(5, "11-28", 4000, missed = true))
        val fuel = stats(november, topped).fuel!!
        assertEquals(ChartPoint(day("11-20"), 600), fuel.longestTank)
        assertEquals("500, 500 i 600", 533, fuel.kmBetween)
    }

    @Test
    fun `największe wydatki od najdroższego, bez rzeczy z zakupu auta`() {
        val mixed = Expense(9, 1, day("11-20"), null, listOf(ExpenseItem(2001, 5000000), ExpenseItem(BuiltInCategories.CAR_WASH, 3000)), place = "Salon")
        val costs = stats(november, entries + mixed).costs
        assertEquals(listOf(26156L, 24884L, 3000L, 1200L), costs.map { it.amountGr })
        assertEquals(BigCost(9, 1, day("11-20"), "Myjnia", 3000, "Salon", refuel = false), costs[2])
        val all = Statistics.build(entries + mixed, categories, november, today, withPurchase = true).costs
        assertEquals(5003000L, all.first().amountGr)
    }

    @Test
    fun `kilka aut razem ma koszty, ale nie ma jazdy ani tankowań`() {
        val both = Statistics.together(entries, categories, Period.year(2026), today)
        assertEquals(entries.sumOf { it.amountGr }, both.totalGr)
        assertEquals(listOf(null, null, null, null, null), both.run { listOf(km, fuel, kmPerMonth, kmPerDay, yearEndKm) })
        assertEquals(emptyList<MonthDrive>(), both.drives)
        assertEquals(8, both.costs.size)
    }

    @Test
    fun `zakres od połowy miesiąca liczy w miesiącach tylko swoją część`() {
        val entries = (0..11).map { refuel(it + 1L, "03-01", 1000 + 500 * it, amount = 30000).copy(date = day("02-24").plusDays(14L * it)) }
        val range = Period(day("03-15"), day("05-15"))
        val stats = stats(range, entries)
        assertEquals(stats.km, stats.drives.sumOf { it.km })
        assertEquals(stats.totalGr, stats.drives.sumOf { it.costGr })
        assertEquals("marzec bez tankowania sprzed zakresu", listOf(500, 1000, 500), stats.drives.map { it.km })
    }

    @Test
    fun `miesiąc bez odczytu, pierwszy odczyt i kilometry z dłuższego czasu`() {
        val gap = listOf(refuel(1, "02-10", 1000), refuel(2, "03-10", 1500), expense(3, "04-10"), refuel(4, "06-10", 4000), refuel(5, "07-10", 4500))
        val drives = Statistics.build(gap, categories, Period.year(2026), day("07-20")).drives
        assertEquals(listOf(true, true, false, false, true, true), drives.map { it.reading })
        assertEquals(listOf(true, false, false, false, false, false), drives.map { it.firstReading })
        assertEquals(listOf(false, false, false, false, true, false), drives.map { it.afterGap })
        assertEquals(listOf(0, 500, 0, 0, 2500, 500), drives.map { it.km })
        assertEquals("2500 km w 92 dni", 27, drives[4].kmPerDay)
    }

    @Test
    fun `średnie kilometry na miesiąc nie spadają między tankowaniami`() {
        val monthly = (0..6).map { refuel(it + 1L, "01-10", 10000 + 1000 * it).copy(date = LocalDate.of(2025, 8, 10).plusMonths(it.toLong())) }
        for (today in listOf(day("02-10"), day("03-08"))) assertEquals("$today", 982, Statistics.build(monthly, categories, Period.year(2026), today).kmPerMonth)
    }

    @Test
    fun `na kilkunastu kilometrach nie liczy się koszt 100 km`() {
        val stats = stats(november, listOf(refuel(1, "11-01", 1000), refuel(2, "11-20", 1020)))
        assertEquals(20, stats.km)
        assertNull(stats.grPer100Km)
        assertNull(stats.fuel!!.grPer100Km)
    }

    @Test
    fun `koszt po sprzedaży auta wchodzi do porównania z poprzednim rokiem`() {
        val entries = twoYears(day("04-15")) + expense(500, "05-20", 150000)
        val compare = Statistics.yearOnYear(entries, categories, 2026, today, former = day("05-01"))!!
        assertEquals("4 tankowania, ubezpieczenie i rachunek po sprzedaży", 390000L, compare.nowGr)
        assertEquals(day("05-20"), compare.now.last().date)
        assertEquals("pięć tankowań i ubezpieczenie", 250000L, compare.beforeGr)
        assertNull("następny rok bez kosztów", Statistics.yearOnYear(entries, categories, 2027, LocalDate.of(2027, 3, 1), former = day("05-01")))
    }

    @Test
    fun `kilka sprzedanych aut nie ma pustych miesięcy po sprzedaży`() {
        val both = Statistics.together(twoYears(day("04-15")), categories, Period.year(2026), today, former = day("04-15"))
        assertEquals(4, both.months.size)
        assertEquals(Math.round(240000 / 3.5), both.grPerMonth)
    }

    /** Dwadzieścia cztery tankowania w roku: latem 6, a zimą 8 litrów na 100 km. */
    private val year = (0..24).map { i ->
        val date = LocalDate.of(2026, 1, 1).plusDays(i * 15L)
        val litres = if (date.monthValue in 4..9) 30.0 else 40.0
        refuel(i + 1L, "01-01", 10000 + 500 * i, litres, Math.round(litres * 600)).copy(date = date, station = if (i % 2 == 0) "Róg" else "Obwodnica")
    }

    @Test
    fun `paliwo - co ile dni, ostatnie baki, lato i zima, rekordy i dwutlenek węgla`() {
        val fuel = Statistics.build(year, categories, Period.year(2026), today = LocalDate.of(2026, 12, 31)).fuel!!
        assertEquals(15, fuel.daysBetween)
        assertEquals(8000L, fuel.lastTanksMl)
        val winter = year.drop(1).count { it.volumeMl == 40000L }
        // Zimą na każde 500 km idzie 10 litrów więcej, po 6 zł
        assertEquals(Seasons(6000, 8000, winter * 6000L), fuel.seasons)
        assertEquals(listOf(6000L, 8000L), fuel.records.run { listOf(best!!.mlPer100Km, worst!!.mlPer100Km) })
        assertEquals(40000L, fuel.records.biggest!!.volumeMl)
        val litres = year.sumOf { it.volumeMl } / 1000
        assertEquals(litres * 2310, fuel.co2Grams)
        // 7,x l/100 km razy 2310 g
        assertEquals((stats(Period.year(2026), year).mlPer100Km!! * 2310 / 100_000.0).let { Math.round(it).toInt() }, fuel.co2PerKm)
        assertTrue("spalanie po tankowaniu na stacji", fuel.stations.all { it.mlPer100Km!! in 6000..8000 })
    }

    @Test
    fun `mało tankowań to brak rekordów i pór roku, a dwóch paliw się nie porównuje`() {
        val few = stats(november).fuel!!
        assertEquals(listOf(null, null, null, null), listOf(few.seasons, few.lastTanksMl, few.records.best, few.records.cheapest))
        assertEquals("od poprzedniego tankowania sprzed okresu", 19, few.daysBetween)
        val mixed = year.map { if (it.id % 2 == 0L) it.copy(fuel = FuelType.LPG) else it }
        val fuel = Statistics.build(mixed, categories, Period.year(2026), LocalDate.of(2026, 12, 31)).fuel!!
        assertEquals(listOf(null, null, null), listOf(fuel.seasons, fuel.lastTanksMl, fuel.records.best))
        assertTrue(fuel.records.cheapest != null)
    }

    @Test
    fun `cały rok to to, co już wydano, i reszta w dotychczasowym tempie`() {
        // Od 1 stycznia do 30 czerwca 100 zł co 10 dni i polisa za 900 zł
        val half = (0..18).map { expense(it + 1L, "01-01", 10000, BuiltInCategories.PARKING).copy(date = LocalDate.of(2026, 1, 1).plusDays(it * 10L)) } + expense(50, "02-01", 90000)
        val stats = Statistics.build(half, categories, Period.year(2026), day("06-30"))
        // 2800 zł, a potem 1900 zł na 181 dni przez 184 dni; polisy drugi raz nie będzie
        assertEquals(473000L, stats.yearEndGr)
        assertEquals(Math.round(280000.0 / 181), stats.grPerDay)
        assertNull("rok, który już minął", Statistics.build(half, categories, Period.year(2025), day("06-30")).yearEndGr)
        assertNull("miesiąc", Statistics.build(half, categories, Period.month(YearMonth.of(2026, 6)), day("06-30")).yearEndGr)
        assertNull("razem z zakupem auta", Statistics.build(half, categories, Period.year(2026), day("06-30"), withPurchase = true).yearEndGr)
        assertNull("dawne auto", Statistics.build(half, categories, Period.year(2026), day("06-30"), former = day("06-10")).yearEndGr)
        assertNull("ostatni dzień roku", Statistics.build(half, categories, Period.year(2026), day("12-31")).yearEndGr)
    }

    @Test
    fun `posiadanie to ubezpieczenie i przegląd, a reszta to jazda`() {
        val all = year + expense(90, "03-05", 120000)
        val standing = Statistics.build(all, categories, Period.year(2026), LocalDate.of(2026, 12, 31)).standing!!
        val driving = year.sumOf { it.amountGr }
        assertEquals(Standing(120000, 10000, driving, costPer100Km(driving, 12000)), standing)
        val summer = Statistics.build(all.filter { it.date < day("06-01") }, categories, Period.year(2026), day("05-31")).standing!!
        assertEquals("polisa jest na rok, a nie na pięć miesięcy", 10000L, summer.fixedPerMonthGr)
        assertNull(Statistics.build(year, categories, Period.year(2026), today).standing)
    }

    @Test
    fun `prognoza roku nie dolicza polisy drugi raz, a tę, która dopiero będzie, dolicza`() {
        fun year(year: Int, policy: String) = (1..12).map { expense(year * 100L + it, "01-01", 50000, BuiltInCategories.PARKING).copy(date = LocalDate.of(year, it, 5)) } +
            expense(year * 100L + 50, "01-01", 250000).copy(date = LocalDate.parse("$year-$policy"))
        fun forecast(policy: String, today: String) = Statistics.build((year(2025, policy) + year(2026, policy)).filter { it.date <= day(today) }, categories, Period.year(2026), day(today)).yearEndGr!!
        // Prawdziwy rok to 8500 zł
        listOf("01-31", "03-31", "06-30", "09-30").forEach { assertEquals(it, 850000.0, forecast("01-10", it).toDouble(), 15000.0) }
        listOf("01-31", "06-30", "09-30").forEach { assertEquals("polisa w listopadzie, $it", 850000.0, forecast("11-10", it).toDouble(), 15000.0) }
    }
}
