package pl.autobudzet.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaleReportTest {
    private val today = day("12-30")
    private val car = Car(1, "Moje auto", FuelType.BENZYNA, 10_000, make = "Marka", model = "Model", year = 2019, plate = "XX 00000", vin = "ZMYSLONY0VIN00000", bought = Bought(4_567_800, LocalDate.of(2025, 11, 5)))
    private val everything = ReportChoice(ids = true, places = true, notes = true)
    private val entries = listOf(
        refuel(1, "01-10", 10_000), refuel(2, "03-10", 12_000, litres = 130.0, amount = 78_000), refuel(3, "06-10", 14_000, litres = 140.0, amount = 84_000),
        Expense(4, 1, day("04-14"), 13_000, listOf(ExpenseItem(BuiltInCategories.OIL, 30_000, "5W30"), ExpenseItem(4003, 8_000, "Filtr oleju"), ExpenseItem(BuiltInCategories.SERVICE, 1_000, ServiceJobs.UNDIVIDED)), place = "Warsztat Róg"),
        expense(5, "10-12", 14_900, BuiltInCategories.INSPECTION, km = 15_000), expense(6, "11-10", 16_000, BuiltInCategories.TYRE_CHANGE), expense(7, "03-14", 112_000, BuiltInCategories.POLICY, description = "OC; PZU"),
        expense(8, "05-01", 3_500, BuiltInCategories.CAR_WASH), expense(9, "02-01", 123_456, BuiltInCategories.INSTALLMENT, km = 11_000), expense(10, "01-05", 4_567_800, BuiltInCategories.CAR_PRICE, km = 9_900),
    )

    private fun report(choice: ReportChoice = ReportChoice(), car: Car = this.car, entries: List<Entry> = this.entries, reminders: List<Reminder> = emptyList(), today: LocalDate = this.today) =
        saleReport(car, entries, BuiltInCategories.all, reminders, choice, today)

    private fun List<ReportFigure>.texts() = map { "${it.label}: ${it.value} ${it.unit}".trim() }

    @Test
    fun `pierwsza strona - auto, przebieg i to, o co kupujący pyta najpierw`() {
        val report = report(reminders = listOf(Reminder(1, 1, "Badanie techniczne", LocalDate.of(2027, 10, 12), null, 12, null, time = LocalTime.of(18, 0)), Reminder(2, 1, " olej i filtr", null, 28_000, null, 15_000)))
        assertEquals("Marka Model, 2019" to "Benzyna", report.title to report.subtitle)
        assertEquals(listOf("Przebieg: 15 000 km", "U właściciela od: lis 2025", "Przejechane od sty 2026: 5 100 km", "Średnio na rok: 6 650 km"), report.figures.texts())
        assertEquals(
            listOf(
                "Ostatni olej: 14.04.2026, 13 000 km", "Ostatnie badanie techniczne: 12.10.2026, 15 000 km", "Ostatnia zmiana opon: 10.11.2026",
                "Termin: Badanie techniczne: 12.10.2027", "Termin: Olej i filtr: 28 000 km",
            ),
            report.facts.texts(),
        )
        assertEquals(listOf("Prace przy aucie: 699 zł", "Średnie spalanie: 6,8 l/100 km", "Koszt kilometra: 0,73 zł", "Koszt miesiąca: 319 zł"), report.summary.texts())
        assertEquals("zmiana opon po ostatnim odczycie licznika jest tylko na liście", 2, report.odometer!!.events.size)
    }

    @Test
    fun `lista prac jest od najnowszej i ma tylko to, na co właściciel pozwolił`() {
        assertEquals(
            listOf(
                ReportWork(day("11-10"), null, listOf("Wymiana sezonowa"), WorkKind.TYRES, 16_000, null, null),
                ReportWork(day("10-12"), 15_000, listOf("Badanie techniczne"), WorkKind.INSPECTION, 14_900, null, null),
                ReportWork(day("04-14"), 13_000, listOf("Wymiana oleju", "Filtr oleju"), WorkKind.SERVICE, 39_000, null, null),
            ),
            report().works,
        )
        assertEquals(ReportWork(day("04-14"), 13_000, listOf("Wymiana oleju", "Filtr oleju"), WorkKind.SERVICE, 39_000, "Warsztat Róg", "5W30"), report(everything).works.last())
        assertEquals(listOf(null, null, null), report(ReportChoice(amounts = false)).works.map { it.amountGr })
        assertFalse("bez kwot nie ma też ich sumy", report(ReportChoice(amounts = false)).summary.any { it.label == "Prace przy aucie" })
    }

    @Test
    fun `zakup, kredyt i raty nie trafiają do raportu, a numery auta tylko na życzenie`() {
        assertEquals(emptyList<String>(), report().ids)
        assertEquals(listOf("Rejestracja XX 00000", "VIN ZMYSLONY0VIN00000"), report(everything).ids)
        val usual = report().toString()
        for (secret in listOf("XX 00000", "ZMYSLONY", "Warsztat", "PZU")) assertFalse(secret, secret in usual)
        val all = report(everything).toString()
        for (secret in listOf("45678", "45 678", "4567800", "1234", "Rata", "Cena auta", "Zakup")) assertFalse(secret, secret in all)
        assertEquals("sam odczyt licznika z tych dni zostaje", listOf(9_900, 10_000, 11_000), report(everything).odometer!!.readings.map { it.km }.take(3))
        assertEquals("a bez odczytu nie zostaje nic", 1, report(everything, entries = entries.take(1) + expense(11, "03-01", 123_456, BuiltInCategories.INSTALLMENT)).months.count { it.amountGr > 0 })
        assertFalse(report(everything).costs!!.rows.any { it.mainId == BuiltInCategories.PURCHASE })
    }

    @Test
    fun `wolny tekst właściciela wychodzi tylko z notatkami, a o kredycie nigdy`() {
        val own = listOf(
            expense(20, "05-05", 60_000, BuiltInCategories.SERVICE, km = 13_500, description = "Po stłuczce, u Jana, tel. 600"), expense(21, "05-06", 77_700, BuiltInCategories.OTHER, description = "Rata za auto"),
            expense(22, "05-07", 88_800, 9001, description = null), expense(23, "05-08", 99_900, BuiltInCategories.OTHER, description = "odsetki, 5 rat"), expense(24, "05-09", 4_200, BuiltInCategories.OTHER, description = "Kratka i narty"),
        )
        val categories = BuiltInCategories.all + Category(9001, "Kredyt stary", false, BuiltInCategories.OTHER)
        val terms = listOf("Rata kredytu 1 234 zł", "Olej u Jana 600", "Leasing").mapIndexed { i, name -> Reminder(i + 1L, 1, name, day("12-31"), null, null, null) }
        fun report(choice: ReportChoice) = saleReport(car, entries + own, categories, terms, choice, today)
        val usual = report(ReportChoice())
        for (secret in listOf("stłuczce", "Jana", "tel.", "Rata", "Kredyt", "odsetki", "Leasing", "77700", "88800", "99900")) assertFalse(secret, secret in usual.toString())
        assertEquals("sama nazwa kategorii", listOf("Serwis i naprawy"), usual.works.first { it.date == day("05-05") }.names)
        assertEquals("zwykłe „Inne” zostaje", 4_200L, usual.costs!!.rows.single { it.name == "Inne" }.totalGr)
        val all = report(everything)
        assertEquals(listOf("Po stłuczce, u Jana, tel. 600"), all.works.first { it.date == day("05-05") }.names)
        for (secret in listOf("Rata", "Kredyt", "odsetki", "Leasing", "77700", "88800", "99900")) assertFalse(secret, secret in all.toString())
    }

    @Test
    fun `terminy bez żadnej pracy, faktura z samą sumą i praca bez ceny`() {
        val term = listOf(Reminder(1, 1, "Opony", day("12-31"), null, null, null))
        assertEquals("bez prac przełącznik jest wyłączony, więc terminów też nie ma", emptyList<ReportFigure>(), report(entries = entries.take(3), reminders = term).facts)
        val bulbs = Expense(30, 1, day("06-01"), 13_900, listOf(ExpenseItem(6003, 0), ExpenseItem(6004, 0), ExpenseItem(BuiltInCategories.UPKEEP, 12_000, ServiceJobs.UNDIVIDED)))
        assertEquals(listOf("Wycieraczki", "Żarówki") to 12_000L, report(entries = listOf(entries[0], bulbs)).works.single().let { it.names to it.amountGr })
        assertEquals("zero to brak ceny", null, report(entries = listOf(entries[0], expense(31, "06-01", 0, BuiltInCategories.OIL))).works.single().amountGr)
        assertEquals("bez daty zakupu nie wiadomo, od kiedy auto jest u właściciela", "Wpisy od: sty 2026", report(car = car.copy(bought = null)).figures.texts()[1])
        val mixed = report(entries = entries.map { if (it.id == 3L) (it as Refuel).copy(fuel = FuelType.LPG) else it })
        assertFalse("benzyna i gaz nie mają wspólnego najlepszego baku", mixed.fuel?.figures.orEmpty().any { "bak" in it.label })
    }

    @Test
    fun `tabela kosztów zgadza się z sumą, a dawniejsze lata są w jednej kolumnie`() {
        val table = report().costs!!
        assertEquals(listOf("2026"), table.years)
        assertEquals(listOf("Paliwo i ładowanie", "Ubezpieczenie i formalności", "Serwis i naprawy", "Opony i koła", "Eksploatacja i czystość"), table.rows.map { it.name })
        assertEquals(CostRow(null, "Razem", listOf(372_400), 372_400, 73), table.total)
        val old = (2020..2025).map { year -> expense(year.toLong(), "01-01", 1000L * (year - 2010), BuiltInCategories.OIL).copy(date = LocalDate.of(year, 6, 1)) }
        val long = report(entries = entries + old).costs!!
        assertEquals(listOf("do 2023", "2024", "2025", "2026"), long.years)
        assertEquals(listOf<Long>(10_000 + 11_000 + 12_000 + 13_000, 14_000, 15_000, 372_400), long.total.byYearGr)
        assertEquals(long.total.totalGr, long.rows.sumOf { it.totalGr })
        assertEquals(YearMonth.of(2020, 6) to YearMonth.of(2026, 12), report(entries = entries + old).months.run { first().month to last().month })
    }

    @Test
    fun `części, których właściciel nie chce, są puste`() {
        val nothing = report(ReportChoice(works = false, costs = false, fuel = false))
        assertEquals(listOf(emptyList<Any>(), emptyList(), emptyList(), emptyList()), listOf(nothing.works, nothing.facts, nothing.summary, nothing.months))
        assertEquals(null to null, nothing.costs to nothing.fuel)
        assertEquals("spalanie z ostatniego roku", listOf("Tankowania: 3", "Zatankowane: 310 l", "Najlepszy bak: 6,5 l/100 km", "Najgorszy bak: 7,0 l/100 km"), report().fuel!!.figures.texts())
    }

    @Test
    fun `puste auto, dawne auto i wpisy z przyszłości`() {
        val empty = report(entries = emptyList(), car = car.copy(make = null, model = " ", year = null, bought = null))
        assertEquals("Moje auto", empty.title)
        assertEquals(listOf("Przebieg: 10 000 km"), empty.figures.texts())
        assertEquals(null, empty.costs)
        val former = report(car = car.copy(former = Former(day("07-01"), km = 14_500)), reminders = listOf(Reminder(1, 1, "Olej", null, 28_000, null, null)))
        assertEquals("Przebieg: 14 500 km", former.figures.texts().first())
        assertEquals("do dnia rozstania i bez następnych terminów", listOf("Ostatni olej: 14.04.2026, 13 000 km"), former.facts.texts())
        assertEquals(1, former.works.size)
        assertTrue(report(entries = entries + expense(99, "12-31", category = BuiltInCategories.TIMING_BELT)).works.none { it.date > today })
    }
}
