package pl.autobudzet.app.ui.stats

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.ui.A41
import pl.autobudzet.app.ui.actions
import pl.autobudzet.app.ui.entry.FormTest
import pl.autobudzet.app.ui.expense
import pl.autobudzet.app.ui.photo
import pl.autobudzet.app.ui.refuel
import pl.autobudzet.app.ui.sampleEntries
import pl.autobudzet.app.ui.show
import pl.autobudzet.app.ui.today
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Car
import pl.autobudzet.core.Expense
import pl.autobudzet.core.ExpenseItem
import pl.autobudzet.core.FuelType
import pl.autobudzet.core.History
import pl.autobudzet.core.Numbers
import pl.autobudzet.core.Period
import pl.autobudzet.core.Refuel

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
        StatsScreen(state, today, model, actions())
    }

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

    @Test fun `pokazuje liczby i cztery wykresy`() {
        open(model())
        rule.onNodeWithText("2272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("6,9").assertIsDisplayed()
        rule.onNodeWithText("1,24").assertIsDisplayed()
        rule.onNodeWithText("1831").assertIsDisplayed()
        rule.onNodeWithContentDescription("Następny okres").assertIsNotEnabled()
        rule.photo("statystyki")
        rule.onNodeWithContentDescription("Spalanie: 3 pomiary, od 6,8 do 7,1, ostatni 6,9").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Cena paliwa: 4 pomiary, od 6,08 do 6,19, ostatni 6,08").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Paliwo i ładowanie").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("1 026,13 zł").assertIsDisplayed()
        rule.photo("statystyki-dol")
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
        rule.onNodeWithText("71,00 zł").assertIsDisplayed()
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
        rule.onNodeWithText("2272,43 zł").assertIsDisplayed()
        rule.onNodeWithText("1 831 km").assertIsDisplayed()
        rule.onNodeWithText("1,24").assertIsDisplayed()
        rule.onNodeWithText("12,16").assertIsDisplayed()
        rule.photo("statystyki-zakup")
        rule.onNodeWithText("Licz też zakup auta").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("22272,43 zł").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("1,24").assertIsDisplayed()
    }

    @Test fun `okres bez danych mówi to wprost`() {
        val model = model()
        repeat(2) { model.previous() }
        model.await { it.label == "2024" }
        open(model)
        rule.onNodeWithText("0,00 zł").assertIsDisplayed()
        rule.onNodeWithText("Brak wpisów w tym okresie.").assertIsDisplayed()
        rule.onAllNodesWithText("–").assertCountEquals(3)
        rule.photo("statystyki-pusto")
    }

    @Test fun `wykres miesięcy rysuje się dla każdej ich liczby`() {
        val model = model()
        model.setMode(StatsMode.RANGE)
        open(model)
        for (months in listOf(1, 2, 3, 5, 6, 14, 40)) {
            val from = today.minusMonths(months - 1L).withDayOfMonth(1)
            model.setFrom(from)
            model.setTo(today)
            model.await { it.period.from == from }
            rule.waitForIdle()
            rule.photo("statystyki-miesiace-$months")
        }
    }

    @Test fun `powiększona czcionka`() {
        open(model(), fontScale = 1.3f)
        rule.photo("statystyki-duza-czcionka")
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
        assertEquals("słupki aut dają razem cały słupek", both.stats.months.map { it.amountGr }, both.stats.months.indices.map { i -> both.cars.sumOf { it.stats!!.months[i].amountGr } })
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
        rule.onNodeWithText("3037,23 zł").assertIsDisplayed()
        rule.onNodeWithText("6,9 l/100 km · 1,24 zł/km · 1 831 km").assertIsDisplayed()
        rule.onNodeWithText("Koszty miesięczne, zł").performScrollTo()
        rule.photo("statystyki-dwa-auta")
        rule.onNodeWithText("Na co poszły pieniądze").performScrollTo().assertIsDisplayed()
        assertEquals("wykresów spalania i ceny nie ma", 0, rule.onAllNodesWithText("Spalanie, l/100 km").fetchSemanticsNodes().size)
    }

    @Test fun `ekran kilku aut przy dużej czcionce`() {
        val second = addSecond()
        val model = model()
        model.toggleCar(second)
        model.await { it.several }
        open(model, fontScale = 1.3f)
        rule.photo("statystyki-dwa-auta-duza-czcionka")
    }
}
