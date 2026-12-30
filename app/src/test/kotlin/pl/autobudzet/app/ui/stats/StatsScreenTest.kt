package pl.autobudzet.app.ui.stats

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.centerLeft
import androidx.compose.ui.test.centerRight
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.actions
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.entry.SAVE_FAILED
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.refuel
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.Bought
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Credit
import pl.autobudzet.core.Dates
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.History
import pl.autobudzet.core.Loan
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Period
import pl.autobudzet.core.Refuel
import pl.autobudzet.core.Worth
import pl.autobudzet.core.installment

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A41)
class StatsScreenTest : FormTest() {
    @get:Rule val rule = createComposeRule()

    private fun model(saved: SavedStateHandle = SavedStateHandle()): StatsViewModel {
        runBlocking { repo.save(sampleEntries.last()) }
        return StatsViewModel(saved, repo) { today }.also { it.state.await { s -> s != null } }
    }

    private fun open(model: StatsViewModel, fontScale: Float = 1f) = rule.show(fontScale) {
        val state by model.state.collectAsState()
        StatsScreen(state, today, model, actions(), opened::add)
    }

    private val opened = mutableListOf<Long>()

    private fun tab(name: String) = rule.onNodeWithText(name).performClick()

    private fun StatsViewModel.await(what: (StatsUiState) -> Boolean) = state.await { it != null && what(it) }!!

    @Test fun `domyślnie bieżący rok`() {
        val state = model().await { true }
        assertEquals(StatsMode.YEAR, state.mode)
        assertEquals("2026", state.label)
        assertEquals(Period.year(2026), state.period)
        assertEquals(false, state.hasNext)
    }

    @Test fun `strzałki zmieniają okres, ale nie dalej niż dziś`() {
        val model = model()
        model.setMode(StatsMode.MONTH)
        assertEquals("Grudzień 2026", model.await { it.mode == StatsMode.MONTH }.label)
        model.previous()
        val november = model.await { it.label == "Listopad 2026" }
        assertEquals(true, november.hasNext)
        assertEquals(52240L, november.stats.totalGr)
        model.next()
        model.await { it.label == "Grudzień 2026" }
        model.next()
        assertEquals("Grudzień 2026", model.await { true }.label)
    }

    @Test fun `zakres zamienia daty podane odwrotnie i przetrwa zamknięcie aplikacji`() {
        val saved = SavedStateHandle()
        val model = model(saved)
        model.setMode(StatsMode.RANGE)
        model.setFrom(LocalDate.of(2026, 12, 1))
        model.setTo(LocalDate.of(2026, 11, 1))
        val state = model.await { it.mode == StatsMode.RANGE && it.period.from == LocalDate.of(2026, 11, 1) }
        assertEquals(Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), state.period)
        val restored = StatsViewModel(SavedStateHandle(saved.keys().associateWith { saved[it] }), repo) { today }
        assertEquals(state.period, restored.await { true }.period)
    }

    @Test fun `ogółem - liczby, wykres kosztów i podział`() {
        open(model())
        rule.onNodeWithText("2 272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("6,9 l/100 km").assertIsDisplayed()
        rule.onNodeWithText("1,24 zł").assertIsDisplayed()
        rule.onNodeWithText("1 831 km").assertIsDisplayed()
        rule.onNodeWithText("Średnio na miesiąc").assertIsDisplayed()
        rule.onNodeWithContentDescription("Następny okres").assertIsNotEnabled()
        rule.photo("statystyki")
        rule.onNodeWithContentDescription("Koszty w miesiącach: Październik 2026 1 138 zł, Listopad 2026 522 zł, Grudzień 2026 612 zł").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Grudzień 2026").assertIsDisplayed()
        rule.onNodeWithText("Paliwo i ładowanie").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("1 026 zł").assertIsDisplayed()
        assertEquals("z dwóch miesięcy historii nie ma porównania z poprzednim rokiem", 0, rule.onAllNodesWithText("Rok do roku").fetchSemanticsNodes().size)
        rule.photo("statystyki-dol")
    }

    @Test fun `dotknięcie słupka pokazuje jego miesiąc`() {
        open(model())
        val chart = rule.onNodeWithContentDescription("Koszty w miesiącach: ", substring = true).performScrollTo()
        chart.performTouchInput { click(centerLeft + Offset(width * 0.25f, 0f)) }
        rule.onNodeWithText("Październik 2026").assertIsDisplayed()
        rule.onNodeWithText("1 137,60 zł").assertIsDisplayed()
        rule.onNodeWithText("formalności 890 zł, paliwo 248 zł").assertIsDisplayed()
        chart.performTouchInput { click(center) }
        rule.onNodeWithText("522,40 zł").assertIsDisplayed()
    }

    @Test fun `koszty - wybrana kategoria na tle reszty, koszt 100 km i największe wydatki`() {
        open(model())
        tab("Koszty")
        rule.onNodeWithText("2 272 zł").assertIsDisplayed()
        // Od pierwszego wpisu do dziś są 63 dni
        rule.photo("statystyki-koszty")
        rule.onNodeWithText("45%, 16,29 zł na dzień").performScrollTo().assertIsDisplayed()
        // Pierwszy wiersz jest w podziale, drugi w koszcie 100 km
        rule.onAllNodesWithText("Serwis i naprawy")[0].performScrollTo().performClick()
        rule.onAllNodesWithText("309,30 zł")[0].assertIsDisplayed()
        rule.onNodeWithContentDescription("W miesiącach, zł: ", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals("wykres jest o dotkniętej kategorii: podział, opis wykresu i koszt 100 km", 3, rule.onAllNodesWithText("Serwis i naprawy").fetchSemanticsNodes().size)
        rule.photo("statystyki-koszty-kategoria")
        rule.onNodeWithText("Ile kosztuje 100 km").performScrollTo()
        rule.onNodeWithText("razem 124,11 zł").assertIsDisplayed()
        rule.onNodeWithText("Ubezpieczenie", substring = false).performScrollTo().performClick()
        assertEquals(1, opened.size)
        assertEquals("tankowań nie ma wśród największych wydatków roku", 0, rule.onAllNodesWithText("Tankowanie").fetchSemanticsNodes().size)
        rule.photo("statystyki-koszty-dol")
    }

    @Test fun `paliwo - spalanie, ceny i odległości`() {
        open(model())
        tab("Paliwo")
        rule.onNodeWithText("Najmniej 6,8 (29\u00A0listopada), najwięcej 7,1 (8\u00A0listopada)").assertIsDisplayed()
        rule.onNodeWithText("Zatankowane 4 razy").assertIsDisplayed()
        rule.photo("statystyki-paliwo")
        rule.onNodeWithContentDescription("Cena litra: 4 pomiary, od 6,08 do 6,19, ostatni 6,08").performScrollTo().assertIsDisplayed()
        val chart = rule.onNodeWithContentDescription("Spalanie: 3 pomiary, od 6,8 do 7,1, ostatni 6,9").performScrollTo().assertIsDisplayed()
        chart.performTouchInput { click(centerRight - Offset(20f, 0f)) }
        rule.onNodeWithText("21 grudnia 2026").assertIsDisplayed()
        rule.photo("statystyki-paliwo-dol")
    }

    @Test fun `przebieg - kilometry, koszt 100 km i rekordy`() {
        open(model())
        tab("Przebieg")
        rule.onNodeWithText("1 831 km").assertIsDisplayed()
        rule.onNodeWithText("Średnio 31 km dziennie. Do końca roku będzie około 2 140 km.").assertIsDisplayed()
        rule.onNodeWithText("29 km dziennie").assertIsDisplayed()
        rule.photo("statystyki-przebieg")
        rule.onNodeWithText("612 zł na 639 km. Poza paliwem najwięcej: Olej i filtr, 309 zł.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Najdłuższa trasa na jednym baku").performScrollTo().assertIsDisplayed()
        rule.photo("statystyki-przebieg-dol")
    }

    /** Dwa lata zmyślonych wpisów, żeby było co porównywać. */
    private fun twoYears() = runBlocking {
        val month = listOf(980, 1040, 1180, 1260, 1390, 1310, 1850, 1720, 1240, 1190, 1050, 1110)
        val use = listOf(7.4, 7.3, 7.0, 6.8, 6.6, 6.5, 6.4, 6.5, 6.7, 6.8, 7.0, 7.2)
        val price = listOf(6020, 6050, 6120, 6240, 6310, 6340, 6290, 6220, 6170, 6140, 6120, 6080)
        val stations = listOf("Przy obwodnicy", "Róg", "Przy autostradzie")
        var km = 52000
        for (i in 0..47) {
            val m = i / 2 % 12
            val date = LocalDate.of(2025 + i / 24, m + 1, if (i % 2 == 0) 4 + m % 4 else 17 + m % 5)
            if (date > today) break
            val far = month[m] / 2 + if (i % 2 == 0) 30 else -30
            km += far
            val ml = (far * use[m] * 10).toLong()
            val at = if (i % 7 == 3) 2 else i % 3 % 2
            val milli = price[m] + listOf(-40L, 50L, 190L)[at]
            repo.save(refuel(1000L + i, date, km, ml, ml * milli / 10000, milli).copy(station = stations[at]))
        }
        listOf(
            Triple("2025-03-12", BuiltInCategories.POLICY, 135000L), Triple("2025-04-20", 4001L, 118000L), Triple("2025-10-04", BuiltInCategories.TYRE_CHANGE, 16000L), Triple("2025-11-22", BuiltInCategories.OIL, 52000L),
            Triple("2026-03-12", BuiltInCategories.POLICY, 112000L), Triple("2026-04-14", BuiltInCategories.OIL, 54000L), Triple("2026-04-11", BuiltInCategories.TYRE_CHANGE, 16000L),
            Triple("2026-06-03", 4001L, 21000L), Triple("2026-10-08", 4001L, 76000L), Triple("2026-07-20", BuiltInCategories.PARKING, 9600L), Triple("2026-08-09", BuiltInCategories.CAR_WASH, 5500L),
        ).forEachIndexed { i, (day, category, gr) -> repo.save(expense(2000L + i, LocalDate.parse(day), gr, category)) }
        entries().filter { it.id < 1000 }.forEach { repo.delete(it.id) }
    }

    @Test fun `dwa lata wpisów na wszystkich zakładkach, jak na makietach`() {
        val model = model()
        twoYears()
        model.await { it.compare != null }
        open(model)
        rule.photo("statystyki-rok")
        rule.onNodeWithText("Rok do roku").performScrollTo().assertIsDisplayed()
        rule.photo("statystyki-rok-dol")
        for (name in listOf("Koszty", "Paliwo", "Przebieg")) {
            tab(name)
            rule.photo("statystyki-rok-${name.lowercase()}")
        }
        rule.onNodeWithText("Rekordy").performScrollTo()
        rule.photo("statystyki-rok-przebieg-dol")
        tab("Paliwo")
        rule.onNodeWithText("Stacje").performScrollTo()
        rule.photo("statystyki-rok-paliwo-dol")
        tab("Koszty")
        rule.onNodeWithText("Ile kosztuje 100 km").performScrollTo()
        rule.photo("statystyki-rok-koszty-dol")
    }

    @Test fun `miesiąc bez kilometrów mówi, dlaczego ich nie ma`() {
        runBlocking { repo.save(refuel(20, LocalDate.of(2026, 7, 3), 82000, 40000, 24000, 6000)) }
        open(model())
        tab("Przebieg")
        val chart = rule.onNodeWithContentDescription("Kilometry w miesiącach: ", substring = true)
        fun touch(month: Int) = chart.performTouchInput { click(centerLeft + Offset(45.dp.toPx() + (width - 45.dp.toPx()) * (month + 0.5f) / 6, 0f)) }
        touch(0)
        rule.onNodeWithText("To pierwszy odczyt licznika. Kilometry liczą się od niego.").assertIsDisplayed()
        touch(1)
        rule.onNodeWithText("Bez odczytu licznika w tym miesiącu. Kilometry są doliczone w październiku.").assertIsDisplayed()
        touch(3)
        rule.onNodeWithText("4 km dziennie").assertIsDisplayed()
    }

    @Test fun `punkt dotknięty w jednym roku nie zostaje wybrany w innym, także po zmianie na innej zakładce`() {
        val model = model()
        twoYears()
        model.await { it.compare != null }
        open(model)
        tab("Paliwo")
        val before = rule.onAllNodesWithText("2026", substring = true).fetchSemanticsNodes().size
        rule.onNodeWithContentDescription("Spalanie: 24", substring = true).performScrollTo().performTouchInput { click(center) }
        rule.onAllNodesWithText("2026", substring = true).assertCountEquals(before + 1)
        tab("Ogółem")
        rule.onNodeWithContentDescription("Poprzedni okres").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("2025").fetchSemanticsNodes().isNotEmpty() }
        tab("Paliwo")
        assertEquals("rok i wybrany w nim ostatni miesiąc paliwa", listOf("2025", "Grudzień 2025"), rule.onAllNodesWithText("2025", substring = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString { text -> text.text } }.map { it.substringBefore(", ") })
    }

    @Test fun `jeden miesiąc na tle innych, a dotknięcie słupka do niego przechodzi`() {
        val model = model()
        twoYears()
        model.showMonth(YearMonth.of(2026, 10))
        val state = model.await { it.label == "Październik 2026" && it.chart.months.size == 12 }
        assertEquals(Period(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)), state.chartPeriod)
        open(model)
        rule.onNodeWithText("więcej niż zwykle w miesiącu", substring = true).assertIsDisplayed()
        rule.photo("statystyki-miesiac")
        rule.onNodeWithText("Największe wydatki").performScrollTo()
        rule.onAllNodesWithText("Tankowanie").assertCountEquals(2)
        rule.photo("statystyki-miesiac-dol")
        for (name in listOf("Koszty", "Paliwo", "Przebieg")) {
            tab(name)
            rule.photo("statystyki-miesiac-${name.lowercase()}")
        }
        tab("Ogółem")
        rule.onNodeWithContentDescription("Na tle innych miesięcy: ", substring = true).performScrollTo().performTouchInput { click(centerRight - Offset(5f, 0f)) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Grudzień 2026").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `miesiąc, który trwa, nie jest chwalony, że wyszedł taniej`() {
        val model = model()
        twoYears()
        runBlocking { entries().filterIsInstance<Refuel>().last().let { repo.delete(it.id) } }
        model.showMonth(YearMonth.of(2026, 12))
        model.await { it.label == "Grudzień 2026" && it.chart.months.size == 12 }
        open(model)
        rule.onNodeWithText("Zwykle w miesiącu wychodzi", substring = true).assertIsDisplayed()
    }

    @Test fun `w styczniu tłem jest ostatnie dwanaście miesięcy, a nie sam styczeń`() {
        val model = StatsViewModel(SavedStateHandle(), repo) { LocalDate.of(2027, 1, 5) }
        model.showMonth(YearMonth.of(2027, 1))
        assertEquals(Period(LocalDate.of(2026, 2, 1), LocalDate.of(2027, 1, 31)), model.await { it.mode == StatsMode.MONTH }.chartPeriod)
        model.showMonth(YearMonth.of(2026, 3))
        assertEquals(Period.year(2026), model.await { it.label == "Marzec 2026" }.chartPeriod)
    }

    @Test fun `kategoria rozwija podkategorie`() {
        runBlocking {
            repo.save(Expense(20, 1, LocalDate.of(2026, 12, 5), null, listOf(ExpenseItem(6001, 3600), ExpenseItem(BuiltInCategories.TYRE_CHANGE, 20000))))
        }
        open(model())
        rule.onAllNodesWithText("Płyn do spryskiwaczy").assertCountEquals(0)
        // Ostatni wiersz przewinięty do końca nie chowa się pod kołem z plusem
        rule.onNodeWithText("Parkingi i opłaty drogowe").performScrollTo()
        rule.onNodeWithText("Eksploatacja i czystość").performClick()
        rule.onNodeWithText("Płyn do spryskiwaczy").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("71 zł").assertIsDisplayed()
        rule.onNodeWithText("Opony i koła").performScrollTo()
        rule.photo("statystyki-podkategorie")
    }

    @Test fun `otwarte z historii zaczynają się od jej okresu i mają tę samą sumę, razem z ratami`() {
        runBlocking { repo.save(Expense(20, 1, LocalDate.of(2026, 11, 5), null, listOf(ExpenseItem(BuiltInCategories.INSTALLMENT, 124500)))) }
        fun from(month: YearMonth, wholeYear: Boolean) = StatsViewModel(SavedStateHandle(), repo, StatsStart(month, wholeYear)) { today }.state.await { it != null }!!
        val november = History.build(entries(), BuiltInCategories.all).single { it.month == YearMonth.of(2026, 11) }
        assertEquals(Triple("Listopad 2026", StatsMode.MONTH, november.totalGr), from(YearMonth.of(2026, 11), false).run { Triple(label, mode, stats.totalGr) })
        assertEquals(Triple("2026", StatsMode.YEAR, entries().sumOf { it.amountGr }), from(YearMonth.of(2026, 12), true).run { Triple(label, mode, stats.totalGr) })
    }

    @Test fun `zakup auta jest osobno, a przełącznik go dolicza`() {
        runBlocking { repo.save(Expense(20, 1, LocalDate.of(2026, 12, 5), null, listOf(ExpenseItem(2002, 2000000)))) }
        open(model())
        rule.onNodeWithText("2 272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("1 831 km").assertIsDisplayed()
        rule.onNodeWithText("1,24 zł").assertIsDisplayed()
        rule.onNodeWithText("z zakupem auta 12,16 zł").assertIsDisplayed()
        rule.photo("statystyki-zakup")
        rule.onNodeWithText("Licz też zakup auta").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("22 272,43 zł").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("1,24 zł").assertIsDisplayed()
    }

    @Test fun `okres bez danych mówi to wprost`() {
        val model = model()
        repeat(2) { model.previous() }
        model.await { it.label == "2024" }
        open(model)
        rule.onNodeWithText("0,00 zł").assertIsDisplayed()
        rule.onNodeWithText("Brak wpisów w tym okresie.").assertIsDisplayed()
        rule.onAllNodesWithText("–").assertCountEquals(5)
        for (name in listOf("Koszty", "Paliwo", "Przebieg", "Auto")) tab(name)
        rule.photo("statystyki-pusto")
    }

    @Test fun `wykres miesięcy rysuje się dla każdej ich liczby`() {
        val model = model()
        runBlocking { repo.save(expense(20, today.minusMonths(60), 4500, BuiltInCategories.PARKING)) }
        model.setMode(StatsMode.RANGE)
        open(model)
        for (months in listOf(1, 2, 3, 5, 14, 40, 60)) {
            val from = today.minusMonths(months - 1L).withDayOfMonth(1)
            model.setFrom(from)
            model.setTo(today)
            model.await { it.period.from == from }
            rule.waitForIdle()
            rule.onAllNodesWithText("Koszty w miesiącach").fetchSemanticsNodes().let { if (it.isNotEmpty()) rule.onNodeWithText("Koszty w miesiącach").performScrollTo() }
            rule.photo("statystyki-miesiace-$months")
            // Przy 32 Android zamyka aplikację, gdy w telefonie działa czytnik ekranu
            rule.onAllNodesWithContentDescription("Koszty w miesiącach: ", substring = true).fetchSemanticsNodes().forEach { node ->
                assertTrue("$months", node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().size < 32)
            }
        }
    }

    @Test fun `powiększona czcionka`() {
        val model = model()
        twoYears()
        model.await { it.compare != null }
        open(model, fontScale = 1.3f)
        rule.photo("statystyki-duza-czcionka")
        rule.onNodeWithText("Na co poszły pieniądze").performScrollTo()
        rule.photo("statystyki-duza-czcionka-dol")
        tab("Paliwo")
        rule.photo("statystyki-duza-czcionka-paliwo")
    }

    private fun addSecond() = runBlocking {
        val id = repo.saveCar(Car(0, "Drugie auto", FuelType.DIESEL, 150000, uid = "b"))
        listOf(
            refuel(101, LocalDate.of(2026, 9, 5), 150100, 50000, 31000, 6200), refuel(102, LocalDate.of(2026, 10, 9), 151100, 54000, 33480, 6200),
            expense(103, LocalDate.of(2026, 12, 9), 12000, BuiltInCategories.CAR_WASH),
        ).forEach { repo.save(if (it is Refuel) it.copy(carId = id, fuel = FuelType.DIESEL) else (it as Expense).copy(carId = id)) }
        repo.select(1)
        id
    }

    @Test fun `kilka aut - koszty się sumują, a spalanie i koszt kilometra zostają osobno`() {
        val second = addSecond()
        val model = model()
        val start = model.await { it.cars.size == 2 }
        assertEquals("domyślnie samo wybrane auto", listOf(true, false), start.cars.map { it.stats != null })
        assertEquals(227243L to 1831, start.stats.totalGr to start.stats.km)
        model.toggleCar(second)
        val both = model.await { it.several }
        assertEquals(227243L + 31000 + 33480 + 12000, both.stats.totalGr)
        assertEquals("wspólnego spalania ani przebiegu nie ma", listOf(null, null, null), both.stats.run { listOf(km, mlPer100Km, grPerKm) })
        assertEquals(listOf(1831, 1000), both.cars.map { it.stats!!.km })
        assertEquals("5,4", both.cars[1].stats!!.mlPer100Km?.let(Numbers::consumption))
        assertEquals("słupki aut dają razem cały słupek", both.stats.months.map { it.amountGr }, both.stats.months.map { m -> both.cars.sumOf { car -> car.stats!!.months.find { it.month == m.month }?.amountGr ?: 0 } })
        assertEquals("kategorie też", both.stats.totalGr, both.stats.groups.sumOf { it.amountGr })
        model.toggleCar(1)
        assertEquals("samo drugie", 76480L to 1000, model.await { !it.several && it.cars[1].stats != null }.stats.run { totalGr to km })
        model.toggleCar(second)
        // Drugie dotknięcie widać w stanie, więc pierwsze na pewno już się wykonało
        model.toggleCar(1)
        assertEquals("ostatniego nie da się odznaczyć", listOf(true, true), model.await { it.cars[0].stats != null }.cars.map { it.stats != null })
    }

    @Test fun `zakres od pierwszego wpisu obejmuje też wcześniejsze wpisy dołączonego auta`() {
        val second = addSecond()
        val model = model()
        model.setMode(StatsMode.RANGE)
        model.setTo(LocalDate.of(2026, 12, 22))
        assertEquals(LocalDate.of(2026, 10, 22), model.await { it.mode == StatsMode.RANGE && it.period.to == LocalDate.of(2026, 12, 22) }.period.from)
        model.toggleCar(second)
        assertEquals(LocalDate.of(2026, 9, 5) to 303723L, model.await { it.several }.run { period.from to stats.totalGr })
    }

    @Test fun `z zakupem koszt kilometra auta zgadza się z jego kwotą`() {
        val second = addSecond()
        runBlocking { repo.save(expense(104, LocalDate.of(2026, 9, 1), 2000000, BuiltInCategories.CAR_PRICE).copy(carId = second)) }
        val model = model()
        model.toggleCar(second)
        model.await { it.several }
        open(model)
        rule.onNodeWithText("5,4 l/100 km · 0,76 zł/km · 1 000 km").assertIsDisplayed()
        model.setWithPurchase(true)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("5,4 l/100 km · 20,76 zł/km z zakupem · 1 000 km").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("6,9 l/100 km · 1,24 zł/km · 1 831 km").assertIsDisplayed()
    }

    @Test fun `zaznaczenie przetrwa zamknięcie aplikacji, a po zmianie auta zaczyna od niego`() {
        val second = addSecond()
        val saved = SavedStateHandle()
        val model = model(saved)
        model.toggleCar(second)
        model.await { it.several }
        val restored = StatsViewModel(SavedStateHandle(saved.keys().associateWith { saved[it] }), repo) { today }
        assertEquals(true, restored.await { true }.several)
        repo.select(second)
        // Przez chwilę może być już jedno auto, ale jeszcze poprzednie; liczy się to, co zostaje
        assertEquals(false, restored.await { it.cars[1].stats != null && !it.several }.cars[0].stats != null)
        repo.select(1)
        assertEquals("dawne zaznaczenie nie wraca", listOf(true, false), restored.await { it.cars[0].stats != null }.cars.map { it.stats != null })
    }

    @Test fun `ekran kilku aut jak na makiecie`() {
        addSecond()
        val model = model()
        model.await { it.cars.size == 2 }
        open(model)
        rule.onNodeWithText("Drugie auto").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("2 auta razem").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("3 037,23 zł").assertIsDisplayed()
        rule.onNodeWithText("6,9 l/100 km · 1,24 zł/km · 1 831 km").assertIsDisplayed()
        rule.onNodeWithText("Koszty w miesiącach").performScrollTo()
        rule.photo("statystyki-dwa-auta")
        rule.onNodeWithText("Na co poszły pieniądze").performScrollTo().assertIsDisplayed()
        tab("Paliwo")
        rule.onNodeWithText("Wykresy spalania i cen są po zaznaczeniu jednego auta.").performScrollTo().assertIsDisplayed()
        assertEquals("wykresów spalania i ceny nie ma", 0, rule.onAllNodesWithText("Spalanie, l/100 km").fetchSemanticsNodes().size)
        rule.photo("statystyki-dwa-auta-paliwo")
        tab("Przebieg")
        rule.onNodeWithText("2 831 km").assertIsDisplayed()
        rule.photo("statystyki-dwa-auta-przebieg")
        tab("Koszty")
        rule.photo("statystyki-dwa-auta-koszty")
    }

    @Test fun `ekran kilku aut przy dużej czcionce`() {
        val second = addSecond()
        val model = model()
        model.toggleCar(second)
        model.await { it.several }
        open(model, fontScale = 1.3f)
        rule.photo("statystyki-dwa-auta-duza-czcionka")
    }

    /** Auto kupione na początku dwóch lat z makiet. */
    private fun buy(worth: Worth? = null, priceGr: Long = 5390000) = runBlocking {
        val car = repo.car.first()!!
        repo.saveCar(car.copy(bought = Bought(priceGr, LocalDate.of(2025, 1, 2)), worth = worth, tankMl = 65000, startOdometerKm = entries().filter { it.id >= 1000 }.mapNotNull { it.odometerKm }.min() - 400))
    }

    @Test fun `auto - koszt kilometra od zakupu, prognoza, lata i suma`() {
        val model = model()
        twoYears()
        buy()
        val life = model.await { it.life?.priceKnown == true }.life!!
        open(model)
        tab("Auto")
        assertEquals("okresu się tu nie wybiera", 0, rule.onAllNodesWithText("Zakres").fetchSemanticsNodes().size)
        val now = life.nowPerKm!!
        rule.onAllNodesWithText("${Numbers.money(now.totalGr)} zł")[0].assertIsDisplayed()
        rule.onNodeWithText("Tyle kosztuje kilometr razem z kosztem auta. Od zakupu w styczniu 2025 przejechane ${Numbers.km(life.km!!)} km.").assertIsDisplayed()
        rule.onNodeWithText("Samo auto na kilometr").assertIsDisplayed()
        rule.photo("statystyki-auto")
        rule.onNodeWithText("auto ${Numbers.money(now.carGr)} zł, jazda ${Numbers.money(now.runningGr)} zł").performScrollTo().assertIsDisplayed()
        val chart = rule.onNodeWithContentDescription("Koszt kilometra w czasie: ", substring = true).performScrollTo()
        chart.performTouchInput { click(centerLeft + Offset(26.dp.toPx(), 0f)) }
        rule.onNodeWithText(Dates.month(YearMonth.from(life.perKm.first().date))).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("${Numbers.money(life.perKm.first().totalGr)} zł").assertIsDisplayed()
        rule.photo("statystyki-auto-wykres")
        rule.onNodeWithText("Za 5 lat").performScrollTo().assertIsDisplayed()
        rule.photo("statystyki-auto-prognoza")
        rule.onNodeWithText("Wydane od zakupu").performScrollTo()
        rule.onNodeWithContentDescription("2026: przejechane", substring = true).assertExists()
        rule.onNodeWithText("Wartość dziś").performScrollTo()
        rule.photo("statystyki-auto-dol")
    }

    @Test fun `wydane od zakupu nie wlicza kredytu, który został do spłaty`() {
        val model = model()
        twoYears()
        buy(priceGr = 5500000)
        runBlocking { repo.save(Loan(1, 70000, YearMonth.of(2025, 2), 10, 60, credit = Credit(3500000, LocalDate.of(2025, 1, 2))), today) }
        val life = model.await { it.life?.priceKnown == true && it.life!!.owedGr in 1..<3500000 }.life!!
        assertEquals("na początku sam wkład", 2000000L, life.spent.first().carGr)
        val installments = runBlocking { entries() }.filterIsInstance<Expense>().filter { it.installment() != null }
        assertEquals("wkład i zapłacone raty", 2000000L + installments.sumOf { it.amountGr }, life.spentNow.carGr)
        open(model)
        tab("Auto")
        rule.onNodeWithText("Tylko to, co już zapłacone. Do spłaty zostało jeszcze ${Numbers.zloty(life.owedGr)} zł.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("razem ${Numbers.zloty(life.spentNow.totalGr)} zł").assertExists()
        rule.onNodeWithText("auto ${Numbers.zloty(life.spentNow.carGr)} zł").assertExists()
        rule.onNodeWithText("Wartość dziś").performScrollTo()
        rule.photo("statystyki-auto-kredyt")
        val second = addSecond()
        model.await { it.cars.size == 2 }
        model.toggleCar(second)
        val both = model.await { it.several && it.cars.all { car -> car.life != null } }
        val sum = "${Numbers.zloty(both.cars.sumOf { it.life!!.spentNow.totalGr })} zł"
        rule.waitUntil(5_000) { rule.onAllNodesWithText(sum).fetchSemanticsNodes().isNotEmpty() }
        rule.photo("statystyki-auto-kredyt-dwa")
    }

    @Test fun `wartość auta wpisana w okienku daje stratę, a puste pole ją usuwa`() {
        val model = model()
        twoYears()
        buy()
        model.await { it.life?.priceKnown == true }
        open(model)
        tab("Auto")
        rule.onNodeWithText("Wartość dziś").performScrollTo().performClick()
        rule.onNodeWithText("Zapisz").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Wartość auta, zł").performTextInput("34000")
        rule.photo("statystyki-auto-wartosc")
        rule.onNodeWithText("Zapisz").performClick()
        val loss = model.await { it.life?.loss != null }.life!!.loss!!
        assertEquals(Worth(3400000, today) to 1990000L, loss.worth to loss.lossGr)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("19 900 zł").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Kilometr po odjęciu wartości").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Wartość z ${Dates.long(today)}. Dotknij jej, żeby wpisać nową.").performScrollTo()
        rule.photo("statystyki-auto-strata")
        rule.onNodeWithText("Wartość dziś").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Wartość auta, zł").performTextClearance()
        rule.onNodeWithText("Zapisz").performClick()
        model.await { it.life?.loss == null }
        assertEquals(null, runBlocking { repo.car.first()!!.worth })
    }

    @Test fun `bez ceny zakupu zakładka auta mówi, gdzie ją wpisać, i liczy samą jazdę`() {
        open(model())
        tab("Auto")
        rule.onNodeWithText("Tyle kosztuje kilometr samej jazdy.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Podaj cenę zakupu", substring = true).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Ile auto straciło").fetchSemanticsNodes().size)
        // Kilometry są od pierwszego odczytu, więc koszt jest ten sam co w „Ogółem”
        rule.onNodeWithText("1 831 km", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("1,24 zł")[0].assertIsDisplayed()
        rule.photo("statystyki-auto-bez-ceny")
    }

    @Test fun `ogółem i paliwo - nowe części jak na makietach`() {
        val model = model()
        twoYears()
        buy()
        val state = model.await { it.life?.priceKnown == true }
        open(model)
        rule.onNodeWithText("Średnio na dzień").assertIsDisplayed()
        rule.onNodeWithText("Na kilometr z autem").assertIsDisplayed()
        rule.onNodeWithText("Cały rok wyjdzie około ${Numbers.zloty(state.stats.yearEndGr!!)} zł.").assertIsDisplayed()
        rule.photo("statystyki-ogolem-nowe")
        rule.onNodeWithText("Nawet gdy auto stoi", substring = true).performScrollTo().assertIsDisplayed()
        rule.photo("statystyki-posiadanie")
        tab("Paliwo")
        rule.onNodeWithText("Pełny bak wystarcza na").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Ostatnie 3 baki").performScrollTo()
        rule.photo("statystyki-tankowania")
        rule.onNodeWithText("Zimą paliwo kosztowało przez to", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("CO₂ ze spalonego paliwa").performScrollTo().assertIsDisplayed()
        rule.photo("statystyki-paliwo-rekordy")
        rule.onNodeWithText("Miesiąc").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Tankowania").fetchSemanticsNodes().isEmpty() }
        assertEquals("w jednym miesiącu nie ma pór roku ani rekordów", 0, rule.onAllNodesWithText("Latem i zimą").fetchSemanticsNodes().size)
    }

    @Test fun `podział kosztów, paliwo w miesiącach i licznik jak na makietach`() {
        val model = model()
        twoYears()
        val state = model.await { it.odometer?.events?.size == 7 && it.compare != null && it.stats.costs.none { cost -> cost.entryId < 1000 } }
        open(model)
        tab("Koszty")
        rule.onNodeWithText("Podział kosztów").assertIsDisplayed()
        rule.photo("nowe-koszty")
        tab("Paliwo")
        rule.onNodeWithText("Paliwo w miesiącach").performScrollTo().assertIsDisplayed()
        val fuel = state.stats.fuel!!
        rule.onNodeWithText("Styczeń, około").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("${Numbers.zloty(fuel.nextMonthGr!!)} zł").performScrollTo().assertIsDisplayed()
        rule.photo("nowe-paliwo")
        val chart = rule.onNodeWithContentDescription("Paliwo w miesiącach: Styczeń 2026", substring = true).performScrollTo()
        chart.performTouchInput { click(center + Offset(width * 0.1f, 0f)) }
        val july = fuel.months.first { it.month == YearMonth.of(2026, 7) }
        rule.onNodeWithText("${Numbers.money(july.amountGr)} zł").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("${Numbers.consumption(july.volumeMl)} l, 2 tankowania, 1 850 km").assertIsDisplayed()
        rule.onNodeWithText("Ostatni bak na tle roku").performScrollTo()
        rule.onNodeWithContentDescription("Spalanie: ostatnio 7,2 l/100 km, najmniej 6,4, średnio 6,8, najwięcej 7,4").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Cena litra: ostatnio", substring = true).performScrollTo().assertIsDisplayed()
        rule.photo("nowe-ostatni-bak")
        rule.onNodeWithText("Tankowania do pełna").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("${fuel.count} z ${fuel.count}").assertIsDisplayed()
        rule.onNodeWithText("Miesiąc").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Tankowania do pełna").fetchSemanticsNodes().isEmpty() }
        assertEquals("prognoza i ostatni bak są tylko przy roku i zakresie", 0, rule.onAllNodesWithText("Styczeń, około").fetchSemanticsNodes().size + rule.onAllNodesWithText("Cena litra").fetchSemanticsNodes().size)
    }

    @Test fun `stan licznika jest od początku, a dotknięta kropka mówi, co zrobiono`() {
        val model = model()
        twoYears()
        model.await { it.odometer?.events?.size == 7 }
        open(model)
        tab("Przebieg")
        val chart = rule.onNodeWithContentDescription("Stan licznika: od 52 520 do", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Dotknij kropki, żeby zobaczyć, co wtedy zrobiono.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("4 stycznia 2025").performScrollTo().assertIsDisplayed()
        chart.performTouchInput { click(centerRight - Offset(5f, 0f)) }
        rule.onNodeWithText("8 października 2026").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Przegląd serwisowy, 760,00 zł").assertIsDisplayed()
        rule.photo("nowe-licznik")
        // Wybór roku nie zmienia licznika od początku
        rule.onNodeWithContentDescription("Poprzedni okres").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Stan licznika: od 52 520 do", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun `dwie prace jednego dnia wybiera się po kolei, a czytnik ekranu ma każdą`() {
        val model = model()
        runBlocking {
            repo.save(expense(3001, LocalDate.of(2026, 11, 20), 15000, BuiltInCategories.TYRE_CHANGE))
            repo.save(expense(3002, LocalDate.of(2026, 11, 20), 22000, BuiltInCategories.INSPECTION))
        }
        model.await { it.odometer?.events?.size == 3 }
        open(model)
        tab("Przebieg")
        val chart = rule.onNodeWithContentDescription("Stan licznika: od ", substring = true).performScrollTo()
        // 20 listopada to prawie połowa drogi między 22 października a 21 grudnia
        chart.performTouchInput { click(center) }
        rule.onNodeWithText("Wymiana sezonowa, 150,00 zł").performScrollTo().assertIsDisplayed()
        chart.performScrollTo().performTouchInput { click(center) }
        rule.onNodeWithText("Badanie techniczne, 220,00 zł").performScrollTo().assertIsDisplayed()
        val actions = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("20 listopada 2026, Wymiana sezonowa", "20 listopada 2026, Badanie techniczne", "3 grudnia 2026, Olej i filtr"), actions.map { it.label })
        rule.runOnIdle { actions[2].action() }
        rule.onNodeWithText("Olej i filtr, 309,30 zł").performScrollTo().assertIsDisplayed()
    }

    @Test fun `duży wykres zostaje otwarty po przejściu do miesiąca bez kosztów`() {
        val model = model()
        twoYears()
        runBlocking { entries().filter { it.date.year == 2026 && it.date.monthValue == 5 }.forEach { repo.delete(it.id) } }
        model.showMonth(YearMonth.of(2026, 7))
        model.await { it.label == "Lipiec 2026" && it.chart.months.any { month -> month.amountGr == 0L } && it.chart.months.size == 12 }
        open(model)
        tab("Koszty")
        rule.onNodeWithContentDescription("Powiększ wykres: Na tle innych miesięcy, zł").performScrollTo().performClick()
        model.showMonth(YearMonth.of(2026, 5))
        model.await { it.label == "Maj 2026" && it.stats.totalGr == 0L }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Zamknij").assertIsDisplayed().performClick()
        rule.onNodeWithText("Brak wpisów w tym okresie.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("0,00 zł").assertIsDisplayed()
    }

    @Test fun `każdy wykres otwiera się na całym ekranie i wraca`() {
        val model = model()
        twoYears()
        buy()
        model.await { it.life?.priceKnown == true && it.compare != null }
        open(model)
        val charts = mapOf(
            "Ogółem" to listOf("Koszty w miesiącach", "Rok do roku"), "Koszty" to listOf("W miesiącach, zł"), "Paliwo" to listOf("Paliwo w miesiącach", "Spalanie, l/100 km", "Cena litra, zł"),
            "Przebieg" to listOf("Kilometry w miesiącach", "Koszt 100 km, zł", "Stan licznika"), "Auto" to listOf("Koszt kilometra w czasie", "Wydane od zakupu"),
        )
        for ((tab, names) in charts) {
            tab(tab)
            for (name in names) {
                rule.onNodeWithContentDescription("Powiększ wykres: $name").performScrollTo().performClick()
                rule.onNodeWithContentDescription("Zamknij").assertIsDisplayed().performClick()
                assertEquals(name, 0, rule.onAllNodesWithContentDescription("Zamknij").fetchSemanticsNodes().size)
            }
        }
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi")
    @Test fun `duży wykres wypełnia ekran i też się go dotyka`() {
        val model = model()
        twoYears()
        model.await { it.odometer?.events?.size == 7 }
        open(model)
        tab("Przebieg")
        rule.onNodeWithContentDescription("Powiększ wykres: Stan licznika").performScrollTo().performClick()
        val big = rule.onAllNodesWithContentDescription("Stan licznika: od 52 520 do", substring = true)[1]
        big.performTouchInput { click(centerRight - Offset(5f, 0f)) }
        rule.onNodeWithText("8 października 2026: około", substring = true).assertIsDisplayed()
        val height = big.getUnclippedBoundsInRoot().height
        assertTrue("wykres ma $height", height > 270.dp)
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/zrzuty/duzy-licznik.png")
        rule.onNodeWithContentDescription("Zamknij").performClick()
        tab("Ogółem")
        rule.onNodeWithContentDescription("Powiększ wykres: Koszty w miesiącach").performScrollTo().performClick()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/zrzuty/duzy-koszty.png")
    }

    @Test fun `zakładka auta przy dużej czcionce i przy kilku autach`() {
        val model = model()
        twoYears()
        buy(Worth(3400000, today))
        val second = addSecond()
        model.await { it.life?.loss != null }
        open(model, fontScale = 1.3f)
        rule.onNodeWithText("Auto").performClick()
        rule.photo("statystyki-auto-duza-czcionka")
        rule.onNodeWithText("Rok po roku").performScrollTo()
        rule.onNodeWithText("Wydane od zakupu").performScrollTo()
        rule.photo("statystyki-auto-duza-czcionka-dol")
        model.toggleCar(second)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Wykresy i prognoza są po zaznaczeniu jednego auta.").fetchSemanticsNodes().size == 1 }
        rule.photo("statystyki-auto-dwa")
    }

    @Test fun `auto dodane długo po zakupie mówi, od kiedy liczy jazdę, a zysk nie ma dwóch minusów`() {
        val model = model()
        runBlocking { repo.saveCar(repo.car.first()!!.copy(bought = Bought(1000000, LocalDate.of(2023, 10, 1)), startOdometerKm = 50000, worth = Worth(9000000, today))) }
        val life = model.await { it.life?.priceKnown == true }.life!!
        open(model)
        tab("Auto")
        rule.onNodeWithText("Koszty jazdy są zapisane dopiero od 22 października 2026, więc jazda liczy się od tego dnia.").assertIsDisplayed()
        rule.photo("statystyki-auto-pozno")
        rule.onNodeWithText("Ile auto zyskało").performScrollTo()
        rule.onNodeWithText("Kilometr po odjęciu wartości").performScrollTo()
        val after = life.loss!!.perKmGr!!
        assertTrue("$after", after < 0)
        rule.onNodeWithText("− ${Numbers.money(-after)} zł").assertExists()
        rule.photo("statystyki-auto-zysk")
        runBlocking { repo.saveCar(repo.car.first()!!.copy(startOdometerKm = 82489)) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Przy zakupie licznik ma tu 82 489 km.", substring = true).fetchSemanticsNodes().size == 1 }
    }

    @Test fun `gdy wartości auta nie da się zapisać, okienko zostaje i mówi dlaczego`() {
        val model = model()
        runBlocking { repo.saveCar(repo.car.first()!!.copy(bought = Bought(5390000, LocalDate.of(2026, 10, 1)))) }
        model.await { it.life?.priceKnown == true }
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER awaria BEFORE UPDATE ON cars BEGIN SELECT RAISE(ABORT, 'brak miejsca'); END")
        open(model)
        tab("Auto")
        rule.onNodeWithText("Wartość dziś").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Wartość auta, zł").performTextInput("34000")
        rule.onNodeWithText("Zapisz").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(SAVE_FAILED).fetchSemanticsNodes().size == 1 }
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER awaria")
        rule.onNodeWithText("Zapisz").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Wartość auta dziś").fetchSemanticsNodes().isEmpty() }
        assertEquals(3400000L, runBlocking { repo.car.first()!!.worth!!.priceGr })
    }
}
